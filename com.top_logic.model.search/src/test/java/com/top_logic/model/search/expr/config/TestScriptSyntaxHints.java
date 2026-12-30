/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

/**
 * Tests the hints a syntax error starts with, see {@link ScriptSyntaxHints}.
 */
@SuppressWarnings("javadoc")
public class TestScriptSyntaxHints extends AbstractSearchExpressionTest {

	private interface Reader {
		Object read(String source) throws ScriptSyntaxException;
	}

	public void testVariableWithoutDollar() {
		assertVariable("{ f = n -> n.toLowerCase(); $f(\"A\") }", "n", 1, 12);
		assertVariable("{ a = \"x\"; a.stringContains(\"x\") }", "a", 1, 12);
		assertVariable("{ a = \"x\"; stringContains(a, \"x\") }", "a", 1, 27);
		assertVariable("x -> $x.map(y -> toString(y))", "y", 1, 27);
		assertVariable("x -> x.size()", "x", 1, 6);
		assertVariable("x -> x", "x", 1, 6);
		assertVariable("x ->\r\n  $x > 1\n    ? x\n    : 2", "x", 3, 7);
		assertVariable("{ a = 1; a == 1 ? 2 : 3 }", "a", 1, 10);
		assertVariable("{ a = 1; $b ? a : 3 }", "a", 1, 15);
		assertVariable("x -> switch { $x == 1: x.size(); }", "x", 1, 24);
	}

	/** The variable is defined around the function or block it is used in. */
	public void testVariableOfAnOuterScope() {
		assertVariable("x -> $x.map(y -> { z = 1; f(x) })", "x", 1, 29);
		assertVariable("x -> y -> z -> $y ? x : 1", "x", 1, 21);
	}

	/** The name is defined, but not where it is used. */
	public void testNoVariableOutsideOfItsScope() {
		assertNoHint("{ f = n -> $n; n.foo() }");
		assertNoHint("f(n -> $n, n.foo())");
		assertNoHint("{ { a = 1; $a }; a.foo() }");
		assertNoHint("{ a.foo(); a = 1 }");
		assertNoHint("{ a = a.foo(); $a }");
		assertNoHint("switch { true: n -> $n ? 1 : 2; default: n.foo(); }");
		assertNoHint("{ n -> $n : n.foo() }");
	}

	/** An inner definition of the same name ends, but the outer one is still visible. */
	public void testShadowedVariable() {
		assertVariable("x -> { f = x -> $x; x.foo() }", "x", 1, 21);
		assertVariable("x -> $x.map(x -> x.foo())", "x", 1, 18);
	}

	public void testNoVariable() {
		assertNoHint("foo.bar()");
		assertNoHint("x -> foo.bar()");
		assertNoHint("x -> foo");
	}

	/** A function, an argument, a method or a key with the name of a variable is no variable. */
	public void testOtherUseOfTheNameOfAVariable() {
		assertCorrect("{ size = 1; size([1]) + $size }");
		assertCorrect("{ size = 1; [1].size() }");
		assertCorrect("{ name = 1; f(name: $name) }");
		assertNoHint("{ size = 1; size(1) 2 }");
		assertNoHint("{ size = 1; $size.size }");
		assertNoHint("{ size = 1; $x..size + 1 }");
		assertNoHint("{ name = 1; {name: $name} }");
		assertNoHint("{ name = 1; {\"a\": 1, name: $name} }");
		assertNoHint("{ name = 1; f(name = 2) }");
		assertNoHint("{ i = 0; i += 1 }");
		assertNoHint("{ i = 0; i++ }");
		assertNoHint("{ en = 1; #(en 'x') }");
	}

	public void testNameInTextIsNoVariable() {
		assertNoHint("n -> 'n' 'n.foo'");
		assertNoHint("n -> $n /* n */ $n");
		assertNoHint("n -> {{{ n {$n +} n }}}");
		assertNoHint("n -> {{{<b n=\"n {$n +}\">n</b>}}}");
		assertNoHint(TestScriptSyntaxHints::parseText, "m {$m +} m");
	}

	public void testUnclosedBracket() {
		assertHint("The bracket \"(\" opened in line 1 column 14 is not closed before this \"}\".",
			"x -> { ifElse($x, ifElse($x, 1, 2) }");
		assertHint("The bracket \"(\" opened in line 1 column 12 is not closed.",
			"x -> ifElse($x, ifElse($x, 1, 2)");
		assertHint("The bracket \"(\" opened in line 1 column 14 is not closed before this \"}\".",
			"x -> { $x.set($a, f($b) }");
		assertHint("2 brackets are not closed, the innermost is \"(\" opened in line 2 column 2.", "f(\ng($x");
		assertHint("2 brackets are not closed before this \"}\", the innermost is \"[\" opened in line 1 column 5.",
			"{ f([1, 2 }");
		assertHint("The bracket \"[\" opened in line 1 column 3 is not closed before this \")\".", "f([1, 2)");
		assertHint("The bracket \"{\" opened in line 1 column 6 is not closed.", "x -> { $x.size();");
		assertHint("The bracket \"#(\" opened in line 1 column 1 is not closed.", "#('a'@en, 'b'@de");
		assertHint("The bracket \"{{{\" opened in line 1 column 1 is not closed.", "{{{<b>x</b>");
	}

