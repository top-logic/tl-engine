/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.HashMap;
import java.util.Map;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.shared.dependency.graph.DependencyCollectorBuilder;
import org.apache.maven.shared.dependency.graph.DependencyNode;

/**
 * The Maven artifacts in a {@link LibraryCollection}, to which the dependencies between them are
 * added from the dependency graph resolved by Maven.
 */
public class MavenDependencies {

	private final LibraryCollection _libraries;

	/** The contained artifacts by their identity without version. */
	private final Map<String, Library> _artifacts = new HashMap<>();

	/**
	 * Creates {@link MavenDependencies} without artifacts.
	 *
	 * @param libraries
	 *        The collection to add the artifacts and their dependencies to.
	 */
	public MavenDependencies(LibraryCollection libraries) {
		_libraries = libraries;
	}

	/**
	 * Adds an artifact to the collection.
	 *
	 * @param library
	 *        The description of the artifact.
	 */
	public void addArtifact(Artifact artifact, Library library) {
		_artifacts.put(key(artifact), library);
		_libraries.addArtifact(library);
	}

	/**
	 * Adds the dependencies between the contained artifacts.
	 *
	 * <p>
	 * An artifact is contained in a single version, the one Maven selected. A dependency on another
	 * version is therefore one on the selected version. Dependencies from or to an artifact that is
	 * not contained are ignored.
	 * </p>
	 *
	 * @param root
	 *        The node of the application. The graph must have nodes for the dependencies Maven
	 *        omitted in favor of another occurrence of the same artifact, as the one created by a
	 *        {@link DependencyCollectorBuilder}. Otherwise, such dependencies are missing.
	 */
	public void addDependencies(DependencyNode root) {
		addDependencies(_libraries.getApplication(), root);
	}

	private void addDependencies(Library library, DependencyNode node) {
		for (DependencyNode child : node.getChildren()) {
			Library dependency = _artifacts.get(key(child.getArtifact()));
			if (library != null && dependency != null) {
				_libraries.addDependency(library, dependency);
			}
			// An artifact that is not contained may hold the only complete node of a contained one.
			addDependencies(dependency, child);
		}
	}

	private static String key(Artifact artifact) {
		String classifier = artifact.hasClassifier() ? artifact.getClassifier() : "";
		return artifact.getGroupId() + ":" + artifact.getArtifactId() + ":" + PackageUrls.extension(artifact) + ":"
			+ classifier;
	}

}
