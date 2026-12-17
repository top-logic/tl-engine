/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.cyclonedx.model.Component;

/**
 * The libraries of an application and the dependencies between them.
 *
 * <p>
 * Each library is contained once, in the order they were added. The dependencies form a graph that
 * starts at the {@link #getApplication() application}.
 * </p>
 */
public class LibraryCollection {

	private final Library _application;

	private final List<Library> _libraries = new ArrayList<>();

	private final Map<String, Library> _byCoordinates = new HashMap<>();

	private final Map<Library, Set<Library>> _dependencies = new HashMap<>();

	/**
	 * Creates a {@link LibraryCollection} without libraries.
	 *
	 * @param application
	 *        The application using the libraries.
	 */
	public LibraryCollection(Library application) {
		_application = application;
	}

	/**
	 * Adds a Maven artifact.
	 *
	 * <p>
	 * Artifacts of the same module with different classifiers are separate libraries.
	 * </p>
	 */
	public void addArtifact(Library artifact) {
		_byCoordinates.putIfAbsent(artifact.getCoordinates(), artifact);
		_libraries.add(artifact);
	}

	/**
	 * Adds the libraries of the given list with their dependencies.
	 *
	 * <p>
	 * For a library that is contained in the same version already, only its dependencies are added.
	 * </p>
	 *
	 * @param module
	 *        The {@link #getApplication() application} or contained library that ships the libraries.
	 */
	public void addList(Library module, LibraryList list) {
		for (Component component : list.getComponents()) {
			addComponent(component);
		}
		for (Component component : list.getDirect()) {
			addDependency(module, lookup(component));
		}
		for (Component component : list.getComponents()) {
			Library library = lookup(component);
			for (Component dependency : list.getDependencies(component)) {
				addDependency(library, lookup(dependency));
			}
		}
	}

	private void addComponent(Component component) {
		Library library = Library.ofComponent(component);
		if (_byCoordinates.putIfAbsent(library.getCoordinates(), library) == null) {
			_libraries.add(library);
		}
	}

	private Library lookup(Component component) {
		return _byCoordinates.get(Library.ofComponent(component).getCoordinates());
	}

	/**
	 * Adds the information that one library directly depends on another one.
	 *
	 * @param library
	 *        The {@link #getApplication() application} or a contained library.
	 * @param dependency
	 *        A contained library.
	 */
	public void addDependency(Library library, Library dependency) {
		if (library != dependency) {
			_dependencies.computeIfAbsent(library, key -> new LinkedHashSet<>()).add(dependency);
		}
	}

	/**
	 * Makes each library that is not reachable from the application a direct dependency of it.
	 *
	 * @return The libraries that were not reachable.
	 */
	public List<Library> connectUnreachable() {
		List<Library> result = new ArrayList<>();
		Set<Library> reached = new HashSet<>();
		reach(reached, _application);
		for (Library library : _libraries) {
			if (!reached.contains(library)) {
				result.add(library);
				addDependency(_application, library);
				reach(reached, library);
			}
		}
		return result;
	}

	private void reach(Set<Library> reached, Library start) {
		Deque<Library> pending = new ArrayDeque<>();
		pending.add(start);
		while (!pending.isEmpty()) {
			Library library = pending.remove();
			if (reached.add(library)) {
				pending.addAll(getDependencies(library));
			}
		}
	}

	/**
	 * The application using the libraries.
	 */
	public Library getApplication() {
		return _application;
	}

	/**
	 * The libraries in the order they were added.
	 */
	public List<Library> getLibraries() {
		return Collections.unmodifiableList(_libraries);
	}

	/**
	 * The libraries the given library or {@link #getApplication() application} directly depends on,
	 * in the order they were added.
	 */
	public Collection<Library> getDependencies(Library library) {
		return Collections.unmodifiableCollection(_dependencies.getOrDefault(library, Set.of()));
	}

}
