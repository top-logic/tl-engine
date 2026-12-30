/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.docs;

import com.top_logic.basic.docs.DocNode;
import com.top_logic.layout.view.channel.InputValues;

/**
 * The function of the page <code>dev-docs.view.xml</code>, the window of the developer
 * documentation: where the displayed file comes from.
 *
 * <p>
 * The content of the documentation is read by the {@link DocsFunctions}.
 * </p>
 *
 * @implNote The page references the public method (<code>class#method</code>). It does not check
 *           the rights of the current user: the documentation belongs to the application and is
 *           the same for everybody.
 */
public class DevDocsPage {

	/** Name of the input holding the displayed chapter or article. */
	public static final String PAGE = "page";

	/**
	 * Where the file of the displayed chapter or article comes from, to find it in the sources.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #PAGE} is read.
	 * @return The module and the path of the file on the class path, e.g.
	 *         <code>tl-layout-view: META-INF/tl-docs/view-layer/tables.md</code>;
	 *         <code>null</code> for a chapter without introduction and for no entry.
	 *
	 * @see DocNode#getSource()
	 */
	public static String source(InputValues inputs) {
		DocNode page = DocsFunctions.current(inputs.get(PAGE));
		return page == null ? null : page.getSource();
	}

}
