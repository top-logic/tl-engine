/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.Property;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;

/**
 * Overview of the libraries all modules of a project use.
 *
 * <p>
 * Each library belongs to exactly one {@link Area}: to {@link Area#PRODUCTION}, if it is used there by
 * at least one module, otherwise to {@link Area#BUILD}.
 * </p>
 */
public class DependencyReport {

	/** Name of the {@link Property} of the described project with the {@link Area} of the document. */
	public static final String AREA_PROPERTY = "toplogic:area";

	private final Supplier<Library> _project;

	private final List<ProjectModule> _modules;

	private final Set<Library> _moduleLibraries = Collections.newSetFromMap(new IdentityHashMap<>());

	private final List<Usage> _usages;

	private final Map<Component, LibraryKind> _kinds;

	private final LicenseCategories _categories;

	private final List<Problem> _problems;

	private final LibraryCollection _production;

	private final LibraryCollection _build;

	/** Coordinates of the libraries in {@link #_production}. */
	private final Set<String> _delivered = new HashSet<>();

	private final List<LibraryEntry> _entries;

	/**
	 * Creates a {@link DependencyReport}.
	 *
	 * @param project
	 *        Creates the description of the root of the project. Each bill of materials has its own one.
	 * @param modules
	 *        The modules of the project, may include its root.
	 * @param usages
	 *        The libraries the modules use.
	 * @param kinds
	 *        The kind of each library by the identity of its component. The default is
	 *        {@link LibraryKind#MAVEN}.
	 */
	public DependencyReport(Supplier<Library> project, List<ProjectModule> modules, List<Usage> usages,
			Map<Component, LibraryKind> kinds, LicenseCategories categories, List<Problem> problems) {
		_project = project;
		_modules = modules;
		_usages = usages;
		_kinds = kinds;
		_categories = categories;
		_problems = new ArrayList<>(problems);
		modules.forEach(module -> _moduleLibraries.add(module.library()));

		_production = merge(Area.PRODUCTION, library -> true);
		_production.getLibraries().stream()
			.filter(library -> !isModule(library))
			.map(Library::getCoordinates)
			.forEach(_delivered::add);
		_build = merge(Area.BUILD, this::isBuildLibrary);
		_entries = createEntries();
	}

	private boolean isModule(Library library) {
		return _moduleLibraries.contains(library);
	}

	private boolean isBuildLibrary(Library library) {
		return isModule(library) || !_delivered.contains(library.getCoordinates());
	}

	/**
	 * Unites the graphs of the given area.
	 *
	 * <p>
	 * A library that is left out is replaced by its dependencies wherever it is used, so that what is
	 * only reachable through it keeps its place in the graph.
	 * </p>
	 */
	private LibraryCollection merge(Area area, Predicate<Library> filter) {
		Library root = _project.get();
		root.getComponent().addProperty(new Property(AREA_PROPERTY, area.getId()));
		LibraryCollection result = new LibraryCollection(root);
		Map<String, Library> libraries = new HashMap<>();
		for (ProjectModule module : _modules) {
			if (module.library().getCoordinates().equals(root.getCoordinates())) {
				libraries.put(module.library().getReference(), root);
			}
		}
		for (ProjectModule module : _modules) {
			if (area == Area.BUILD || module.delivered()) {
				result.addDependency(root, add(result, libraries, module.library()));
			}
		}

		for (Usage usage : _usages) {
			if (usage.area() != area) {
				continue;
			}
			LibraryCollection graph = usage.graph();
			if (usage.startsAtLibrary()) {
				for (Library start : select(graph, List.of(graph.getApplication()), filter)) {
					for (Library module : usage.modules()) {
						result.addDependency(add(result, libraries, module), add(result, libraries, start));
					}
				}
			}
			for (Library library : nodes(graph)) {
				if (filter.test(library)) {
					Library source = add(result, libraries, library);
					for (Library target : select(graph, graph.getDependencies(library), filter)) {
						result.addDependency(source, add(result, libraries, target));
					}
				}
			}
		}

		for (Library library : result.connectUnreachable()) {
			_problems.add(new Problem(library.getCoordinates(),
				"The library is not part of the dependency graph of any module, the bill of materials of the area '"
					+ area.getId() + "' notes it as direct dependency of the project."));
		}
		return result;
	}

	private static Library add(LibraryCollection collection, Map<String, Library> libraries, Library library) {
		return libraries.computeIfAbsent(library.getReference(), key -> {
			collection.addArtifact(library);
			return library;
		});
	}

	private static List<Library> nodes(LibraryCollection graph) {
		List<Library> result = new ArrayList<>();
		result.add(graph.getApplication());
		result.addAll(graph.getLibraries());
		return result;
	}

	/**
	 * The given libraries, with each one the filter rejects being replaced by its dependencies.
	 */
	private static Set<Library> select(LibraryCollection graph, Collection<Library> start, Predicate<Library> filter) {
		Set<Library> result = new LinkedHashSet<>();
		Set<Library> rejected = new HashSet<>();
		Deque<Library> pending = new ArrayDeque<>(start);
		while (!pending.isEmpty()) {
			Library library = pending.remove();
			if (filter.test(library)) {
				result.add(library);
			} else if (rejected.add(library)) {
				pending.addAll(graph.getDependencies(library));
			}
		}
		return result;
	}

