/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.apache.maven.RepositoryUtils;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Model;
import org.apache.maven.model.building.ModelBuildingRequest;
import org.apache.maven.project.DefaultProjectBuildingRequest;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.apache.maven.project.ProjectBuildingException;
import org.apache.maven.project.ProjectBuildingRequest;
import org.eclipse.aether.DefaultRepositorySystemSession;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.ArtifactTypeRegistry;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.collection.CollectResult;
import org.eclipse.aether.collection.DependencyCollectionException;
import org.eclipse.aether.graph.DependencyNode;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.eclipse.aether.util.artifact.JavaScopes;
import org.eclipse.aether.util.graph.transformer.ConflictResolver;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;
import com.top_logic.build.maven.sbom.LibraryList;
import com.top_logic.build.maven.sbom.SbomReader;

/**
 * Resolution of the dependencies of modules and Maven plugins to graphs of {@link Library libraries}.
 *
 * <p>
 * Each artifact and each project model is resolved once. What cannot be resolved is reported as
 * {@link Problem}, the remaining dependencies are still part of the result.
 * </p>
 */
class MavenGraphs {

	private final RepositorySystem _repositorySystem;

	private final RepositorySystemSession _session;

	private final ProjectBuilder _projectBuilder;

	private final ProjectBuildingRequest _modelRequest;

	private final Function<Artifact, Library> _modules;

	private final List<Problem> _problems;

	/** Libraries by their package URL. */
	private final Map<String, Library> _libraries = new HashMap<>();

	/** Descriptions of libraries by the coordinates of their project model. */
	private final Map<String, Optional<Model>> _models = new HashMap<>();

	private final Map<Library, List<LibraryList>> _lists = new IdentityHashMap<>();

	/**
	 * Creates {@link MavenGraphs}.
	 *
	 * @param modules
	 *        The module of the project an artifact belongs to, <code>null</code> for a library.
	 * @param problems
	 *        The list to add problems to.
	 */
	MavenGraphs(RepositorySystem repositorySystem, MavenSession session, ProjectBuilder projectBuilder,
			Function<Artifact, Library> modules, List<Problem> problems) {
		_repositorySystem = repositorySystem;
		// Keep the dependencies omitted in favor of another occurrence of the same artifact.
		_session = new DefaultRepositorySystemSession(session.getRepositorySession())
			.setConfigProperty(ConflictResolver.CONFIG_PROP_VERBOSE, Boolean.TRUE);
		_projectBuilder = projectBuilder;
		_modelRequest = new DefaultProjectBuildingRequest(session.getProjectBuildingRequest())
			.setValidationLevel(ModelBuildingRequest.VALIDATION_LEVEL_MINIMAL)
			.setResolveDependencies(false)
			.setProcessPlugins(false);
		_modules = modules;
		_problems = problems;
	}

	/**
	 * Resolves all dependencies of the given module, independent of their scope.
	 *
	 * @return The root of the graph, <code>null</code> if it cannot be resolved at all.
	 */
	DependencyNode collect(MavenProject project) {
		ArtifactTypeRegistry types = _session.getArtifactTypeRegistry();
		CollectRequest request = new CollectRequest();
		request.setRootArtifact(RepositoryUtils.toArtifact(project.getArtifact()));
		request.setRepositories(project.getRemoteProjectRepositories());
		for (Dependency dependency : project.getDependencies()) {
			request.addDependency(RepositoryUtils.toDependency(dependency, types));
		}
		DependencyManagement management = project.getDependencyManagement();
		if (management != null) {
			for (Dependency dependency : management.getDependencies()) {
				request.addManagedDependency(RepositoryUtils.toDependency(dependency, types));
			}
		}
		return collect(project.getArtifactId(), request);
	}

	/**
	 * Resolves the dependencies of the given artifact as Maven does it for a plugin.
	 *
	 * @param dependencies
	 *        Dependencies to add to the ones of the artifact.
	 * @return The node of the artifact, <code>null</code> if it cannot be resolved at all.
	 */
	DependencyNode collect(Artifact artifact, List<Dependency> dependencies, List<RemoteRepository> repositories) {
		CollectRequest request = new CollectRequest();
		request.setRoot(new org.eclipse.aether.graph.Dependency(artifact, JavaScopes.RUNTIME));
		request.setRepositories(repositories);
		for (Dependency dependency : dependencies) {
			request.addDependency(RepositoryUtils.toDependency(dependency, _session.getArtifactTypeRegistry()));
		}
		return collect(artifact.toString(), request);
	}

	private DependencyNode collect(String subject, CollectRequest request) {
		try {
			return _repositorySystem.collectDependencies(_session, request).getRoot();
		} catch (DependencyCollectionException ex) {
			_problems.add(new Problem(subject, "Cannot resolve all dependencies: " + ex.getMessage()));
			CollectResult result = ex.getResult();
			return result == null ? null : result.getRoot();
		}
	}

	/**
	 * Converts a resolved graph.
	 *
	 * @param start
	 *        The library or module the root of the graph stands for.
	 * @param scopes
	 *        The scopes to include. What is only reachable through a dependency of another scope is
	 *        left out.
	 * @param withFiles
	 *        Whether to resolve the files of the artifacts, too. Only then, the result has their
	 *        checksums and the libraries they ship.
	 */
	LibraryCollection toLibraries(DependencyNode root, Library start, Set<String> scopes, boolean withFiles) {
		LibraryCollection result = new LibraryCollection(start);
		Set<Library> contained = Collections.newSetFromMap(new IdentityHashMap<>());
		contained.add(start);
		if (root != null) {
			Set<DependencyNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
			visited.add(root);
			addDependencies(result, contained, visited, root, start, scopes, withFiles);
		}
		for (Library library : contained) {
			for (LibraryList list : getLists(library)) {
				result.addList(library, list);
			}
		}
		return result;
	}

