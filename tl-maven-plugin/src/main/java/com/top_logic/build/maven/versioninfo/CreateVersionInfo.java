/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.versioninfo;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.maven.archiver.MavenArchiver;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Model;
import org.apache.maven.model.building.ModelBuildingRequest;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.DefaultProjectBuildingRequest;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.apache.maven.project.ProjectBuildingException;
import org.apache.maven.project.ProjectBuildingRequest;
import org.apache.maven.project.ProjectBuildingResult;
import org.apache.maven.shared.dependency.graph.DependencyCollectorBuilder;
import org.apache.maven.shared.dependency.graph.DependencyCollectorBuilderException;
import org.apache.maven.shared.dependency.graph.DependencyCollectorRequest;
import org.apache.maven.shared.dependency.graph.DependencyNode;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;
import com.top_logic.build.maven.sbom.LibraryList;
import com.top_logic.build.maven.sbom.LicenseCorrections;
import com.top_logic.build.maven.sbom.LicenseNormalizer;
import com.top_logic.build.maven.sbom.MavenDependencies;
import com.top_logic.build.maven.sbom.SbomReader;
import com.top_logic.build.maven.sbom.SbomWriter;
import com.top_logic.build.maven.sbom.VersionInfoWriter;

/**
 * Maven goal to generate a version and dependency overview of an application during packaging.
 *
 * <p>
 * The overview is written in two formats: the version information the application displays, and a
 * software bill of materials (SBOM) in CycloneDX format. Both contain the Maven dependencies of the
 * application and the libraries its modules ship in addition, e.g. NPM packages, see
 * {@link SbomReader}. The bill of materials also has the dependencies between them.
 * </p>
 */
@Mojo(name = "create-version-info", requiresProject = true, threadSafe = true, defaultPhase = LifecyclePhase.PREPARE_PACKAGE, requiresDependencyResolution = ResolutionScope.COMPILE_PLUS_RUNTIME, requiresDependencyCollection = ResolutionScope.COMPILE_PLUS_RUNTIME)
public class CreateVersionInfo extends AbstractMojo {

	/** Default name of the software bill of materials. */
	public static final String SBOM_FILE_NAME = "bom.cdx.json";

	@Parameter(defaultValue = "${project}", readonly = true)
	private MavenProject project;

	@Parameter(defaultValue = "${project.build.directory}/version-info/license/version.json")
	private File versionFile;

	/**
	 * The software bill of materials in CycloneDX JSON format to write. By default, the file
	 * {@value #SBOM_FILE_NAME} in the directory of the version information.
	 */
	@Parameter
	private File sbomFile;

	/**
	 * File with license corrections of the application. Its entries take precedence over those
	 * shipped with this plugin. See {@link LicenseCorrections} for the format.
	 */
	@Parameter(property = "tl.licenseCorrections")
	private File licenseCorrections;

	/**
	 * Creation time noted in the software bill of materials, which is left out if this is not set.
	 */
	@Parameter(defaultValue = "${project.build.outputTimestamp}")
	private String outputTimestamp;

	@Parameter(defaultValue = "")
	private String excludedScopes;

	@Parameter(defaultValue = "${session}", readonly = true, required = true)
	private MavenSession session;

	@Parameter(defaultValue = "${project.remoteArtifactRepositories}", readonly = true, required = true)
	private List<ArtifactRepository> pomRemoteRepositories;

	@Parameter
	private String buildQualifier;

	@Component
	private ProjectBuilder mavenProjectBuilder;

	@Component
	private DependencyCollectorBuilder dependencyCollectorBuilder;

	@Override
	public void execute() throws MojoExecutionException, MojoFailureException {
		try {
			LibraryCollection libraries = collectLibraries();
			adjustLicenses(libraries);

			createDirectory(versionFile);
			new VersionInfoWriter().write(versionFile, buildQualifier, libraries);

			File bom = sbomFile != null ? sbomFile : new File(versionFile.getParentFile(), SBOM_FILE_NAME);
			createDirectory(bom);
			new SbomWriter().write(bom, libraries, timestamp());
		} catch (IOException | IllegalArgumentException ex) {
			throw new MojoExecutionException("Cannot create version information: " + ex.getMessage(), ex);
		}
	}

	private static void createDirectory(File file) {
		File directory = file.getParentFile();
		if (!directory.exists()) {
			directory.mkdirs();
		}
	}

	private Instant timestamp() {
		return MavenArchiver.parseBuildOutputTimestamp(outputTimestamp).orElse(null);
	}

