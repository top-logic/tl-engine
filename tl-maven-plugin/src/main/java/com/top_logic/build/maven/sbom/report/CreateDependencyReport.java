/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.maven.archiver.MavenArchiver;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;

import com.top_logic.build.maven.sbom.LicenseCorrections;
import com.top_logic.build.maven.sbom.LicenseNormalizer;
import com.top_logic.build.maven.sbom.SbomReader;
import com.top_logic.build.maven.sbom.SbomWriter;

/**
 * Maven goal that reports on the libraries of all modules of a project.
 *
 * <p>
 * The goal is called once in the root directory of the project, after its modules were built:
 * <code>mvn com.top-logic:tl-maven-plugin:dependency-report</code>. It writes
 * </p>
 *
 * <ul>
 * <li>a software bill of materials (SBOM) in CycloneDX format for the {@link Area#PRODUCTION
 * libraries delivered} and one for those {@link Area#BUILD only used to build and test}, named
 * <code>production.cdx.json</code> and <code>build.cdx.json</code>,</li>
 * <li>the report {@value #HTML_FILE_NAME} with licenses, libraries in several versions, changes and
 * problems,</li>
 * <li>the list of all libraries {@value #CSV_FILE_NAME}.</li>
 * </ul>
 */
@Mojo(name = "dependency-report", requiresProject = true, aggregator = true, inheritByDefault = false, threadSafe = true)
public class CreateDependencyReport extends AbstractMojo {

	/** Name of the report in the {@link #outputDirectory}. */
	public static final String HTML_FILE_NAME = "dependency-report.html";

	/** Name of the list of libraries in the {@link #outputDirectory}. */
	public static final String CSV_FILE_NAME = "dependency-report.csv";

	@Parameter(defaultValue = "${session}", readonly = true, required = true)
	private MavenSession session;

	@Parameter(defaultValue = "${project}", readonly = true, required = true)
	private MavenProject project;

	/**
	 * The directory to write all files to.
	 */
	@Parameter(property = "tl.dependencyReport.outputDirectory",
		defaultValue = "${project.build.directory}/dependency-report")
	private File outputDirectory;

	/**
	 * The modules that are not part of any delivery, e.g. demo applications, tests and tools of the
	 * build. What they require is only used to build and test. By default, all modules are delivered.
	 * See {@link ModuleClassifier} for the format of the patterns.
	 */
	@Parameter(property = "tl.dependencyReport.undeliveredModules")
	private List<String> undeliveredModules;

	/**
	 * File with license corrections of the project. Its entries take precedence over those shipped with
	 * this plugin. See {@link LicenseCorrections} for the format.
	 */
	@Parameter(property = "tl.licenseCorrections")
	private File licenseCorrections;

	/**
	 * File assigning licenses to categories. Its entries take precedence over those shipped with this
	 * plugin. See {@link LicenseCategories} for the format.
	 */
	@Parameter(property = "tl.licenseCategories")
	private File licenseCategories;

	/**
	 * An earlier bill of materials of the delivered libraries to compare with: a file, or the
	 * coordinates of an artifact
	 * (<code>groupId:artifactId[:extension[:classifier]]:version</code>).
	 */
	@Parameter(property = "tl.dependencyReport.previousProduction")
	private String previousProduction;

	/**
	 * An earlier bill of materials of the libraries only used to build and test, given like
	 * {@link #previousProduction}.
	 */
	@Parameter(property = "tl.dependencyReport.previousBuild")
	private String previousBuild;

	/**
	 * The {@link LicenseCategory#getId() license categories} that make the build fail, if there is a
	 * delivered library in one of them. By default, the build does not fail. The report is written in
	 * any case.
	 */
	@Parameter(property = "tl.dependencyReport.failOnLicenseCategories")
	private List<String> failOnLicenseCategories;

	/**
	 * The character between two values of the list of libraries, see
	 * {@link CsvReportWriter#CsvReportWriter(char)}.
	 */
	@Parameter(property = "tl.dependencyReport.csvSeparator", defaultValue = ";")
	private char csvSeparator;

	/**
	 * Creation time noted in the files, which is left out if this is not set.
	 */
	@Parameter(defaultValue = "${project.build.outputTimestamp}")
	private String outputTimestamp;

	@Component
	private RepositorySystem repositorySystem;

	@Component
	private ProjectBuilder projectBuilder;

