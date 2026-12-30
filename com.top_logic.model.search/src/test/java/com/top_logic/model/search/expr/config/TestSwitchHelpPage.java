/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

/**
 * Tests that the examples on the help page of <code>switch</code> run as they are shown, in every
 * language the page exists in.
 */
@SuppressWarnings("javadoc")
public class TestSwitchHelpPage extends AbstractSearchExpressionTest {

	private static final Path DOC = Path.of("src/main/webapp/doc");

	private static final String PAGE = "DeveloperGuide/TLScript/Conditions/switch/index.html";

	/** A code block naming its language for the highlighting, and the output that is stated below it. */
	private static final Pattern EXAMPLE = Pattern.compile(
		"<pre>\\s*<code class=\"language-tlscript\">(?<code>.*?)</code>\\s*</pre>"
			+ "(?:\\s*<p>(?:<[^>]*>)*(?:Output|Ausgabe):\\s*(?:</[^>]*>)*\\s*(?<output>[^<]*)</p>)?",
		Pattern.DOTALL);

	public void testEnglish() throws Exception {
		doTest("en");
	}

	public void testGerman() throws Exception {
		doTest("de");
	}

	private void doTest(String language) throws Exception {
		String page = Files.readString(DOC.resolve(language).resolve(PAGE), StandardCharsets.UTF_8);
		List<String> functions = new ArrayList<>();
		int outputs = 0;
		Matcher example = EXAMPLE.matcher(page);
		while (example.find()) {
			String code = example.group("code").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
			if (code.contains("...")) {
				// The scheme of the syntax.
				continue;
			}
			String output = example.group("output");
			if (output == null) {
				functions.add(code);
			} else {
				assertEquals(code, output.strip(), format(eval(code)));
				outputs++;
			}
		}

		assertEquals(3, outputs);
		assertEquals("The equivalent functions.", 2, functions.size());
		for (int n = 0; n < 5; n++) {
			assertEquals(eval("(" + functions.get(0) + ")(" + n + ")"), eval("(" + functions.get(1) + ")(" + n + ")"));
		}
	}

	private static String format(Object value) {
		return value instanceof Date date ? new SimpleDateFormat("dd.MM.yyyy").format(date) : String.valueOf(value);
	}

	public static Test suite() {
		return suite(TestSwitchHelpPage.class);
	}

}