	/**
	 * The Maven dependencies of the application, followed by the libraries shipped by these modules
	 * and the application itself.
	 */
	private LibraryCollection collectLibraries() throws IOException, MojoExecutionException {
		Set<String> excludedScopeSet = excludedScopes == null ? Collections.emptySet()
			: Arrays.asList(excludedScopes.split(",")).stream().map(s -> s.trim()).collect(Collectors.toSet());
		List<Artifact> dependencies = project.getArtifacts().stream()
			.filter(dependency -> !excludedScopeSet.contains(dependency.getScope()))
			.collect(Collectors.toList());

		LibraryCollection result = new LibraryCollection(Library.ofApplication(project.getModel()));
		MavenDependencies mavenDependencies = new MavenDependencies(result);
		Map<Artifact, Library> modules = new LinkedHashMap<>();
		ProjectBuildingRequest request = createProjectBuildingRequest();
		for (Artifact dependency : dependencies) {
			Library module = Library.ofArtifact(dependency, resolveModel(dependency, request));
			mavenDependencies.addArtifact(dependency, module);
			modules.put(dependency, module);
		}
		mavenDependencies.addDependencies(resolveDependencyGraph());

		SbomReader reader = new SbomReader();
		for (Map.Entry<Artifact, Library> module : modules.entrySet()) {
			addLists(result, reader, module.getValue(), module.getKey().getFile());
		}
		addLists(result, reader, result.getApplication(), new File(project.getBuild().getOutputDirectory()));

		for (Library library : result.connectUnreachable()) {
			getLog().warn("Library '" + library + "' is not part of the dependency graph, it is noted as direct "
				+ "dependency of the application.");
		}
		return result;
	}

	private static void addLists(LibraryCollection result, SbomReader reader, Library module, File file)
			throws IOException {
		if (file != null) {
			for (LibraryList list : reader.readModule(file)) {
				result.addList(module, list);
			}
		}
	}

	/**
	 * The dependency graph of the application, including the dependencies that were omitted because
	 * the same artifact (maybe in another version) is selected at another place.
	 */
	private DependencyNode resolveDependencyGraph() throws MojoExecutionException {
		ProjectBuildingRequest request = new DefaultProjectBuildingRequest(session.getProjectBuildingRequest());
		request.setProject(project);
		try {
			return dependencyCollectorBuilder.collectDependencyGraph(new DependencyCollectorRequest(request));
		} catch (DependencyCollectorBuilderException ex) {
			throw new MojoExecutionException("Cannot resolve the dependency graph: " + ex.getMessage(), ex);
		}
	}

	private void adjustLicenses(LibraryCollection libraries) throws IOException {
		List<LicenseCorrections> allCorrections = new ArrayList<>();
		LicenseCorrections ownCorrections = null;
		if (licenseCorrections != null) {
			ownCorrections = LicenseCorrections.load(licenseCorrections);
			allCorrections.add(ownCorrections);
		}
		allCorrections.add(LicenseCorrections.loadDefault());

		LicenseNormalizer normalizer = new LicenseNormalizer(allCorrections);
		normalizer.normalize(libraries.getApplication());
		libraries.getLibraries().forEach(normalizer::normalize);

		if (ownCorrections != null) {
			for (String purl : ownCorrections.getUnmatched()) {
				getLog().warn("License correction for '" + purl + "' in '" + ownCorrections.getSource()
					+ "' matches no library of the application.");
			}
		}
	}

	private ProjectBuildingRequest createProjectBuildingRequest() {
		return new DefaultProjectBuildingRequest(session.getProjectBuildingRequest())
			.setValidationLevel(ModelBuildingRequest.VALIDATION_LEVEL_MINIMAL)
			// We already have the relevant part of the dependency tree
			// Re-resolving risks including e.g. excluded artifacts
			.setResolveDependencies(false)
			// We don't care about plugin licensing
			.setProcessPlugins(false)
			.setRemoteRepositories(pomRemoteRepositories);
	}

	/**
	 * The project model of the given dependency, <code>null</code> if it cannot be resolved.
	 */
	private Model resolveModel(Artifact dependency, ProjectBuildingRequest request) {
		try {
			ProjectBuildingResult result = mavenProjectBuilder.build(dependency, true, request);
			MavenProject dependencyProject = result.getProject();
			if (dependencyProject == null) {
				getLog().error("Cannot resolve POM of dependency '" + dependency + "': " + result.getProblems());
				return null;
			}
			return dependencyProject.getModel();
		} catch (ProjectBuildingException ex) {
			getLog().error("Error while resolving POM of dependency '" + dependency + "': " + ex.getMessage());
			return null;
		}
	}

}
