/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.form.format.CommonMark;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * Data conversion utilities for TL-Script.
 */
@ScriptPrefix("convert")
public class Converters extends TLScriptFunctions {

	/**
	 * Converts <i>Markdown</i> to HTML.
	 *
	 * @param markdown
	 *        Text in <i>Markdown</i> format.
	 * @return HTML fragment that can be rendered. Sanitized, see
	 *         {@link #markdownToHtmlString(String)}.
	 */
	@SideEffectFree
	public static HTMLFragment markdownToHtml(@Mandatory String markdown) {
		return Fragments.htmlSource(markdownToHtmlString(markdown));
	}

	/**
	 * Converts <i>Markdown</i> to an HTML string.
	 *
	 * <p>
	 * The Markdown is rendered by {@link CommonMark}, with every link opening in a new tab: the
	 * chat is a single-page application, so a link that navigated its window would discard the
	 * conversation.
	 * </p>
	 *
	 * <p>
	 * The result is safe to write into a page: {@link CommonMark} escapes raw HTML in the Markdown
	 * and drops link targets with a script scheme, and what it produces is then passed through
	 * {@link HtmlSanitizer}, which drops every element, attribute and URL scheme a Markdown answer
	 * does not need. The second layer guards model output against a gap in the first one.
	 * </p>
	 *
	 * @param markdown
	 *        Text in <i>Markdown</i> format.
	 * @return HTML string.
	 */
	@SideEffectFree
	public static String markdownToHtmlString(@Mandatory String markdown) {
		return HtmlSanitizer.sanitize(CommonMark.toHtml(markdown, true));
	}

	/**
	 * Converts HTML to <i>Markdown</i>.
	 *
	 * @param html
	 *        Text in HTML format.
	 * @return Markdown formatted text.
	 *
	 * @see HtmlToMarkdown
	 */
	@SideEffectFree
	public static String htmlToMarkdown(@Mandatory String html) {
		return HtmlToMarkdown.convert(html);
	}

}
