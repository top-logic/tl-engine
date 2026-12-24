/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Extension;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.plugin.logging.Log;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.cyclonedx.model.Component;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.util.artifact.JavaScopes;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;
import com.top_logic.build.maven.sbom.LibraryList;
import com.top_logic.build.maven.sbom.LicenseNormalizer;
import com.top_logic.build.maven.sbom.NpmPackages;

/**
 * Search for the libraries all modules of the running Maven build use.
 *
 * <ul>
 * <li>{@link Area#PRODUCTION} are the dependencies of delivered modules in the scopes
 * <code>compile</code> and <code>runtime</code>, and the libraries these modules and dependencies list
 * as shipped.</li>
 * <li>{@link Area#BUILD} are the dependencies of all scopes and modules, the Maven plugins and
 * extensions with their dependencies, the artifacts named in the configuration of plugins (e.g.
 * annotation processors), all packages npm installs, and Node.</li>
 * </ul>
 */
public class ProjectAnalyzer {

	private static final String PACKAGING_POM = "pom";

	private static final String TYPE_JAR = "jar";

	private static final Set<String> DELIVERED_SCOPES = Set.of(JavaScopes.COMPILE, JavaScopes.RUNTIME);

	private static final Set<String> ALL_SCOPES =
		Set.of(JavaScopes.COMPILE, JavaScopes.RUNTIME, JavaScopes.PROVIDED, JavaScopes.TEST, JavaScopes.SYSTEM);

	private static final String GROUP_ID = "groupId";

	private static final String ARTIFACT_ID = "artifactId";

	private static final String VERSION = "version";

	private static final String CLASSIFIER = "classifier";

	private static final String TYPE = "type";

	private final MavenSession _session;

	private final Log _log;

	private final MavenGraphs _graphs;

	private final Map<MavenProject, Library> _libraries = new LinkedHashMap<>();

	private final Map<String, Library> _modulesByCoordinates = new HashMap<>();

	private final List<ProjectModule> _modules = new ArrayList<>();

	private final List<Usage> _usages = new ArrayList<>();

	private final Map<Component, LibraryKind> _kinds = new IdentityHashMap<>();

	private final List<Problem> _problems = new ArrayList<>();

	/** The artifacts used by plugins, by their coordinates and additional dependencies. */
	private final Map<String, BuildArtifact> _buildArtifacts = new LinkedHashMap<>();

	private final Map<String, Library> _tools = new HashMap<>();

	/**
	 * Creates a {@link ProjectAnalyzer}.
	 */
	public ProjectAnalyzer(MavenSession session, RepositorySystem repositorySystem, ProjectBuilder projectBuilder,
			Log log) {
		_session = session;
		_log = log;
		_graphs = new MavenGraphs(repositorySystem, session, projectBuilder,
			artifact -> getModule(artifact.getGroupId(), artifact.getArtifactId(), artifact.getBaseVersion()),
			_problems);
	}

	private Library getModule(String groupId, String artifactId, String version) {
		return _modulesByCoordinates.get(coordinates(groupId, artifactId, version));
	}

	private static String coordinates(String groupId, String artifactId, String version) {
		return groupId + ":" + artifactId + ":" + version;
	}

	/**
	 * Analyzes the modules of the build.
	 *
	 * @param reporting
	 *        The module that only exists to create the report, <code>null</code> if there is none. It is
	 *        listed as module, but what it requires is left out.
	 * @param normalizer
	 *        Adjustment of the licenses.
	 */
	public DependencyReport analyze(MavenProject reporting, ModuleClassifier classifier, LicenseNormalizer normalizer,
			LicenseCategories categories) {
		MavenProject root = _session.getTopLevelProject();
		List<MavenProject> projects = _session.getProjects();
		setRepositories(projects);
		for (MavenProject project : _session.getAllProjects()) {
			Library module = Library.ofModule(project.getModel());
			_libraries.put(project, module);
			_modules.add(classifier.classify(module));
			_modulesByCoordinates.put(
				coordinates(project.getGroupId(), project.getArtifactId(), project.getVersion()), module);
			readShippedLibraries(project, module);
			if (!projects.contains(project)) {
				_problems.add(new Problem(project.getArtifactId(),
					"The module is not part of this Maven invocation, its dependencies are missing."));
			}
		}
		for (String pattern : classifier.getUnmatched()) {
			_problems.add(new Problem(pattern, "The pattern of modules that are not delivered matches no module."));
		}

		Map<Library, ProjectModule> modules = new IdentityHashMap<>();
		_modules.forEach(module -> modules.put(module.library(), module));
		List<MavenProject> analyzed = projects.stream().filter(project -> project != reporting).toList();
		int count = 0;
		for (MavenProject project : analyzed) {
			_log.info("Analyzing module " + project.getArtifactId() + " [" + ++count + "/" + analyzed.size() + "]");
			analyze(project, modules.get(_libraries.get(project)));
		}
		_log.info("Analyzing " + _buildArtifacts.size() + " Maven plugins and other artifacts of the build.");
		_buildArtifacts.values().forEach(this::analyze);
		checkClassification(modules);

		for (LibraryList list : _graphs.getLists()) {
			noteKind(list);
		}
		_graphs.getLibraries().forEach(normalizer::normalize);
		_libraries.values().forEach(normalizer::normalize);
		_kinds.keySet().forEach(component -> normalizer.normalize(Library.ofComponent(component)));

		Supplier<Library> project = () -> {
			Library result = Library.ofApplication(root.getModel());
			normalizer.normalize(result);
			return result;
		};
		return new DependencyReport(project, _modules, _usages, _kinds, categories, _problems);
	}

