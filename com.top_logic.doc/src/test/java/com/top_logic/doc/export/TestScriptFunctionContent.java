/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc.export;

import java.util.Locale;
import java.util.Optional;

import junit.framework.Test;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

/**
 * Test for {@link ScriptFunctionContent}.
 */
@SuppressWarnings("javadoc")
public class TestScriptFunctionContent extends AbstractSearchExpressionTest {

	/** The content is the help of the function in the language of the page, without its title. */
	public void testContent() {
		Element english = content(Locale.ENGLISH, "filter");
		assertEquals("Syntax", english.selectFirst("h2").text());
		assertEquals("Return value", english.select("h2").last().text());
		assertEquals("set", english.select("table td").first().text());

		Element german = content(Locale.GERMAN, "filter");
		assertEquals("Syntax", german.selectFirst("h2").text());
		assertEquals("Rückgabewert", german.select("h2").last().text());
	}

	/** The lines of an example are kept. */
	public void testExample() {
		assertTrue(content(Locale.ENGLISH, "filter").select("pre").stream()
			.anyMatch(example -> example.wholeText().contains("\n")));
	}

	/** A link to another function is an object link to the page of that function. */
	public void testLink() {
		for (Locale locale : new Locale[] { Locale.ENGLISH, Locale.GERMAN }) {
			Element link = content(locale, "gunzip").selectFirst("a");
			assertEquals("?page=gzip", link.attr("href"));
			assertTrue(link.hasClass("tlObject"));
		}
	}

	/** Only pages with the name of a function get a content. */
	public void testNoFunction() {
		assertEquals(Optional.empty(), ScriptFunctionContent.getContent(Locale.ENGLISH, "Comparisons"));
		assertEquals(Optional.empty(), ScriptFunctionContent.getContent(Locale.ENGLISH, "switch"));
	}

	private static Element content(Locale locale, String name) {
		return Jsoup.parseBodyFragment(ScriptFunctionContent.getContent(locale, name).get()).body();
	}

	public static Test suite() {
		return suite(TestScriptFunctionContent.class);
	}

}