	/** A semicolon separates statements and cannot stand in an argument list. */
	public void testUnclosedBracketBeforeTheNextStatement() {
		assertHint("The bracket \"(\" opened in line 2 column 9 is not closed before this \";\".",
			"x -> {\n  $x.set($a, f($b);\n  $x\n}");
		// Meant as separator of the arguments.
		assertNoHint("x -> { f($x; 1); $x }");
	}

	public void testUnopenedBracket() {
		assertUnopened("x -> ifElse($x, 1, 2))", ")", 1, 22);
		assertUnopened("x -> { $x.size()) }", ")", 1, 17);
		assertUnopened("x -> $x }", "}", 1, 9);
		assertUnopened("[1, 2)]", ")", 1, 6);
		assertUnopened("x ->\n $x.size)", ")", 2, 9);
		// The bracket closes the wrong one, and the script is correct without it.
		assertUnopened("{ f($a }); g() }", "}", 1, 8);
	}

	/** The brackets match, the mistake is another one. */
	public void testNoHintForMatchingBrackets() {
		assertNoHint("f(1, 2, + )");
		assertNoHint("{ a = }");
		assertNoHint("{ f(1) g(2) }");
	}

	public void testBracketsInTextAreNoBrackets() {
		assertUnopened("concat('(', \"((\", \"\"\"(\"\"\"))", ")", 1, 27);
		assertUnopened("1 /* ( */ + 2)", ")", 1, 14);
		assertUnopened("1 // (\n + 2)", ")", 2, 5);
		assertUnopened("1 + 2) // (", ")", 1, 6);
		assertHint("The bracket \"(\" opened in line 1 column 2 is not closed.", "f(1 // )");
		assertVariable("x -> x.foo() // x", "x", 1, 6);
		assertNoHint("f('(' 1)");
		assertHint("The bracket \"(\" opened in line 1 column 2 is not closed.", "f(')', 1");
	}

	public void testUnclosedComment() {
		assertUnclosedComment("1 /* foo", 1, 3);
		assertUnclosedComment("/* foo\n1", 1, 1);
		assertUnclosedComment("/* a */ 1 /** b *", 1, 11);
		assertUnclosedComment("x -> {\n  $x; /* (", 2, 7);
		assertUnclosedComment("x -> $x + /*/ 1", 1, 11);
		assertUnclosedComment("f(1, 2 /* ) ", 1, 8);
		// The comment hides everything after it.
		assertUnclosedComment("x -> x /* foo", 1, 8);
		assertUnclosedComment("{{{<b>{1 /* }</b>}}}", 1, 10);
	}

	public void testNoUnclosedComment() {
		assertCorrect("'/*'");
		assertCorrect("1 // /*");
		assertNoHint("1 / * 2");
		assertNoHint("1 * / 2");
		assertNoHint("1 /**/ * / 2");
	}

	public void testEmbeddedScript() {
		assertHint("The bracket \"(\" opened in line 2 column 6 is not closed before this \"}\".",
			"x -> {{{<b>(((</b>\n <i>{f($x}</i> )]}}}".replace("<i>{f(", "  {f(").replace("</i>", ""));
		assertUnopened("x -> {{{<b title=\"( {$x)} (\">( [</b>}}}", ")", 1, 24);
		assertVariable("x -> {{{<b>( x</b>\n{x.size()}}}}", "x", 2, 2);
		assertHint("The bracket \"(\" opened in line 1 column 38 is not closed before this \"</script>\".",
			"{{{<script type=\"text/tlscript\">1 + f(2</script>}}}");
	}

	/** The place is counted in the whole text, and its brackets are not counted. */
	public void testTextWithEmbeddedScript() {
		assertHint(TestScriptSyntaxHints::parseText,
			"The bracket \"(\" opened in line 2 column 5 is not closed before this \"}\".", "((( [\n){ f($m }");
		assertHint(TestScriptSyntaxHints::parseText,
			"The closing bracket \")\" in line 2 column 6 has no opening bracket", "(((\n [{$m)}");
		assertHint(TestScriptSyntaxHints::parseText,
			"\"m\" in line 1 column 7 is a variable: write it as $m.", "m (: {m.foo()}");
		assertHint(TestScriptSyntaxHints::parseHtml,
			"\"m\" in line 1 column 5 is a variable: write it as $m.", "<b>{m.foo()}</b>");
		assertHint(TestScriptSyntaxHints::parseHtml,
			"The bracket \"(\" opened in line 1 column 6 is not closed before this \"}\".", "<b>{f($m}</b>");
	}

