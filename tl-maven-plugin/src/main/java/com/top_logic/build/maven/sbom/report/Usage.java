/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.util.List;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;

/**
 * Libraries that modules use for the same purpose.
 *
 * @param area
 *        What the libraries are used for. A library with usages in both areas belongs to
 *        {@link Area#PRODUCTION}.
 * @param graph
 *        The libraries with their dependencies. The graph starts either at the only module using the
 *        libraries, or at a library all {@link #modules()} use directly, e.g. a Maven plugin. It may
 *        contain other modules of the project with their libraries.
 * @param modules
 *        The modules using the libraries.
 */
public record Usage(Area area, LibraryCollection graph, List<Library> modules) {

	/**
	 * Whether the graph starts at a library and not at a module.
	 */
	boolean startsAtLibrary() {
		return !modules.contains(graph.getApplication());
	}

}