	private List<LibraryEntry> createEntries() {
		Map<String, LibraryEntry> result = new HashMap<>();
		for (Usage usage : _usages) {
			addEntries(result, usage);
		}
		return result.values().stream()
			.sorted(Comparator.comparing(LibraryEntry::getArea)
				.thenComparing(LibraryEntry::getName, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(LibraryEntry::getVersion)
				.thenComparing(LibraryEntry::toString))
			.collect(Collectors.toList());
	}

	private void addEntries(Map<String, LibraryEntry> entries, Usage usage) {
		LibraryCollection graph = usage.graph();
		List<String> modules = usage.modules().stream().map(module -> module.getComponent().getName()).toList();

		Map<Library, Set<String>> directModules = new IdentityHashMap<>();
		if (usage.startsAtLibrary()) {
			directModules.put(graph.getApplication(), new TreeSet<>(modules));
		}
		for (Library module : nodes(graph)) {
			if (isModule(module)) {
				for (Library dependency : graph.getDependencies(module)) {
					directModules.computeIfAbsent(dependency, key -> new TreeSet<>())
						.add(module.getComponent().getName());
				}
			}
		}

		Map<Library, Library> origins = new IdentityHashMap<>();
		origins.put(graph.getApplication(), null);
		Deque<Library> pending = new ArrayDeque<>(origins.keySet());
		while (!pending.isEmpty()) {
			Library library = pending.remove();
			if (!isModule(library) && (usage.area() == Area.PRODUCTION || isBuildLibrary(library))) {
				entries.computeIfAbsent(library.getCoordinates(), key -> createEntry(library, usage.area()))
					.addUsage(directModules.getOrDefault(library, Set.of()), modules, path(usage, origins, library));
			}
			for (Library dependency : graph.getDependencies(library)) {
				if (!origins.containsKey(dependency)) {
					origins.put(dependency, library);
					pending.add(dependency);
				}
			}
		}
	}

	private LibraryEntry createEntry(Library library, Area area) {
		Component component = library.getComponent();
		return new LibraryEntry(library, area, _kinds.getOrDefault(component, LibraryKind.MAVEN),
			_categories.getCategory(component));
	}

	private List<String> path(Usage usage, Map<Library, Library> origins, Library library) {
		LinkedList<String> result = new LinkedList<>();
		Library current = library;
		while (current != null && !isModule(current)) {
			Component component = current.getComponent();
			result.addFirst((LibraryEntry.getName(component) + " " + LibraryEntry.getVersion(component)).trim());
			current = origins.get(current);
		}
		Library module = current != null ? current : usage.modules().get(0);
		result.addFirst(module.getComponent().getName());
		return result;
	}

	/**
	 * The root of the project described.
	 */
	public Component getProject() {
		return _production.getApplication().getComponent();
	}

	/**
	 * The modules of the project.
	 */
	public List<ProjectModule> getModules() {
		return _modules;
	}

	/**
	 * The modules and libraries of the given area with their dependencies.
	 */
	public LibraryCollection getLibraries(Area area) {
		return area == Area.PRODUCTION ? _production : _build;
	}

	/**
	 * All libraries, ordered by area, name and version.
	 */
	public List<LibraryEntry> getEntries() {
		return _entries;
	}

	/**
	 * The libraries of the given area.
	 */
	public List<LibraryEntry> getEntries(Area area) {
		return _entries.stream().filter(entry -> entry.getArea() == area).toList();
	}

	/**
	 * The libraries of the production area that must be examined before they are delivered, the
	 * strictest license category first.
	 */
	public List<LibraryEntry> getCriticalEntries() {
		return getEntries(Area.PRODUCTION).stream()
			.filter(LibraryEntry::isCritical)
			.sorted(Comparator.comparing(LibraryEntry::getLicenseCategory).reversed())
			.toList();
	}

	/**
	 * The libraries present in several versions, by their name.
	 */
	public List<List<LibraryEntry>> getSeveralVersions() {
		Map<String, List<LibraryEntry>> result = new LinkedHashMap<>();
		_entries.stream()
			.sorted(Comparator.comparing(LibraryEntry::getName, String.CASE_INSENSITIVE_ORDER))
			.forEach(entry -> result.computeIfAbsent(entry.getKey(), key -> new ArrayList<>()).add(entry));
		return result.values().stream().filter(versions -> versions.size() > 1).toList();
	}

	/**
	 * The libraries of the given category by the text of their licenses.
	 */
	public Map<String, List<LibraryEntry>> getLicenses(LicenseCategory category) {
		return _entries.stream()
			.filter(entry -> entry.getLicenseCategory() == category)
			.collect(Collectors.groupingBy(LibraryEntry::getLicense, TreeMap::new, Collectors.toList()));
	}

	/**
	 * Adds something to {@link #getProblems()}.
	 */
	public void addProblem(Problem problem) {
		_problems.add(problem);
	}

	/**
	 * What makes this report incomplete.
	 */
	public List<Problem> getProblems() {
		return _problems;
	}

}