	private void setRepositories(List<MavenProject> projects) {
		Set<ArtifactRepository> repositories = new LinkedHashSet<>();
		projects.forEach(project -> repositories.addAll(project.getRemoteArtifactRepositories()));
		projects.forEach(project -> repositories.addAll(project.getPluginArtifactRepositories()));
		_graphs.setRepositories(new ArrayList<>(repositories));
	}

	private void readShippedLibraries(MavenProject project, Library module) {
		if (PACKAGING_POM.equals(project.getPackaging())) {
			return;
		}
		File classes = new File(project.getBuild().getOutputDirectory());
		if (classes.isDirectory()) {
			_graphs.addLists(module, classes);
		} else if (new File(project.getBasedir(), "src/main").isDirectory()) {
			_problems.add(new Problem(project.getArtifactId(), "The module is not built, there is no directory '"
				+ classes + "'. The NPM packages and the third-party code it ships are missing."));
		}
	}

	private void noteKind(LibraryList list) {
		LibraryKind kind = switch (list.getOrigin()) {
			case SOURCES -> LibraryKind.CHECKED_IN;
			case NPM, WEBJAR -> LibraryKind.NPM;
			case MAVEN -> LibraryKind.MAVEN;
		};
		list.getComponents().forEach(component -> _kinds.put(component, kind));
	}

	private void analyze(MavenProject project, ProjectModule module) {
		Library library = module.library();
		DependencyNode dependencies = _graphs.collect(project);
		if (module.delivered()) {
			_usages.add(new Usage(Area.PRODUCTION,
				_graphs.toLibraries(dependencies, library, DELIVERED_SCOPES, true), List.of(library)));
		}
		LibraryCollection build = _graphs.toLibraries(dependencies, library, ALL_SCOPES, true);
		addFrontends(project, module, build);
		addBuildArtifacts(project, library, build);
		_usages.add(new Usage(Area.BUILD, build, List.of(library)));
	}

	private void addFrontends(MavenProject project, ProjectModule module, LibraryCollection build) {
		List<Frontend> frontends = Frontend.of(project);
		for (Frontend frontend : frontends) {
			try {
				for (Component tool : frontend.getTools()) {
					Library library = _tools.computeIfAbsent(tool.getPurl(), key -> Library.ofComponent(tool));
					_kinds.put(library.getComponent(), LibraryKind.TOOL);
					addDependency(build, module.library(), library);
				}
				if (!frontend.hasDependencies()) {
					continue;
				}
				NpmPackages packages = NpmPackages.load(frontend.workingDirectory(), frontend.installDirectory());
				LibraryList list = packages.toList();
				noteKind(list);
				build.addList(module.library(), list);
				if (module.delivered() && packages.hasRuntimePackages() && !listsPackages(module.library())) {
					_problems.add(new Problem(module.name(), "The NPM packages required at runtime in '"
						+ frontend.workingDirectory() + "' are not listed as shipped. Either the module is not built, "
						+ "or the goal npm-libraries is missing. They are part of the area '" + Area.BUILD.getId()
						+ "'."));
				}
			} catch (IOException ex) {
				_problems.add(new Problem(module.name(), "Cannot determine the NPM packages: " + ex.getMessage()));
			}
		}

		try {
			for (File directory : Frontend.findOthers(project, frontends)) {
				_problems.add(new Problem(module.name(), "The NPM packages required in '"
					+ project.getBasedir().toPath().relativize(directory.toPath())
					+ "' are missing, because the Maven build does not use this directory."));
			}
		} catch (IOException ex) {
			_problems.add(new Problem(module.name(), "Cannot search for NPM packages: " + ex.getMessage()));
		}
	}

	private boolean listsPackages(Library module) {
		return _graphs.getLists(module).stream().anyMatch(list -> list.getOrigin() == LibraryList.Origin.NPM);
	}

	private static void addDependency(LibraryCollection collection, Library library, Library dependency) {
		if (!collection.getLibraries().contains(dependency)) {
			collection.addArtifact(dependency);
		}
		collection.addDependency(library, dependency);
	}

