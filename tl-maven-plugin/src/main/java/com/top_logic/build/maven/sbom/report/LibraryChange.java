/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.cyclonedx.model.Component;

/**
 * Difference between the libraries of an area and an earlier bill of materials.
 *
 * @param area
 *        The area compared.
 * @param type
 *        What has changed.
 * @param name
 *        The name of the library.
 * @param oldValue
 *        The earlier versions or licenses, the empty string if there are none.
 * @param newValue
 *        The current versions or licenses, the empty string if there are none.
 * @param transitive
 *        Whether the library is only used through other libraries. Such a library that is
 *        {@link Type#ADDED} was not chosen by the project itself. Always <code>false</code> for a
 *        library that is {@link Type#REMOVED}.
 * @param path
 *        See {@link LibraryEntry#getPath()}, empty for a library that is {@link Type#REMOVED}.
 */
public record LibraryChange(Area area, Type type, String name, String oldValue, String newValue, boolean transitive,
		List<String> path) {

	/**
	 * Kind of a {@link LibraryChange}.
	 */
	public enum Type {
		/** The library was not used before. */
		ADDED("added"),

		/** The library is not used any more. */
		REMOVED("removed"),

		/** The library is used in other versions. */
		VERSION_CHANGED("version changed"),

		/** The licenses of the library differ. */
		LICENSE_CHANGED("license changed");

		private final String _label;

		private Type(String label) {
			_label = label;
		}

		/**
		 * The text displayed for this type.
		 */
		public String getLabel() {
			return _label;
		}
	}

	/** Text for a version or license that is not known. */
	private static final String NONE = "none";

	/**
	 * Compares the libraries of an area with an earlier bill of materials.
	 *
	 * <p>
	 * Modules of the project are no libraries, they are left out on both sides.
	 * </p>
	 *
	 * @param previous
	 *        The components of the earlier document.
	 * @return The changes ordered by type and name.
	 */
	public static List<LibraryChange> compare(DependencyReport report, Area area, List<Component> previous) {
		Set<String> modules = report.getModules().stream()
			.map(module -> LibraryEntry.getKey(module.library().getComponent()))
			.collect(Collectors.toSet());
		Map<String, List<Component>> before = new TreeMap<>();
		for (Component component : previous) {
			String key = LibraryEntry.getKey(component);
			if (!ProjectModule.isModule(component) && !modules.contains(key)) {
				before.computeIfAbsent(key, any -> new ArrayList<>()).add(component);
			}
		}
		Map<String, List<LibraryEntry>> after = report.getEntries(area).stream()
			.collect(Collectors.groupingBy(LibraryEntry::getKey, TreeMap::new, Collectors.toList()));

		List<LibraryChange> result = new ArrayList<>();
		Set<String> keys = new TreeSet<>(before.keySet());
		keys.addAll(after.keySet());
		for (Type type : Type.values()) {
			for (String key : keys) {
				LibraryChange change = compare(area, type, before.get(key), after.get(key));
				if (change != null) {
					result.add(change);
				}
			}
		}
		return result;
	}

	private static LibraryChange compare(Area area, Type type, List<Component> before, List<LibraryEntry> after) {
		if (after == null) {
			return type != Type.REMOVED ? null : new LibraryChange(area, type, LibraryEntry.getName(before.get(0)),
				versions(before), "", false, List.of());
		}
		List<Component> current = after.stream().map(LibraryEntry::getComponent).toList();
		String oldValue;
		String newValue;
		if (before == null) {
			if (type != Type.ADDED) {
				return null;
			}
			oldValue = "";
			newValue = versions(current);
		} else {
			switch (type) {
				case VERSION_CHANGED:
					oldValue = versions(before);
					newValue = versions(current);
					break;
				case LICENSE_CHANGED:
					oldValue = licenses(before);
					newValue = licenses(current);
					break;
				default:
					return null;
			}
			if (oldValue.equals(newValue)) {
				return null;
			}
		}
		return new LibraryChange(area, type, after.get(0).getName(), oldValue, newValue,
			after.stream().noneMatch(LibraryEntry::isDirect), after.get(0).getPath());
	}

	private static String versions(List<Component> components) {
		return text(components.stream().map(LibraryEntry::getVersion).collect(Collectors.toList()));
	}

	private static String licenses(List<Component> components) {
		return text(components.stream().map(LicenseCategories::getText).collect(Collectors.toList()));
	}

	private static String text(List<String> values) {
		return values.stream().map(value -> value.isEmpty() ? NONE : value).distinct().sorted()
			.collect(Collectors.joining(", "));
	}

}
