/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.ScriptSyntaxException.Kind;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.persistency.attribute.tempate.XMLTemplateStorageMapping;
import com.top_logic.model.search.readonly.ReadOnlyScripts;
import com.top_logic.model.search.readonly.ReadOnlyScripts.InvalidScript;
import com.top_logic.model.search.readonly.ReadOnlyScripts.Problem;
import com.top_logic.util.Resources;

/**
 * Tests {@link ScriptParser}, and that everything in this module that reads a script reports its
 * errors with their place.
 */
@SuppressWarnings("javadoc")
public class TestScriptParser extends AbstractSearchExpressionTest {

	/** The message of an error with a hint in front, see {@link TestScriptSyntaxHints}. */
	private static final Object JOIN = com.top_logic.basic.I18NConstants.JOIN__A_B;

	private interface Reader {
		Object read(String source) throws ScriptSyntaxException;
	}

	public void testReadsTheWholeSource() throws ScriptSyntaxException {
		assertEquals("x -> $x.size()", ExprPrinter.toString(ScriptParser.parseExpression("x -> $x.size() ")));
		assertEquals("m -> {{{<b>{$m}</b>}}}",
			ExprPrinter.toString(ScriptParser.parseHtmlFunction("<b>{$m}</b>", "m")));
		assertNotNull(ScriptParser.parseTextFunction("Value: {$m}.", "m"));
	}

	/** The text of HTML is a script with the same meaning. */
	public void testHtmlText() throws ScriptSyntaxException {
		assertText("{{{}}}", "{{{}}}");
		assertText("{{{Text}}}", "{{{Text}}}");
		assertText("{{{<br/>}}}", "{{{<br/>}}}");
		assertText("{{{<p>A &amp; \\{b\\} \\< \\\\</p>}}}", "{{{<p>A &amp; \\{b\\} \\< \\\\</p>}}}");
		assertText("{{{<p class=\"a {$x}\" id=\"b\" title=\"{$y}\">{$x} {$y}</p>}}}",
			"{{{<p class=\"a {$x}\" id=\"b\" title=\"{$y}\">{$x} {$y}</p>}}}");
		assertText("{{{<p title=\"\\\"a\\\" \\{b\\} \\\\\"></p>}}}", "{{{<p title=\"\\\"a\\\" \\{b\\} \\\\\"></p>}}}");
		assertText("{{{<script type=\"text/javascript\">a \\< \\{\\}</script>}}}",
			"{{{<script type=\"text/javascript\">a \\< \\{\\}</script>}}}");
		assertText("{{{<b>{{{{<i>{$x}</i>}}}}</b>}}}", "{{{<b>{ {{{<i>{$x}</i>}}} }</b>}}}");
	}

	private static void assertText(String expected, String script) throws ScriptSyntaxException {
		String text = SearchBuilder.toSearchExpression(model(), ScriptParser.parseExpression(script)).toString();
		assertEquals(expected, text);
		assertEquals(expected, SearchBuilder.toSearchExpression(model(), ScriptParser.parseExpression(text)).toString());
	}

	public void testContentAfterTheEndIsAnError() {
		ScriptSyntaxException ex = error(ScriptParser::parseExpression, "x ->\n  $x.size())");
		assertError(ex, Kind.SYNTAX, 2, 12, JOIN);
		assertEquals(I18NConstants.ERROR_TAILING_GARBAGE, ex.getDetail().arguments()[1]);
		assertNull(ex.getCause());

		assertError(error(ScriptParser::parseExpression, "$x.size() 1"), Kind.SYNTAX, 1, 11,
			I18NConstants.ERROR_TAILING_GARBAGE);

		assertError(error(TestScriptParser::parseHtml, "<b>{$m}</b>}}}"), Kind.SYNTAX, 1, 12,
			JOIN);
	}

