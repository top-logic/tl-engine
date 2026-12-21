/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

/**
 * How a library gets into the project.
 */
public enum LibraryKind {

	/** Dependency on a Maven artifact. */
	MAVEN("Maven"),

	/** Package installed by npm. */
	NPM("NPM"),

	/** Third-party code in the sources of a module. */
	CHECKED_IN("checked-in"),

	/** Maven plugin or extension of the build. */
	PLUGIN("plugin"),

	/** Program the build installs, e.g. Node. */
	TOOL("tool");

	private final String _label;

	private LibraryKind(String label) {
		_label = label;
	}

	/**
	 * The text displayed for this kind.
	 */
	public String getLabel() {
		return _label;
	}

}
