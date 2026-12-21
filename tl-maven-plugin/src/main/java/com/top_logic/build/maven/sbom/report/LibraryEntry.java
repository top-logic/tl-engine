/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.OrganizationalEntity;

import com.github.packageurl.PackageURL;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.PackageUrls;

/**
 * A library in a certain version with its usages in the project.
 *
 * <p>
 * The artifacts of a Maven module that differ in their classifiers are a single library.
 * </p>
 */
public class LibraryEntry {

	private final Library _library;

	private final Area _area;

	private final LibraryKind _kind;

	private final LicenseCategory _licenseCategory;

	private final Set<String> _directModules = new TreeSet<>();

	private final Set<String> _modules = new TreeSet<>();

	private List<String> _path;

	/**
	 * Creates a {@link LibraryEntry} without usages.
	 */
	LibraryEntry(Library library, Area area, LibraryKind kind, LicenseCategory licenseCategory) {
		_library = library;
		_area = area;
		_kind = kind;
		_licenseCategory = licenseCategory;
	}

	/**
	 * The text identifying a library independent of its version.
	 */
	static String getKey(Component component) {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		if (purl == null) {
			return Library.getFullName(component);
		}
		return purl.getType() + "/" + (purl.getNamespace() == null ? "" : purl.getNamespace() + "/") + purl.getName()
			+ (Library.isBlank(purl.getSubpath()) ? "" : "#" + purl.getSubpath());
	}

	/**
	 * The name of a library, <code>groupId:artifactId</code> for a Maven artifact.
	 */
	static String getName(Component component) {
		PackageURL purl = PackageUrls.parse(component.getPurl());
		if (purl != null && PackageURL.StandardTypes.MAVEN.equals(purl.getType())
			&& Library.isBlank(purl.getSubpath())) {
			return purl.getNamespace() + ":" + purl.getName();
		}
		return Library.getFullName(component);
	}

	/**
	 * The version of a library, the empty string if it is not known.
	 */
	static String getVersion(Component component) {
		return component.getVersion() == null ? "" : component.getVersion();
	}

	/**
	 * Notes a usage of the library.
	 *
	 * @param path
	 *        The dependencies from a module to the library. The shortest one is kept.
	 */
	void addUsage(Set<String> directModules, List<String> modules, List<String> path) {
		_directModules.addAll(directModules);
		_modules.addAll(modules);
		if (_path == null || path.size() < _path.size()) {
			_path = path;
		}
	}

	/** The component describing the library. */
	public Component getComponent() {
		return _library.getComponent();
	}

	/** The text identifying the library independent of its version. */
	public String getKey() {
		return getKey(getComponent());
	}

	/** The name of the library, <code>groupId:artifactId</code> for a Maven artifact. */
	public String getName() {
		return getName(getComponent());
	}

	/** The version of the library, the empty string if it is not known. */
	public String getVersion() {
		return getVersion(getComponent());
	}

	/** What the library is used for. */
	public Area getArea() {
		return _area;
	}

	/** How the library gets into the project. */
	public LibraryKind getKind() {
		return _kind;
	}

	/** Whether a module of the project uses the library itself. */
	public boolean isDirect() {
		return !_directModules.isEmpty();
	}

	/** Names of the modules using the library themselves. */
	public Set<String> getDirectModules() {
		return _directModules;
	}

	/** Names of all modules using the library, themselves or through another library or module. */
	public Set<String> getModules() {
		return _modules;
	}

	/**
	 * The shortest chain of dependencies leading to the library. It starts with the name of a module
	 * and ends with the library.
	 */
	public List<String> getPath() {
		return _path;
	}

	/** The licenses as a single text, the empty string if there is none. */
	public String getLicense() {
		return LicenseCategories.getText(getComponent());
	}

	/** The category of the licenses. */
	public LicenseCategory getLicenseCategory() {
		return _licenseCategory;
	}

	/** What could not be determined about the library, the empty string if nothing is noted. */
	public String getUndetermined() {
		String result = Library.getUndetermined(getComponent());
		return result == null ? "" : result;
	}

	/** Whether the library must be examined before it is delivered. */
	public boolean isCritical() {
		return _licenseCategory.isCritical() || !getUndetermined().isEmpty();
	}

	/** Name of the manufacturer, the empty string if it is not known. */
	public String getManufacturer() {
		OrganizationalEntity result = Library.getManufacturer(getComponent());
		return result == null ? "" : result.getName();
	}

	/** Address of the website or source code, the empty string if it is not known. */
	public String getWebsite() {
		String result = Library.getWebsite(getComponent());
		return result == null ? "" : result;
	}

	/** The package URL without qualifiers, the empty string if there is none. */
	public String getPackageUrl() {
		return Library.isBlank(getComponent().getPurl()) ? "" : _library.getCoordinates();
	}

	@Override
	public String toString() {
		return _library.toString();
	}

}
