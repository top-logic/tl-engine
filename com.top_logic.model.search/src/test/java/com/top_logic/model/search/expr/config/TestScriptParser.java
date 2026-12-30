/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.model.search.expr.config.ScriptSyntaxException.Kind;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.persistency.attribute.tempate.XMLTemplateStorageMapping;
import com.top_logic.model.search.readonly.ReadOnlyScripts;
import com.top_logic.model.search.readonly.ReadOnlyScripts.InvalidScript;
import com.top_logic.model.search.readonly.ReadOnlyScripts.Problem;

/**
 * Tests {@link ScriptParser}, and that everything in this module that reads a script reports its
 * errors with their place.
 */
@SuppressWarnings("javadoc")
public class TestScriptParser extends AbstractSearchExpressionTest {

	private interface Reader {
		Object read(String source) throws ScriptSyntaxException;
	}

	public void testReadsTheWholeSource() throws ScriptSyntaxException {
		assertEquals("x -> $x.size()", ExprPrinter.toString(ScriptParser.parseExpression("x -> $x.size() ")));
		assertEquals("m -> {{{<b>{$m}</b>}}}",
			ExprPrinter.toString(ScriptParser.parseHtmlFunction("<b>{$m}</b>", "m")));
		assertNotNull(ScriptParser.parseTextFunction("Value: {$m}.", "m"));
	}

	public void testContentAfterTheEndIsAnError() {
		ScriptSyntaxException ex = error(ScriptParser::parseExpression, "x ->\n  $x.size())");
		assertError(ex, Kind.SYNTAX, 2, 12, I18NConstants.ERROR_TAILING_GARBAGE);
		assertNull(ex.getCause());

		assertError(error(TestScriptParser::parseHtml, "<b>{$m}</b>}}}"), Kind.SYNTAX, 1, 12,
			I18NConstants.ERROR_TAILING_GARBAGE);
	}

	public void testSyntaxError() {
		assertError(error(ScriptParser::parseExpression, "n -> n.toLowerCase()"), Kind.SYNTAX, 1, 7,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertError(error(TestScriptParser::parseHtml, "<b>\n{$m +}</b>"), Kind.SYNTAX, 2, 6,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertError(error(TestScriptParser::parseText, "Value:\n {$m +}."), Kind.SYNTAX, 2, 7,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
	}

	public void testUnknownCharacter() {
		assertError(error(ScriptParser::parseExpression, "1 +\n  ~2"), Kind.LEXICAL, 2, 3,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertError(error(ScriptParser::parseExpression, "$x ~ 1"), Kind.LEXICAL, 1, 4,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
	}

	public void testMalformedHtml() {
		assertError(error(ScriptParser::parseExpression, "x -> {{{<b>x</i>}}}"), Kind.SYNTAX, 1, 13,
			com.top_logic.model.search.expr.config.dom.I18NConstants.ERROR_MISMATCHED_TAGS__EXPECTED_ACTUAL);
	}

	/** The configuration formats and the stored templates report the error with its place. */
	public void testConfigurationErrorsNameThePlace() {
		assertConfigurationError(ExprFormat.INSTANCE, "$x.size())", "In line 1 column 10: ");
		assertConfigurationError(ExprFormat.INSTANCE, "$x ~ 1", "In line 1 column 4: ");
		assertConfigurationError(ExprFormat.INSTANCE, "{{{<b>x</i>}}}", "In line 1 column 8: ");
		assertConfigurationError(MacroFormat.INSTANCE, "<b>{$model +}</b>", "In line 1 column 13: ");
		assertConfigurationError(TextWithEmbeddedExpressionsFormat.INSTANCE, "a {$model +}", "In line 1 column 12: ");

		try {
			XMLTemplateStorageMapping.INSTANCE.getBusinessObject("<b>{$model +}</b>");
			fail("Must not be accepted.");
		} catch (RuntimeException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("line 1 column 13"));
		}
	}

	/** The message of a script an agent writes names the place, since many callers use nothing else. */
	public void testReadOnlyScriptsNameThePlaceInTheMessage() {
		assertInvalid("$x.size())", Problem.SYNTAX, 1, 10,
			"In line 1 column 10: Unexpected content after the end of the script.");
		assertInvalid("1 +\n ~2", Problem.LEXICAL, 2, 2, "In line 2 column 2: Syntax error: Lexical error");
		assertInvalid("n -> n.toLowerCase()", Problem.SYNTAX, 1, 7, "In line 1 column 7: Syntax error: Encountered");
	}

	private static Expr parseHtml(String source) throws ScriptSyntaxException {
		return ScriptParser.parseHtmlFunction(source, "m");
	}

	private static Expr parseText(String source) throws ScriptSyntaxException {
		return ScriptParser.parseTextFunction(source, "m");
	}

	private static ScriptSyntaxException error(Reader reader, String source) {
		try {
			reader.read(source);
		} catch (ScriptSyntaxException ex) {
			return ex;
		}
		fail("Must not be accepted: " + source);
		return null;
	}

	private static void assertError(ScriptSyntaxException ex, Kind kind, int line, int column, Object detail) {
		assertEquals(kind, ex.getKind());
		assertEquals(line + ":" + column, ex.getLine() + ":" + ex.getColumn());
		assertEquals(detail, ex.getDetail().plain());
		String place = "In line " + line + " column " + column + ": ";
		assertTrue(ex.getMessage(), ex.getMessage().startsWith(place));
	}

	private static void assertConfigurationError(AbstractConfigurationValueProvider<Expr> format, String source,
			String place) {
		try {
			format.getValue("script", source);
		} catch (ConfigurationException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(place));
			return;
		}
		fail("Must not be accepted: " + source);
	}

	private static void assertInvalid(String source, Problem problem, int line, int column, String message) {
		try {
			ReadOnlyScripts.parse(source);
		} catch (InvalidScript ex) {
			assertEquals(problem, ex.getProblem());
			assertEquals(line + ":" + column, ex.getLine() + ":" + ex.getColumn());
			assertTrue(ex.getMessage(), ex.getMessage().startsWith(message));
			return;
		}
		fail("Must not be accepted: " + source);
	}

	public static Test suite() {
		return suite(TestScriptParser.class, SafeHTML.Module.INSTANCE);
	}

}
