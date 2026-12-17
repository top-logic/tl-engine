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
import java.util.stream.Stream;

import org.apache.maven.archiver.MavenArchiver;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.MavenProjectHelper;
import org.apache.maven.project.ProjectBuilder;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.Artifact;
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
 * The goal is called once in the root directory of the project, after its modules were built with
 * <code>mvn install</code>: <code>mvn com.top-logic:tl-maven-plugin:dependency-report</code>. It writes
 * </p>
 *
 * <ul>
 * <li>a software bill of materials (SBOM) in CycloneDX format for the libraries delivered and one for
 * those only used to build and test, named <code>production.cdx.json</code> and
 * <code>build.cdx.json</code>,</li>
 * <li>the report {@value #HTML_FILE_NAME} with licenses, libraries in several versions, changes and
 * problems,</li>
 * <li>the list of all libraries {@value #CSV_FILE_NAME}.</li>
 * </ul>
 *
 * <p>
 * To publish these files with a release, the goal is bound to a module of its own, see
 * {@link #attach}. The dependencies of that module only determine the order of the build, they are not
 * part of the report.
 * </p>
 */
@Mojo(name = "dependency-report", requiresProject = true, aggregator = true, inheritByDefault = false, threadSafe = true)
public class CreateDependencyReport extends AbstractMojo {

	/** Name of the report in the {@link #outputDirectory}. */
	public static final String HTML_FILE_NAME = "dependency-report.html";

	/** Name of the list of libraries in the {@link #outputDirectory}. */
	public static final String CSV_FILE_NAME = "dependency-report.csv";

	/** Type of the attached bills of materials, their classifier is the {@link Area#getId() area}. */
	private static final String SBOM_TYPE = "json";

	/** Type of the attached report. */
	private static final String HTML_TYPE = "html";

	/** Type of the attached list of libraries. */
	private static final String CSV_TYPE = "csv";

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
	 * Each value is a pattern of the form <code>groupId:artifactId</code> or <code>artifactId</code>,
	 * with <code>*</code> standing for any characters.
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
	 * (<code>groupId:artifactId[:extension[:classifier]]:version</code>), e.g. of a report published with
	 * a release, see {@link #attach}. If it does not exist, the report notes this as problem and lists
	 * no changes.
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
	 * The license categories that make the build fail, if there is a delivered library in one of them:
	 * <code>permissive</code>, <code>weak-copyleft</code>, <code>strong-copyleft</code>,
	 * <code>other</code> (proprietary licenses and those restricting the use), or
	 * <code>undetermined</code> (no license, or one that is not assigned to a category). By default, the
	 * build does not fail. The report is written in any case.
	 */
	@Parameter(property = "tl.dependencyReport.failOnLicenseCategories")
	private List<String> failOnLicenseCategories;

	/**
	 * The character between two values of the list of libraries. Excel expects the list separator of the
	 * regional settings, which is a semicolon in countries with a decimal comma.
	 */
	@Parameter(property = "tl.dependencyReport.csvSeparator", defaultValue = ";")
	private char csvSeparator;

	/**
	 * Whether to attach the files to the module the goal is executed for, so that they are installed and
	 * deployed as its artifacts: the bills of materials with the type <code>json</code> and the
	 * classifiers <code>production</code> and <code>build</code>, the report with the type
	 * <code>html</code>, and the list of libraries with the type <code>csv</code>.
	 *
	 * <p>
	 * The goal must be bound to the phase <code>package</code> of a module of its own then, which has
	 * dependencies on the other modules, so that Maven builds it last. The build fails if there is a module
	 * that is not built yet or not part of the Maven invocation, because the report would be incomplete.
	 * </p>
	 */
	@Parameter(property = "tl.dependencyReport.attach", defaultValue = "false")
	private boolean attach;

	/**
	 * Creation time noted in the files, which is left out if this is not set. The format is that of the
	 * property <code>project.build.outputTimestamp</code> for reproducible builds.
	 */
	@Parameter(defaultValue = "${project.build.outputTimestamp}")
	private String outputTimestamp;

	@Component
	private RepositorySystem repositorySystem;

	@Component
	private MavenProjectHelper projectHelper;

	@Component
	private ProjectBuilder projectBuilder;

	@Override
	public void execute() throws MojoExecutionException, MojoFailureException {
		if (attach) {
			checkModules();
		}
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
			List<Problem> problems = new ArrayList<>();
			EarlierSbom earlier = new EarlierSbom(project.getBasedir(), this::resolve, problems::add);
			List<org.cyclonedx.model.Component> production = earlier.read(previousProduction);
			List<org.cyclonedx.model.Component> build = earlier.read(previousBuild);

			DependencyReport report = new ProjectAnalyzer(session, repositorySystem, projectBuilder, getLog())
				.analyze(attach ? project : null, new ModuleClassifier(nonNull(undeliveredModules)),
					new LicenseNormalizer(corrections), categories);
			problems.forEach(report::addProblem);
			write(report, changes(report, production, build));
			log(report);
			if (attach) {
				attachFiles();
			}
			check(report, forbidden);
		} catch (IOException | IllegalArgumentException ex) {
			throw new MojoExecutionException("Cannot create the dependency report: " + ex.getMessage(), ex);
		}
	}

	private static List<String> nonNull(List<String> values) {
		return values == null ? List.of() : values;
	}

	/**
	 * Checks that the report can have the libraries of all modules.
	 *
	 * <p>
	 * Maven orders the modules by their dependencies. One that is built later, or at the same time, has no
	 * list of its libraries yet.
	 * </p>
	 */
	private void checkModules() throws MojoFailureException {
		if (session.getProjects().size() < session.getAllProjects().size()) {
			throw new MojoFailureException("Only a report on all modules can be attached, but "
				+ names(session.getAllProjects().stream().filter(module -> !session.getProjects().contains(module)))
				+ " are not part of this Maven invocation.");
		}
		String unfinished = names(session.getProjects().stream()
			.filter(module -> module != project && session.getResult().getBuildSummary(module) == null));
		if (!unfinished.isEmpty()) {
			throw new MojoFailureException("The module '" + project.getArtifactId()
				+ "' attaching the report must be built last. Add dependencies on these modules to its POM: "
				+ unfinished);
		}
	}

	private static String names(Stream<MavenProject> modules) {
		return modules.map(MavenProject::getArtifactId).collect(Collectors.joining(", "));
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
			File file = sbomFile(area);
			new SbomWriter().write(file, report.getLibraries(area), timestamp);
			// Fails if the document is not valid.
			new SbomReader().read(Files.readAllBytes(file.toPath()), file.getPath());
		}
		new CsvReportWriter(csvSeparator).write(new File(outputDirectory, CSV_FILE_NAME), report.getEntries());
		new HtmlReportWriter(report, changes, timestamp).write(new File(outputDirectory, HTML_FILE_NAME));
	}

	private void attachFiles() {
		for (Area area : Area.values()) {
			projectHelper.attachArtifact(project, SBOM_TYPE, area.getId(), sbomFile(area));
		}
		projectHelper.attachArtifact(project, HTML_TYPE, new File(outputDirectory, HTML_FILE_NAME));
		projectHelper.attachArtifact(project, CSV_TYPE, new File(outputDirectory, CSV_FILE_NAME));
	}

	private File sbomFile(Area area) {
		return new File(outputDirectory, area.getId() + SbomReader.SBOM_SUFFIX);
	}

	private File resolve(Artifact artifact) throws ArtifactResolutionException {
		return repositorySystem.resolveArtifact(session.getRepositorySession(),
			new ArtifactRequest(artifact, project.getRemoteProjectRepositories(), null)).getArtifact().getFile();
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
