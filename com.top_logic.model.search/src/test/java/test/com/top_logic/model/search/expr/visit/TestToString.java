/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.visit;

import static com.top_logic.model.search.expr.SearchExpressions.*;

import junit.framework.TestCase;

import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * Test case for {@link ToString}.
 */
@SuppressWarnings("javadoc")
public class TestToString extends TestCase {

	/**
	 * An embedded expression in an HTML literal must be wrapped in "{...}", so that it is
	 * distinguishable from literal HTML content (Ticket #29367).
	 */
	public void testEmbeddedExpressionInHtml() {
		assertEquals("{{{{$description}}}}", html(var("description")).toString());
	}

	/**
	 * An embedded string literal must be wrapped in "{...}" as well.
	 */
	public void testEmbeddedLiteralInHtml() {
		assertEquals("{{{{\"txt\"}}}}", html(literal("txt")).toString());
	}

	/**
	 * A literal (start) tag is HTML-native and must not be wrapped, while an embedded
	 * expression must be.
	 */
	public void testTagAndEmbeddedExpression() {
		SearchExpression expr = html(
			tag("b", false),
			var("x"));
		assertEquals("{{{<b>{$x}}}}", expr.toString());
	}

	/**
	 * The attributes of a tag are separated by a single space.
	 */
	public void testTagWithAttributes() {
		assertEquals("<a class=\"{$css}\" href=\"{$target}\">",
			tag("a", false, attr("class", var("css")), attr("href", var("target"))).toString());
		assertEquals("<br class=\"{$css}\"/>", tag("br", true, attr("class", var("css"))).toString());
	}

	/**
	 * Literal text and end tags are printed as their source.
	 */
	public void testLiteralHtml() {
		assertEquals("{{{<p>A &amp; B</p>}}}", html(tag("p", false), text("A &amp; B"), endTag("p")).toString());
		assertEquals("{{{\\{a\\} \\< \\\\ \"b\"}}}", html(text("{a} < \\ \"b\"")).toString());
	}

	/**
	 * The literal parts of an attribute value are printed as their source, the other ones are
	 * embedded.
	 */
	public void testAttributeValue() {
		assertEquals("<p id=\"b\">", tag("p", false, attr("id", text("b"))).toString());
		assertEquals("<p class=\"a {$x} b\">",
			tag("p", false, attr("class", html(text("a "), var("x"), text(" b")))).toString());
		assertEquals("<p title=\"\\{a\\} < \\\\ \\\"b\\\"\">",
			tag("p", false, attr("title", text("{a} < \\ \"b\""))).toString());
		assertEquals("<p title=\"{\"a\"}\">", tag("p", false, attr("title", literal("a"))).toString());
	}

}
