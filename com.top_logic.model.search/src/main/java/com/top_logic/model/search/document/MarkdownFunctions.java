/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.layout.form.format.CommonMark;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions on Markdown text.
 */
@ScriptPrefix("markdown")
public class MarkdownFunctions extends TLScriptFunctions {

	/**
	 * Converts a Markdown text to HTML.
	 *
	 * <p>
	 * Example: <code>markdownToHtml("# Agenda\n\n- [ ] Rooms")</code> is
	 * <code>&lt;h1&gt;Agenda&lt;/h1&gt;</code> followed by a list with a check box.
	 * </p>
	 *
	 * <p>
	 * HTML written into the Markdown is escaped, so the result holds only the markup Markdown
	 * produces: headings, paragraphs, lists, task lists, tables, links, code.
	 * </p>
	 *
	 * @param markdown
	 *        The Markdown text.
	 * @return The HTML fragment, <code>null</code> without text.
	 */
	@Label("Markdown to HTML")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String toHtml(String markdown) {
		return markdown == null ? null : CommonMark.toHtml(markdown);
	}

}