	private void addDependencies(LibraryCollection result, Set<Library> contained, Set<DependencyNode> visited,
			DependencyNode node, Library library, Set<String> scopes, boolean withFiles) {
		for (DependencyNode child : node.getChildren()) {
			DependencyNode winner = (DependencyNode) child.getData().get(ConflictResolver.NODE_DATA_WINNER);
			DependencyNode selected = winner == null ? child : winner;
			if (!scopes.contains(scope(selected))) {
				continue;
			}
			Library dependency = getLibrary(selected.getArtifact(), selected.getRepositories(), withFiles);
			if (contained.add(dependency)) {
				result.addArtifact(dependency);
			}
			result.addDependency(library, dependency);
			if (visited.add(selected)) {
				addDependencies(result, contained, visited, selected, dependency, scopes, withFiles);
			}
		}
	}

	private static String scope(DependencyNode node) {
		String scope = node.getDependency().getScope();
		return scope == null || scope.isEmpty() ? JavaScopes.COMPILE : scope;
	}

	/**
	 * The library or module the given artifact belongs to.
	 *
	 * @param withFile
	 *        See {@link #toLibraries(DependencyNode, Library, Set, boolean)}.
	 */
	Library getLibrary(Artifact artifact, List<RemoteRepository> repositories, boolean withFile) {
		Library module = _modules.apply(artifact);
		if (module != null) {
			return module;
		}
		org.apache.maven.artifact.Artifact mavenArtifact = RepositoryUtils.toArtifact(artifact);
		String key = artifact.getGroupId() + ":" + artifact.getArtifactId() + ":" + artifact.getExtension() + ":"
			+ artifact.getClassifier() + ":" + artifact.getBaseVersion();
		Library existing = _libraries.get(key);
		if (existing != null) {
			return existing;
		}
		try {
			if (withFile) {
				mavenArtifact.setFile(resolveFile(artifact, repositories));
			}
			Library library = Library.ofArtifact(mavenArtifact, getModel(mavenArtifact));
			// The project model is not required any more, a large number of them does not fit into memory.
			Library result = Library.ofComponent(library.getComponent());
			_libraries.put(key, result);
			if (mavenArtifact.getFile() != null) {
				addLists(result, mavenArtifact.getFile());
			}
			return result;
		} catch (IOException ex) {
			throw new IllegalStateException("Cannot read '" + mavenArtifact + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * Reads the lists of the libraries a module or library ships. They become part of each graph
	 * containing it.
	 *
	 * @param file
	 *        The archive or classes directory.
	 */
	void addLists(Library library, File file) {
		try {
			List<LibraryList> result = new SbomReader().readModule(file);
			if (!result.isEmpty()) {
				_lists.put(library, result);
			}
		} catch (IOException ex) {
			_problems.add(
				new Problem(library.getCoordinates(), "Cannot read the libraries it ships: " + ex.getMessage()));
		}
	}

	/**
	 * All artifacts resolved, without modules of the project.
	 */
	Collection<Library> getLibraries() {
		return _libraries.values();
	}

	/**
	 * The lists of the libraries the given module or library ships.
	 */
	List<LibraryList> getLists(Library library) {
		return _lists.getOrDefault(library, List.of());
	}

	/**
	 * All lists of shipped libraries read.
	 */
	List<LibraryList> getLists() {
		return _lists.values().stream().flatMap(List::stream).toList();
	}

	private File resolveFile(Artifact artifact, List<RemoteRepository> repositories) {
		if (artifact.getFile() != null) {
			return artifact.getFile();
		}
		try {
			return _repositorySystem.resolveArtifact(_session, new ArtifactRequest(artifact, repositories, null))
				.getArtifact().getFile();
		} catch (ArtifactResolutionException ex) {
			_problems.add(new Problem(artifact.toString(),
				"The file cannot be resolved, its checksum and the libraries it ships are missing: "
					+ ex.getMessage()));
			return null;
		}
	}

	/**
	 * The project model of the given library, <code>null</code> if it cannot be resolved.
	 */
	private Model getModel(org.apache.maven.artifact.Artifact artifact) {
		String key = artifact.getGroupId() + ":" + artifact.getArtifactId() + ":" + artifact.getBaseVersion();
		return _models.computeIfAbsent(key, any -> resolveModel(artifact)).orElse(null);
	}

	private Optional<Model> resolveModel(org.apache.maven.artifact.Artifact artifact) {
		try {
			MavenProject project = _projectBuilder.build(artifact, false, _modelRequest).getProject();
			return Optional.of(description(project.getModel()));
		} catch (ProjectBuildingException ex) {
			_problems.add(new Problem(artifact.toString(),
				"The project model cannot be resolved, license and manufacturer are missing: " + ex.getMessage()));
			return Optional.empty();
		}
	}

	/**
	 * The part of the given model that describes the library.
	 */
	private static Model description(Model model) {
		Model result = new Model();
		result.setGroupId(model.getGroupId());
		result.setArtifactId(model.getArtifactId());
		result.setVersion(model.getVersion());
		result.setName(model.getName());
		result.setDescription(model.getDescription());
		result.setUrl(model.getUrl());
		result.setOrganization(model.getOrganization());
		result.setLicenses(model.getLicenses());
		result.setDevelopers(model.getDevelopers());
		result.setScm(model.getScm());
		return result;
	}

	/**
	 * Sets the repositories to search for project models.
	 */
	void setRepositories(List<ArtifactRepository> repositories) {
		_modelRequest.setRemoteRepositories(repositories);
	}

}
