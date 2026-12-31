/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc.export;

import java.util.Locale;
import java.util.Optional;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.doc.model.Page;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.documentation.DocumentationConstants;

/**
 * Content of the pages of the documentation that describe TL-Script functions.
 *
 * <p>
 * The {@link Page} describing a function has the name of the function. It is delivered as a folder with a
 * {@link TLDocExportImportConstants#PROPERTIES_FILE_NAME} only, which defines the place of the page in the
 * documentation. Its content is the documentation the script editors display for the function.
 * </p>
 */
public class ScriptFunctionContent {

	/**
	 * The HTML content of the page describing the given function.
	 *
	 * @param locale
	 *        The language of the page.
	 * @param pageName
	 *        The name of a page.
	 * @return The content without the title of the page, {@link Optional#empty()} if the application has
	 *         no function with the name of the page.
	 */
	public static Optional<String> getContent(Locale locale, String pageName) {
		if (!SearchBuilder.Module.INSTANCE.isActive() || SearchBuilder.getInstance().getFunction(pageName) == null) {
			return Optional.empty();
		}
		return ThreadContextManager.getSubSession()
			.withLocale(locale,
				() -> SearchBuilder.getInstance().getDocumentation(DummyDisplayContext.newInstance(), pageName))
			.map(ScriptFunctionContent::withoutTitle);
	}

	private static String withoutTitle(String documentation) {
		Document document = Jsoup.parseBodyFragment(documentation);
		document.outputSettings().prettyPrint(false);
		Element content = document.body().selectFirst("." + DocumentationConstants.DOCUMENTATION_CSS_CLASS);
		if (content == null) {
			return document.body().html();
		}
		Element title = content.firstElementChild();
		if (title != null && title.nameIs(HTMLConstants.H2)) {
			title.remove();
		}
		return content.html();
	}

}