	/** The hint names the first mistake. */
	public void testTwoErrors() {
		assertVariable("x -> f(x))", "x", 1, 8);
		assertVariable("x -> { x.foo(); f($x }", "x", 1, 8);
		assertHint("The bracket \"(\" opened in line 1 column 9 is not closed before this \"}\".", "x -> { f(x }");
		assertHint("The bracket \"(\" opened in line 1 column 9 is not closed before this \"}\".",
			"x -> { f($x }; x.foo()");
		assertNoHint("x -> { $x + ; x.foo() }");
		// Whether the bracket is missing here or the semicolon is wrong is not certain.
		assertNoHint("x -> { f($x; g($x; }");
	}

	/** An argument in a syntax that only the called function could define. */
	public void testUnknownFunctionWithOptionalParameter() {
		assertHint("The function \"tuple\" in line 1 column 1 does not exist.", "tuple(a -> [1], b? -> [2])");
		assertHint("The function \"tuple\" in line 2 column 3 does not exist.", "x ->\n  tuple(a ? -> [1])");
		assertEquals("Die Funktion \"tuple\" in Zeile 1 Spalte 1 gibt es nicht.", german("tuple(a? -> [1])"));
		// The function exists.
		assertNoHint("list(a? -> [1])");
		// Not the argument of a function.
		assertNoHint("[a? -> [1]]");
		assertNoHint("a? -> [1]");
		// The mistake has nothing to do with the function.
		assertNoHint("tuple(a? 1 : 2)");
		assertNoHint("tuple(1 2)");
	}

	public void testPlaceInALongScript() {
		assertVariable("\n".repeat(1233) + "x -> x.size()", "x", 1234, 6);
	}

	public void testGerman() {
		assertEquals("\"x\" in Zeile 1 Spalte 6 ist eine Variable: Schreiben Sie $x.",
			german("x -> x.size()"));
		assertEquals("Die Klammer \"(\" in Zeile 1 Spalte 7 ist nicht geschlossen.", german("x -> f($x"));
		assertEquals("Die Klammer \"(\" in Zeile 1 Spalte 9 ist vor diesem \"}\" nicht geschlossen.",
			german("x -> { f($x }"));
		assertEquals("2 Klammern sind nicht geschlossen, die innerste ist \"(\" in Zeile 1 Spalte 4.", german("f(g(1"));
		assertEquals(
			"2 Klammern sind vor diesem \"}\" nicht geschlossen, die innerste ist \"(\" in Zeile 1 Spalte 6.",
			german("{ f(g(1 }"));
		assertEquals("Zur schließenden Klammer \")\" in Zeile 1 Spalte 2 gibt es keine öffnende:"
			+ " Sie ist überzählig, oder die öffnende Klammer fehlt.", german("1)"));
	}

	private static String german(String source) {
		return Resources.getInstance(Locale.GERMAN).getString(hint(ScriptParser::parseExpression, source));
	}

	private static Object parseText(String source) throws ScriptSyntaxException {
		return ScriptParser.parseTextFunction(source, "m");
	}

	private static Object parseHtml(String source) throws ScriptSyntaxException {
		return ScriptParser.parseHtmlFunction(source, "m");
	}

	private static void assertVariable(String source, String name, int line, int column) {
		assertHint("\"" + name + "\" in line " + line + " column " + column + " is a variable: write it as $" + name
			+ ".", source);
	}

	private static void assertUnclosedComment(String source, int line, int column) {
		assertHint("The comment opened in line " + line + " column " + column + " is not closed.", source);
	}

	private static void assertUnopened(String source, String bracket, int line, int column) {
		assertHint("The closing bracket \"" + bracket + "\" in line " + line + " column " + column
			+ " has no opening bracket", source);
	}

	private static void assertHint(String expected, String source) {
		assertHint(ScriptParser::parseExpression, expected, source);
	}

	private static void assertHint(Reader reader, String expected, String source) {
		ResKey hint = hint(reader, source);
		assertNotNull("No hint for: " + source, hint);
		String message = Resources.getInstance(Locale.ENGLISH).getString(hint);
		assertTrue(source + ": " + message, message.startsWith(expected));
	}

	private static void assertNoHint(String source) {
		assertNoHint(ScriptParser::parseExpression, source);
	}

	private static void assertNoHint(Reader reader, String source) {
		ResKey hint = hint(reader, source);
		assertNull(source + ": " + hint, hint);
	}

	private static void assertCorrect(String source) {
		try {
			ScriptParser.parseExpression(source);
		} catch (ScriptSyntaxException ex) {
			throw new AssertionError(source, ex);
		}
	}

	/** The hint of the error the given source has, <code>null</code> if there is none. */
	private static ResKey hint(Reader reader, String source) {
		try {
			reader.read(source);
		} catch (ScriptSyntaxException ex) {
			assertEquals(source + ": " + ex.getMessage(), ScriptSyntaxException.Kind.SYNTAX, ex.getKind());
			ResKey detail = ex.getDetail();
			return detail.plain() == com.top_logic.basic.I18NConstants.JOIN__A_B ? (ResKey) detail.arguments()[0]
				: null;
		}
		fail("Must not be accepted: " + source);
		return null;
	}

	public static Test suite() {
		return suite(TestScriptSyntaxHints.class, SafeHTML.Module.INSTANCE);
	}

}