	private void addBuildArtifacts(MavenProject project, Library module, LibraryCollection build) {
		for (Plugin plugin : project.getBuildPlugins()) {
			addBuildArtifact(project, module, build, LibraryKind.PLUGIN, plugin.getGroupId(), plugin.getArtifactId(),
				plugin.getVersion(), null, TYPE_JAR, plugin.getDependencies());
			addConfiguredArtifacts(project, module, build, plugin.getConfiguration());
			for (PluginExecution execution : plugin.getExecutions()) {
				addConfiguredArtifacts(project, module, build, execution.getConfiguration());
			}
		}
		for (Extension extension : project.getBuildExtensions()) {
			addBuildArtifact(project, module, build, LibraryKind.PLUGIN, extension.getGroupId(),
				extension.getArtifactId(), extension.getVersion(), null, TYPE_JAR, List.of());
		}
	}

	/**
	 * Adds the artifacts the given configuration of a plugin names with their complete coordinates,
	 * e.g. annotation processors and doclets.
	 */
	private void addConfiguredArtifacts(MavenProject project, Library module, LibraryCollection build,
			Object configuration) {
		if (!(configuration instanceof Xpp3Dom element)) {
			return;
		}
		String groupId = value(element, GROUP_ID);
		String artifactId = value(element, ARTIFACT_ID);
		String version = value(element, VERSION);
		if (groupId != null && artifactId != null && version != null) {
			String type = value(element, TYPE);
			addBuildArtifact(project, module, build, LibraryKind.MAVEN, groupId, artifactId, version,
				value(element, CLASSIFIER), type == null ? TYPE_JAR : type, List.of());
		}
		for (Xpp3Dom child : element.getChildren()) {
			addConfiguredArtifacts(project, module, build, child);
		}
	}

	private static String value(Xpp3Dom element, String name) {
		Xpp3Dom child = element.getChild(name);
		return child == null || child.getValue() == null || child.getValue().isBlank() ? null
			: child.getValue().trim();
	}

	private void addBuildArtifact(MavenProject project, Library module, LibraryCollection build, LibraryKind kind,
			String groupId, String artifactId, String version, String classifier, String type,
			List<Dependency> dependencies) {
		if (version == null) {
			_problems.add(new Problem(module.getComponent().getName(),
				"The plugin '" + groupId + ":" + artifactId + "' is missing, because its version is not specified."));
			return;
		}
		Library own = getModule(groupId, artifactId, version);
		if (own != null) {
			if (own != module) {
				addDependency(build, module, own);
			}
			return;
		}
		Artifact artifact = new DefaultArtifact(groupId, artifactId, classifier, type, version);
		String key = artifact + dependencies.stream()
			.map(dependency -> "|" + dependency.getManagementKey() + ":" + dependency.getVersion()
				+ dependency.getExclusions().stream()
					.map(exclusion -> "!" + exclusion.getGroupId() + ":" + exclusion.getArtifactId())
					.collect(Collectors.joining()))
			.collect(Collectors.joining());
		List<Library> modules = _buildArtifacts.computeIfAbsent(key, any -> new BuildArtifact(artifact, dependencies,
			kind, kind == LibraryKind.PLUGIN ? project.getRemotePluginRepositories()
				: project.getRemoteProjectRepositories(),
			new ArrayList<>())).modules();
		if (!modules.contains(module)) {
			modules.add(module);
		}
	}

	private void analyze(BuildArtifact used) {
		DependencyNode node = _graphs.collect(used.artifact(), used.dependencies(), used.repositories());
		Artifact artifact = node == null || node.getArtifact() == null ? used.artifact() : node.getArtifact();
		Library library = _graphs.getLibrary(artifact, used.repositories(), false);
		if (used.kind() == LibraryKind.PLUGIN) {
			_kinds.put(library.getComponent(), used.kind());
		}
		// Files of plugins that are configured but never executed in the build would have to be downloaded.
		_usages.add(new Usage(Area.BUILD, _graphs.toLibraries(node, library, DELIVERED_SCOPES, false),
			used.modules()));
	}

	/**
	 * Reports modules that are delivered by another module against their classification.
	 */
	private void checkClassification(Map<Library, ProjectModule> modules) {
		Set<Library> reported = Collections.newSetFromMap(new IdentityHashMap<>());
		for (Usage usage : _usages) {
			if (usage.area() != Area.PRODUCTION) {
				continue;
			}
			for (Library library : usage.graph().getLibraries()) {
				ProjectModule module = modules.get(library);
				if (module != null && !module.delivered() && reported.add(library)) {
					_problems.add(new Problem(module.name(), "The module is classified as not delivered, but the "
						+ "delivered module '" + usage.graph().getApplication().getComponent().getName()
						+ "' requires it. What it requires itself is part of the area '" + Area.PRODUCTION.getId()
						+ "'."));
				}
			}
		}
	}

	/**
	 * An artifact a Maven plugin consists of or uses.
	 */
	private record BuildArtifact(Artifact artifact, List<Dependency> dependencies, LibraryKind kind,
			List<RemoteRepository> repositories, List<Library> modules) {
		// Pure data.
	}

}
