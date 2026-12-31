/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc.app.importDoc;

import junit.framework.TestCase;

import org.jsoup.Jsoup;

/**
 * Test case for {@link TracWikiImporter}.
 */
public class TestTracWikiImporter extends TestCase {

	/**
	 * Code within a line stays code, whichever element Trac marks it with, and loses an event
	 * handler.
	 */
	public void testInlineCode() {
		for (String tag : new String[] { "code", "kbd", "samp", "tt" }) {
			assertEquals("<p>Call <code class=\"hljs inlineCode\">getValue()</code>.</p>",
				format("<p>Call <" + tag + " onclick=\"alert(1)\">getValue()</" + tag + ">.</p>"));
		}
	}

	/** A code block is one block of code, also with markup in it. */
	public void testCodeBlock() {
		assertEquals("<pre><code>int x;</code></pre>", format("<pre>int <tt>x</tt>;</pre>"));
	}

	private static String format(String html) {
		return new TracWikiImporter().formatTracWiki("page", Jsoup.parse(html));
	}

}
