/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.List;

import junit.framework.Test;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Evaluates examples of the help of functions and compares their results with the described output.
 */
public class TestHelpExamples extends AbstractSearchExpressionTest {

	private static final String OUTPUT = "Output:";

	/** The examples of functions that compute with literal values only. */
	public void testExamples() throws Exception {
		assertExamples("min", 5);
	}

	/**
	 * Evaluates each example of the given function that is followed by its output.
	 */
	private void assertExamples(String function, int expectedCount) throws Exception {
		String help =
			SearchBuilder.getInstance().getDocumentation(DummyDisplayContext.newInstance(), function).get();
		List<Element> examples = Jsoup.parseBodyFragment(help).select("pre").stream()
			.filter(example -> example.nextElementSibling() != null
				&& example.nextElementSibling().text().startsWith(OUTPUT))
			.toList();
		assertEquals("Examples with output in the help of '" + function + "'.", expectedCount, examples.size());
		for (Element example : examples) {
			String output = example.nextElementSibling().text().substring(OUTPUT.length()).strip();
			String script = example.wholeText();
			assertEquals(script, output, eval("toString(" + script + ")"));
		}
	}

	public static Test suite() {
		return suite(TestHelpExamples.class);
	}

}