	@Override
	public void execute() throws MojoExecutionException, MojoFailureException {
		try {
			List<LicenseCategory> forbidden = nonNull(failOnLicenseCategories).stream()
				.map(String::trim)
				.map(LicenseCategory::byId)
				.collect(Collectors.toList());
			List<LicenseCorrections> corrections = new ArrayList<>();
			if (licenseCorrections != null) {
				corrections.add(LicenseCorrections.load(licenseCorrections));
			}
			corrections.add(LicenseCorrections.loadDefault());
			LicenseCategories categories = LicenseCategories.load(licenseCategories);
			List<org.cyclonedx.model.Component> production = readPrevious(previousProduction);
			List<org.cyclonedx.model.Component> build = readPrevious(previousBuild);

			DependencyReport report = new ProjectAnalyzer(session, repositorySystem, projectBuilder, getLog())
				.analyze(new ModuleClassifier(nonNull(undeliveredModules)), new LicenseNormalizer(corrections),
					categories);
			write(report, changes(report, production, build));
			log(report);
			check(report, forbidden);
		} catch (IOException | IllegalArgumentException ex) {
			throw new MojoExecutionException("Cannot create the dependency report: " + ex.getMessage(), ex);
		}
	}

	private static List<String> nonNull(List<String> values) {
		return values == null ? List.of() : values;
	}

	/**
	 * The libraries of an earlier bill of materials, <code>null</code> if none is given.
	 */
	private List<org.cyclonedx.model.Component> readPrevious(String previous) throws IOException {
		if (previous == null || previous.isBlank()) {
			return null;
		}
		File file = resolve(previous.trim());
		SbomReader reader = new SbomReader();
		return SbomReader.createList(reader.read(Files.readAllBytes(file.toPath()), file.getPath()), file.getPath())
			.getComponents();
	}

	private File resolve(String previous) throws IOException {
		File file = new File(previous);
		if (!file.isAbsolute()) {
			file = new File(project.getBasedir(), previous);
		}
		if (file.isFile()) {
			return file;
		}
		DefaultArtifact artifact;
		try {
			artifact = new DefaultArtifact(previous);
		} catch (IllegalArgumentException ex) {
			throw new IOException("The earlier bill of materials '" + previous
				+ "' is neither an existing file nor the coordinates of an artifact.", ex);
		}
		try {
			return repositorySystem.resolveArtifact(session.getRepositorySession(),
				new ArtifactRequest(artifact, project.getRemoteProjectRepositories(), null)).getArtifact().getFile();
		} catch (ArtifactResolutionException ex) {
			throw new IOException("Cannot resolve the earlier bill of materials '" + previous + "': "
				+ ex.getMessage(), ex);
		}
	}

	private static List<LibraryChange> changes(DependencyReport report,
			List<org.cyclonedx.model.Component> production, List<org.cyclonedx.model.Component> build) {
		if (production == null && build == null) {
			return null;
		}
		List<LibraryChange> result = new ArrayList<>();
		if (production != null) {
			result.addAll(LibraryChange.compare(report, Area.PRODUCTION, production));
		}
		if (build != null) {
			result.addAll(LibraryChange.compare(report, Area.BUILD, build));
		}
		return result;
	}

	private void write(DependencyReport report, List<LibraryChange> changes) throws IOException {
		Instant timestamp = MavenArchiver.parseBuildOutputTimestamp(outputTimestamp).orElse(null);
		Files.createDirectories(outputDirectory.toPath());
		for (Area area : Area.values()) {
			File file = new File(outputDirectory, area.getId() + SbomReader.SBOM_SUFFIX);
			new SbomWriter().write(file, report.getLibraries(area), timestamp);
			// Fails if the document is not valid.
			new SbomReader().read(Files.readAllBytes(file.toPath()), file.getPath());
		}
		new CsvReportWriter(csvSeparator).write(new File(outputDirectory, CSV_FILE_NAME), report.getEntries());
		new HtmlReportWriter(report, changes, timestamp).write(new File(outputDirectory, HTML_FILE_NAME));
	}

	private void log(DependencyReport report) {
		for (Problem problem : report.getProblems()) {
			getLog().warn(problem.subject() + ": " + problem.message());
		}
		getLog().info("Found " + report.getEntries(Area.PRODUCTION).size() + " delivered libraries and "
			+ report.getEntries(Area.BUILD).size() + " that are only used to build and test, see "
			+ new File(outputDirectory, HTML_FILE_NAME));
	}

	private static void check(DependencyReport report, List<LicenseCategory> forbidden) throws MojoFailureException {
		String violations = report.getEntries(Area.PRODUCTION).stream()
			.filter(entry -> forbidden.contains(entry.getLicenseCategory()))
			.map(entry -> "\n   " + entry.getName() + " " + entry.getVersion() + ": "
				+ entry.getLicenseCategory().getId() + " ("
				+ (entry.getLicense().isEmpty() ? "no license" : entry.getLicense()) + ")")
			.collect(Collectors.joining());
		if (!violations.isEmpty()) {
			throw new MojoFailureException("Delivered libraries with licenses that are not allowed:" + violations);
		}
	}

}