	public void testSyntaxError() {
		assertError(error(ScriptParser::parseExpression, "n -> foo.toLowerCase()"), Kind.SYNTAX, 1, 9,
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

	/** An unknown character at the very end is reported itself, not the end of the script after it. */
	public void testUnknownCharacterAtTheEnd() {
		ScriptSyntaxException ex = error(ScriptParser::parseExpression, "$x ~");
		assertError(ex, Kind.LEXICAL, 1, 4, I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertContains("line 1, column 4.  Encountered: '~' (126)", ex.getMessage());
		assertFalse(ex.getMessage(), ex.getMessage().contains("<EOF>"));

		assertContains("Encountered: '~' (126)", error(ScriptParser::parseExpression, "$x ~ 1").getMessage());
		assertError(error(ScriptParser::parseExpression, "1 +\n~"), Kind.LEXICAL, 2, 1,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
	}

	/** A token that is not complete at the end is still reported with the end of the script. */
	public void testUnclosedStringAtTheEnd() {
		ScriptSyntaxException ex = error(ScriptParser::parseExpression, "'abc");
		assertError(ex, Kind.LEXICAL, 1, 5, I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertContains("<EOF>, after prefix \"\\'abc\"", ex.getMessage());
	}

	/** A line comment needs no line break at the end of a script. */
	public void testLineCommentAtTheEnd() throws ScriptSyntaxException {
		for (String comment : new String[] { "//", "// a", "// a // b", "//\n", "// a\r\n", "// a\n// b" }) {
			assertEquals("1.0", ExprPrinter.toString(ScriptParser.parseExpression("1 " + comment)));
		}
		assertEquals("m -> {{{<b>{$m}</b>}}}",
			ExprPrinter.toString(ScriptParser.parseHtmlFunction("<b>{$m // a\n}</b>", "m")));
		assertError(error(ScriptParser::parseExpression, "// a"), Kind.SYNTAX, 1, 4,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertError(error(ScriptParser::parseExpression, "1 + // a"), Kind.SYNTAX, 1, 8,
			I18NConstants.ERROR_EXPRESSION_SYNTAX__DETAILS);
		assertError(error(ScriptParser::parseExpression, "1 // a\n2 // b"), Kind.SYNTAX, 2, 1,
			I18NConstants.ERROR_TAILING_GARBAGE);
	}

	/** Outside an embedded expression, two slashes are text. */
	public void testNoCommentInHtmlAndText() throws ScriptSyntaxException {
		assertEquals("m -> {{{<b>a // {$m}</b> // b}}}",
			ExprPrinter.toString(ScriptParser.parseHtmlFunction("<b>a // {$m}</b> // b", "m")));
		String text = ExprPrinter.toString(ScriptParser.parseTextFunction("http://{$m} // b", "m"));
		assertContains("http://", text);
		assertContains("// b", text);
	}

	public void testExponent() throws ScriptSyntaxException {
		assertEquals("list(1.0E-10, 1000.0, 1000.0, 2.5E-10, 1.0E-5)",
			ExprPrinter.toString(ScriptParser.parseExpression("[1e-10, 1E+3, 1e3, 2.5e-10, 1e-05]")));
		assertEquals("$e - 1.0", ExprPrinter.toString(ScriptParser.parseExpression("$e-1")));
		assertError(error(ScriptParser::parseExpression, "1e-"), Kind.SYNTAX, 1, 2,
			I18NConstants.ERROR_TAILING_GARBAGE);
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
			"In line 1 column 10: The closing bracket \")\" in line 1 column 10 has no opening bracket");
		assertInvalid("1 +\n ~2", Problem.LEXICAL, 2, 2, "In line 2 column 2: Syntax error: Lexical error");
		assertInvalid("n -> n.toLowerCase()", Problem.SYNTAX, 1, 7, "In line 1 column 7: \"n\" in line 1 column 6 is a variable: write it as $n. Syntax error: Encountered");
	}

	/**
	 * What a script names wrongly is told in English, too, and not in the language of the user. A
	 * user gets the same in the own language.
	 */
	public void testReadOnlyScriptsAnswerInEnglish() {
		ThreadContext context = ThreadContext.getThreadContext();
		Locale before = context.getCurrentLocale();
		context.setCurrentLocale(Locale.GERMAN);
		try {
			String unknownType = "all(`no.such.module:Type`)";
			assertEnglish(unknownType, () -> ReadOnlyScripts.parse(unknownType));
			assertEnglish(unknownType, () -> ReadOnlyScripts.expression(unknownType));
			assertEnglish("noSuchFunction(1)", () -> ReadOnlyScripts.parse("noSuchFunction(1)"));
			assertEnglish("1 +", () -> ReadOnlyScripts.compileReadOnly("1 +"));
		} finally {
			context.setCurrentLocale(before);
		}
	}

	private static void assertEnglish(String script, Runnable reader) {
		try {
			reader.run();
		} catch (IllegalArgumentException ex) {
			ResKey reason = ExceptionUtil.reasonKey(ex);
			String english = Resources.getInstance(Locale.ENGLISH).getString(reason);
			String german = Resources.getInstance(Locale.GERMAN).getString(reason);
			assertFalse("Not translated: " + english, english.equals(german));
			assertEquals(english, ex.getMessage());
			assertEquals(english, ReadOnlyScripts.messageOf(ex));
			assertEquals(german, ExceptionUtil.reason(ex));
			return;
		}
		fail("Must not be accepted: " + script);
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
