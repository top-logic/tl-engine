/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.persistency.attribute.macro;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.html.SafeHTML;
import com.top_logic.model.TLModule;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.persistency.attribute.tempate.TemplateStorageMapping;

/**
 * Test case for {@link MacroEvaluation}.
 */
@SuppressWarnings("javadoc")
public class TestMacroEvaluation extends AbstractSearchExpressionTest {

	/**
	 * A macro, a function of the object writing HTML, produces the HTML of the object it is
	 * evaluated for.
	 */
	public void testMacroPerObject() throws ParseException {
		SearchExpression macro = search("m -> {{{<b>name: {$m.get(`tl.model:TLModule#name`)}</b>}}}");

		List<TLModule> modules = twoModules();
		String first = MacroEvaluation.toHtml(modules.get(0), macro);
		String second = MacroEvaluation.toHtml(modules.get(1), macro);

		assertEquals("<b>name: " + modules.get(0).getName() + "</b>", first);
		assertEquals("<b>name: " + modules.get(1).getName() + "</b>", second);
		assertFalse(first.equals(second));
	}

	/**
	 * A report, a template text compiled to a function of the object, produces the HTML of the
	 * object it is evaluated for. Applied as a function, it returns a fragment instead of writing,
	 * whose HTML is the result.
	 */
	public void testReportPerObject() {
		SearchExpression report =
			TemplateStorageMapping.INSTANCE.getBusinessObject("<i>{$model.get(`tl.model:TLModule#name`)}</i>");

		List<TLModule> modules = twoModules();
		String first = MacroEvaluation.toHtml(modules.get(0), report);
		String second = MacroEvaluation.toHtml(modules.get(1), report);

		assertEquals("<i>" + modules.get(0).getName() + "</i>", first);
		assertEquals("<i>" + modules.get(1).getName() + "</i>", second);
	}

	/**
	 * A function returning an HTML fragment instead of writing it produces the HTML of the
	 * fragment.
	 */
	public void testReturnedFragment() throws ParseException {
		SearchExpression fun = search("m -> { html = {{{<p>{$m}</p>}}}; $html }");

		assertEquals("<p>x</p>", MacroEvaluation.toHtml("x", fun));
	}

	/**
	 * Without a function, and for a function writing nothing, the HTML is empty.
	 */
	public void testEmpty() throws ParseException {
		assertEquals("", MacroEvaluation.toHtml("x", null));
		assertEquals("", MacroEvaluation.toHtml("x", search("m -> null")));
	}

	private static List<TLModule> twoModules() {
		List<TLModule> result = new ArrayList<>(model().getModules());
		assertTrue(result.size() >= 2);
		return result.subList(0, 2);
	}

	public static Test suite() {
		return suite(TestMacroEvaluation.class, SafeHTML.Module.INSTANCE);
	}

}
