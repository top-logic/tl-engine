/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.build.doclet;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Properties;
import java.util.spi.ToolProvider;

import junit.framework.TestCase;

import com.top_logic.build.doclet.TLDoclet;

/**
 * Test for the documentation of TL-Script functions implemented as static Java methods.
 *
 * <p>
 * Runs the {@link TLDoclet} on the fixtures in <code>src/test/fixtures/script</code>.
 * </p>
 */
public class TestScriptFunctionDoc extends TestCase {

	private static final String FIXTURES = "src/test/fixtures/script";

	private static final String PACKAGE = "test.script";

	private static final String SELECT = PACKAGE + ".ExampleFunctions.select";

	private static final String MARKUP = PACKAGE + ".ExampleFunctions.markup";

	private static final String HEADER = "class." + PACKAGE + ".I18NConstants.HEADER";

	private static final File OUT_DIR = new File("target/test-script-function-doc");

	private Properties _messages;

	private String _output;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		OUT_DIR.mkdirs();
		File messagesFile = new File(OUT_DIR, "messages_en.properties");
		Files.deleteIfExists(messagesFile.toPath());

		String cp = System.getProperty("java.class.path");
		String[] docArgs = {
			"-sourcepath", FIXTURES,
			"-docletpath", cp,
			"-doclet", TLDoclet.class.getName(),
			"-d", OUT_DIR.getPath(),
			"-targetMessages", messagesFile.getPath(),
			PACKAGE,
		};

		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (PrintStream out = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
			int result = ToolProvider.findFirst("javadoc").get().run(out, out, docArgs);
			_output = buffer.toString(StandardCharsets.UTF_8);
			assertEquals(_output, 0, result);
		}

		_messages = new Properties();
		try (InputStream in = Files.newInputStream(messagesFile.toPath())) {
			_messages.load(new InputStreamReader(in, StandardCharsets.UTF_8));
		} catch (IOException ex) {
			fail("No messages written: " + _output);
		}
	}

	/** The line breaks and the indentation of an example are kept, other white space is collapsed. */
	public void testPreformattedText() {
		assertEquals("Selects the elements of a list. <pre>\nlist(1, 2, 3)\n  .filter(x -&gt;\n    $x &lt; 3)\n\n"
			+ "// Delivers:   [1, 2]</pre> <p> The order is kept. </p>",
			_messages.getProperty(SELECT + ".tooltip"));
		assertEquals("The elements, e.g. <pre class=\"code\">{\n1:  \"a\"\n}</pre>",
			_messages.getProperty(SELECT + ".param.list.tooltip"));
		assertEquals("The <pre>single line</pre> result.", _messages.getProperty(SELECT + ".return"));
	}

	/** The lines after one that starts directly after the opening tag stay indented. */
	public void testIndentationAfterFirstLine() {
		assertEquals("Another function. <pre>list(1, 2)\n  .map(x -&gt; $x)\n  .size()</pre>",
			_messages.getProperty(PACKAGE + ".PrefixedFunctions.other.tooltip"));
	}

	/** The contents of literal tags are text, not markup. */
	public void testLiteralText() {
		assertEquals("Renders the element &lt;drag&gt;, if a &lt; b &amp;&amp; $x -&gt; true, but &lt;b&gt; is text. "
			+ "<pre>\n\n&lt;drag&gt;\n  &lt;drop/&gt;\n&lt;/drag&gt;</pre>",
			_messages.getProperty(MARKUP + ".tooltip"));
		assertEquals("The &lt;tag&gt;.", _messages.getProperty(MARKUP + ".param.tag.tooltip"));
		assertEquals("The &amp;lt; entity.", _messages.getProperty(MARKUP + ".return"));
	}

	/** A message is displayed as text, only its documentation is HTML. */
	public void testLiteralTextOfMessage() {
		assertEquals("Bearer <token>", _messages.getProperty(HEADER));
		assertEquals("The header with the &lt;token&gt;.", _messages.getProperty(HEADER + ".tooltip"));
		assertEquals("Shown when a &lt; b.", _messages.getProperty(HEADER + ".help"));
	}

	/** The JavaDoc pages show the contents of literal tags. */
	public void testLiteralTextOfPages() throws IOException {
		String page =
			Files.readString(new File(OUT_DIR, "test/script/ExampleFunctions.xml").toPath(), StandardCharsets.UTF_8);
		assertTrue(page, page.contains("<code>&lt;drag&gt;</code>"));
		assertTrue(page, page.contains("but &lt;b&gt; is text."));
	}

	/** A reference to another function is a link to its documentation, by the name scripts use. */
	public void testLinkToFunction() {
		assertEquals("Works like <a class=\"tlObject\" href=\"?page=exampleFunctionsSelect\">select()</a>, see also "
			+ "<a class=\"tlObject\" href=\"?page=myOther\">myOther</a> and <i>object</i>.",
			_messages.getProperty(PACKAGE + ".PrefixedFunctions.first.tooltip"));
		assertEquals("The value of <a class=\"tlObject\" href=\"?page=myOther\">myOther</a>.",
			_messages.getProperty(PACKAGE + ".PrefixedFunctions.first.param.arg.tooltip"));
	}

	/** Parameters that are no arguments of the script need no description. */
	public void testNoArguments() {
		assertEquals("The argument.", _messages.getProperty(PACKAGE + ".ExampleFunctions.build.param.arg.tooltip"));
		assertFalse(_output, _output.contains("Missing description"));
	}

}
