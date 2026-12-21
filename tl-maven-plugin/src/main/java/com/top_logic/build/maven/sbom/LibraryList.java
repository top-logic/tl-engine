/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.cyclonedx.model.Component;

/**
 * The libraries a module ships in addition to its Maven dependencies, with the relations between
 * them.
 *
 * @see SbomReader
 */
public class LibraryList {

	/**
	 * Where the libraries of a {@link LibraryList} come from.
	 */
	public enum Origin {
		/** A hand-maintained list of third-party code in the sources of the module. */
		SOURCES,

		/** The packages npm has installed. */
		NPM,

		/** Maven artifacts whose code is part of scripts compiled from Java, see {@link CreateGwtLibraryList}. */
		MAVEN,

		/** The npm package a webjar serves, see {@link WebjarPackages}. */
		WEBJAR;
	}

	private final List<Component> _components;

	private final List<Component> _direct;

	private final Map<Component, List<Component>> _dependencies;

	private final Origin _origin;

	/**
	 * Creates a {@link LibraryList}.
	 *
	 * @param components
	 *        The libraries of the list.
	 * @param roots
	 *        The libraries the list declares as direct dependencies of the module.
	 * @param dependencies
	 *        The dependencies between the libraries, by object identity of the dependent one.
	 * @param origin
	 *        See {@link #getOrigin()}.
	 */
	LibraryList(List<Component> components, List<Component> roots, Map<Component, List<Component>> dependencies,
			Origin origin) {
		_origin = origin;
		_components = components;
		_dependencies = dependencies;
		_direct = connect(roots);
	}

	/**
	 * The given libraries, plus those needed to reach every library of the list.
	 */
	private List<Component> connect(List<Component> roots) {
		List<Component> result = new ArrayList<>(roots);
		Set<Component> reached = Collections.newSetFromMap(new IdentityHashMap<>());
		roots.forEach(root -> reach(reached, root));

		Set<Component> targets = Collections.newSetFromMap(new IdentityHashMap<>());
		_dependencies.values().forEach(targets::addAll);

		// Libraries nothing depends on first, what is left is part of a cycle.
		for (boolean cyclic : new boolean[] { false, true }) {
			for (Component component : _components) {
				if (!reached.contains(component) && (cyclic || !targets.contains(component))) {
					result.add(component);
					reach(reached, component);
				}
			}
		}
		return result;
	}

	private void reach(Set<Component> reached, Component start) {
		Deque<Component> pending = new ArrayDeque<>();
		pending.add(start);
		while (!pending.isEmpty()) {
			Component component = pending.remove();
			if (reached.add(component)) {
				pending.addAll(getDependencies(component));
			}
		}
	}

	/**
	 * The libraries of the list.
	 */
	public List<Component> getComponents() {
		return _components;
	}

	/**
	 * Where the libraries come from.
	 */
	public Origin getOrigin() {
		return _origin;
	}

	/**
	 * The libraries the module shipping this list uses directly.
	 *
	 * <p>
	 * Besides those the list declares, these are the libraries without any relation leading to them.
	 * Every library of the list is reachable from them.
	 * </p>
	 */
	public List<Component> getDirect() {
		return _direct;
	}

	/**
	 * The libraries the given library of this list depends on.
	 */
	public List<Component> getDependencies(Component component) {
		return _dependencies.getOrDefault(component, List.of());
	}

}
