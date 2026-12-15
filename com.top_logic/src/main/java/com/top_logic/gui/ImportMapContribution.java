/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.gui;

import java.util.Map;

/**
 * Contributes entries to the import map of a classic page, see
 * {@link JSFileCompiler.Config#getImportMapContributions()}.
 *
 * <p>
 * A page has exactly one import map, and it must precede every module script of the page: Firefox
 * (and every browser following the original HTML specification) ignores an import map that is added
 * to a page that already has one, or after a module script has been loaded. A module that loads
 * ES modules into a classic page later, e.g. by script, therefore cannot install its own import map
 * then. It contributes its specifiers here instead, so that they are part of the page's import map
 * from the start.
 * </p>
 */
public interface ImportMapContribution {

	/**
	 * Adds the entries of this contribution to the import map of a page.
	 *
	 * @param imports
	 *        The import map being built: module specifier to the URL of the module. Entries already
	 *        present (from {@link JSFileCompiler.Config#getAdditionalFiles()} or an earlier
	 *        contribution) must be kept.
	 * @param contextPath
	 *        The context path of the application, prefixed to a context-relative URL.
	 */
	void addImports(Map<String, String> imports, String contextPath);

}
