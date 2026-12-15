/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.StringField;

/**
 * Tests that the {@link StructuredTextControl} stores and shows no text from which the HTML parser
 * of a browser builds an element with an event attribute.
 *
 * <p>
 * Each refused text of these tests is text without elements for an XML parser. The HTML parser of
 * a browser builds an element with an event attribute from it. The tests read the stored text and the
 * displayed text with an HTML parser.
 * </p>
 *
 * <p>
 * The display shows a stored text that the HTML check refuses as plain text, and an ordinary text
 * unchanged.
 * </p>
 */
public class TestStructuredTextParseAgreement extends TestControl {

	private static final String HANDLER = "onerror=\"window.tlProbe=1\"";

	private static final String CDATA_SECTION = "<p><![CDATA[x><img src=\"x\" " + HANDLER + ">]]></p>";

	private static final String COMMENT_IN_STYLE =
		"<p><style><!--</style><img src=\"x\" " + HANDLER + ">--></style></p>";

	private static final String COMMENT_IN_SCRIPT =
		"<p><script type=\"text/tlscript\"><!--</script><img src=\"x\" " + HANDLER + ">--></script></p>";

	private static final String ABRUPT_COMMENT = "<p><!--><img src=\"x\" " + HANDLER + ">--></p>";

	private static final String PROCESSING_INSTRUCTION = "<p><?x > <img src=\"x\" " + HANDLER + "> ?></p>";

	/**
	 * A comment in a style element that starts with a closing angle bracket, and an end tag of the
	 * paragraph in it.
	 */
	private static final String ABRUPT_COMMENT_IN_STYLE =
		"<p><style><!--></p><img src=\"x\" " + HANDLER + ">--></style></p>";

	/** A text that ends with an empty style element written as an empty-element tag. */
	private static final String EMPTY_STYLE = "<p>a</p><style/>";

	/** A text with an end tag of a style element in a comment, shown after {@link #EMPTY_STYLE}. */
	private static final String STYLE_END_TAG_IN_COMMENT =
		"<p><!--</style><img src=\"x\" " + HANDLER + ">--></p>";

	/** A text with a CDATA section that holds the start of a comment. */
	private static final String CDATA_WITH_COMMENT_START = "<p><![CDATA[><!--]]></p>";

	/**
	 * A text with a processing instruction that holds the start of a comment, after a comment that
	 * is no well-formed XML.
	 */
	private static final String PROCESSING_INSTRUCTION_WITH_COMMENT_START =
		"<p><!-- a -- b --></p><?x a='><!--'?>";

	/** A text with a CDATA section in a style element that holds the end of a comment. */
	private static final String COMMENT_END_IN_STYLE =
		"<p>x</p><style><![CDATA[--><img src=\"x\" " + HANDLER + ">]]></style>";

	/** A text with names in upper case, as older texts have them. */
	private static final String UPPER_CASE_NAMES = "<P STYLE=\"color: red\">x</P>";

	/** A text with an element of an undeclared namespace prefix, which is no well-formed XML. */
	private static final String UNDECLARED_PREFIX = "<p>Text<o:p></o:p></p>";

	/**
	 * A text with markup in a style element: the browser reads it as the text of the style, the XML
	 * parser of the classic form as elements.
	 */
	private static final String MARKUP_IN_STYLE = "<p><style><img src=\"x\" " + HANDLER + " /></style></p>";

	private static final String PLAIN_TEXT = "<p>text</p>";

	/**
	 * A text as the editor stores it, with an entity, a no-break space, a link, a list, a table, a
	 * pre-formatted text, an image, a style element and a TL-Script element.
	 */
	private static final String ORDINARY_TEXT = "<h2>Title</h2><p>a &amp; b&#xa0;c <strong>bold</strong> "
		+ "<a href=\"https://www.top-logic.com\" target=\"_blank\">link</a></p><ul><li>one</li></ul>"
		+ "<table><tbody><tr><td colspan=\"2\">cell</td></tr></tbody></table><pre>x &lt; y</pre>"
		+ "<p><img src=\"x.png\" alt=\"x\" /></p><style>p { color: red; }</style>"
		+ "<script type=\"text/tlscript\">$x</script>";

	/** The warnings logged while the last text was displayed. */
	private List<LogEntry> _warnings;

	/**
	 * A plain text is stored, so that the other save tests do not pass by a failing save.
	 */
	public void testSavePlainText() {
		assertEquals(PLAIN_TEXT, save(PLAIN_TEXT));
	}

	/** Saves a CDATA section. */
	public void testSaveCdataSection() {
		assertNoEventHandler("Stored", save(CDATA_SECTION));
	}

	/** Saves a comment in a style element. */
	public void testSaveCommentInStyle() {
		assertNoEventHandler("Stored", save(COMMENT_IN_STYLE));
	}

	/** Saves a comment in a script element of the allowed script type. */
	public void testSaveCommentInScript() {
		assertNoEventHandler("Stored", save(COMMENT_IN_SCRIPT));
	}

	/** Saves a comment that starts with a closing angle bracket. */
	public void testSaveAbruptComment() {
		assertNoEventHandler("Stored", save(ABRUPT_COMMENT));
	}

	/** Saves a processing instruction. */
	public void testSaveProcessingInstruction() {
		assertNoEventHandler("Stored", save(PROCESSING_INSTRUCTION));
	}

	/**
	 * A plain text is displayed, so that the other display tests do not pass by an empty display.
	 */
	public void testDisplayPlainText() {
		String displayed = display(PLAIN_TEXT);
		assertTrue(displayed, displayed.contains(PLAIN_TEXT));
		assertNoEventHandler("Displayed", displayed);
	}

	/** Displays a stored CDATA section. */
	public void testDisplayCdataSection() {
		assertNoEventHandler("Displayed", display(CDATA_SECTION));
	}

	/** Displays a stored comment in a style element. */
	public void testDisplayCommentInStyle() {
		assertNoEventHandler("Displayed", display(COMMENT_IN_STYLE));
	}

	/** Displays a stored comment in a script element of the allowed script type. */
	public void testDisplayCommentInScript() {
		assertNoEventHandler("Displayed", display(COMMENT_IN_SCRIPT));
	}

	/** Displays a stored comment that starts with a closing angle bracket. */
	public void testDisplayAbruptComment() {
		assertNoEventHandler("Displayed", display(ABRUPT_COMMENT));
	}

	/** Displays a stored processing instruction. */
	public void testDisplayProcessingInstruction() {
		assertNoEventHandler("Displayed", display(PROCESSING_INSTRUCTION));
	}

	/**
	 * A stored text that the HTML check refuses is shown as plain text, and one warning is logged
	 * that contains nothing of the text.
	 */
	public void testDisplayRefusedTextAsPlainText() {
		Element frame = Jsoup.parse(display(ABRUPT_COMMENT)).selectFirst(".immutableSourceCodeFrame");
		assertEquals(ABRUPT_COMMENT, frame.wholeText());
		assertEquals(0, frame.childrenSize());

		assertEquals(1, _warnings.size());
		String warning = _warnings.get(0).getMessage();
		assertFalse(warning, warning.contains("tlProbe"));
		assertFalse(warning, warning.contains("onerror"));
	}

	/**
	 * An ordinary text is displayed unchanged and without a warning.
	 */
	public void testDisplayOrdinaryText() {
		String displayed = display(ORDINARY_TEXT);
		assertTrue(displayed, displayed.contains(ORDINARY_TEXT));
		assertEquals(0, _warnings.size());
	}

	/**
	 * A changed value that the HTML check refuses is sent to the client as plain text.
	 */
	public void testUpdateRefusedTextAsPlainText() {
		Element content = Jsoup.parseBodyFragment(update(ABRUPT_COMMENT)).body();
		assertEquals(ABRUPT_COMMENT, content.wholeText());
		assertEquals(0, content.childrenSize());
	}

	/** Displays a stored comment in a style element that starts with a closing angle bracket. */
	public void testDisplayAbruptCommentInStyle() {
		assertNoEventHandler("Displayed", display(ABRUPT_COMMENT_IN_STYLE));
	}

	/** Saves a comment in a style element that starts with a closing angle bracket. */
	public void testSaveAbruptCommentInStyle() {
		assertNoEventHandler("Stored", save(ABRUPT_COMMENT_IN_STYLE));
	}

	/** Sends a changed value with a comment in a style element that starts with a closing angle bracket. */
	public void testUpdateAbruptCommentInStyle() {
		assertNoEventHandler("Updated", update(ABRUPT_COMMENT_IN_STYLE));
	}

	/** Displays a text with an empty style element before another text in the same page. */
	public void testDisplayEmptyStyleBeforeOtherText() {
		assertNoEventHandler("Displayed", display(EMPTY_STYLE) + display(STYLE_END_TAG_IN_COMMENT));
	}

	/** Saves a text with an empty style element, shown before another text in the same page. */
	public void testSaveEmptyStyleBeforeOtherText() {
		assertNoEventHandler("Stored", nonNull(save(EMPTY_STYLE)) + nonNull(save(STYLE_END_TAG_IN_COMMENT)));
	}

	/** Sends a changed value with an empty style element before another text in the same page. */
	public void testUpdateEmptyStyleBeforeOtherText() {
		assertNoEventHandler("Updated", update(EMPTY_STYLE) + update(STYLE_END_TAG_IN_COMMENT));
	}

	/** Displays a text with a CDATA section before another text in the same page. */
	public void testDisplayCdataBeforeOtherText() {
		assertNoEventHandler("Displayed", display(CDATA_WITH_COMMENT_START) + display(COMMENT_END_IN_STYLE));
	}

	/** Saves a text with a CDATA section, shown before another text in the same page. */
	public void testSaveCdataBeforeOtherText() {
		assertNoEventHandler("Stored",
			nonNull(save(CDATA_WITH_COMMENT_START)) + nonNull(save(COMMENT_END_IN_STYLE)));
	}

	/** Sends a changed value with a CDATA section before another text in the same page. */
	public void testUpdateCdataBeforeOtherText() {
		assertNoEventHandler("Updated", update(CDATA_WITH_COMMENT_START) + update(COMMENT_END_IN_STYLE));
	}

	/** Displays a text with a processing instruction before another text in the same page. */
	public void testDisplayProcessingInstructionBeforeOtherText() {
		assertNoEventHandler("Displayed",
			display(PROCESSING_INSTRUCTION_WITH_COMMENT_START) + display(COMMENT_END_IN_STYLE));
	}

	/** Saves a text with a processing instruction, shown before another text in the same page. */
	public void testSaveProcessingInstructionBeforeOtherText() {
		assertNoEventHandler("Stored",
			nonNull(save(PROCESSING_INSTRUCTION_WITH_COMMENT_START)) + nonNull(save(COMMENT_END_IN_STYLE)));
	}

	/** Sends a changed value with a processing instruction before another text in the same page. */
	public void testUpdateProcessingInstructionBeforeOtherText() {
		assertNoEventHandler("Updated",
			update(PROCESSING_INSTRUCTION_WITH_COMMENT_START) + update(COMMENT_END_IN_STYLE));
	}

	/**
	 * A stored text with names in upper case is displayed as HTML, since the browser reads names
	 * without case.
	 */
	public void testDisplayUpperCaseNames() {
		Element frame = Jsoup.parse(display(UPPER_CASE_NAMES)).selectFirst(".immutableSourceCodeFrame");
		assertEquals(1, frame.select("p[style]").size());
		assertEquals(0, _warnings.size());
	}

	/**
	 * A stored text that is no well-formed XML, but has only allowed elements for the browser, is
	 * displayed as HTML.
	 */
	public void testDisplayTextThatIsNoXML() {
		Element frame = Jsoup.parse(display(UNDECLARED_PREFIX)).selectFirst(".immutableSourceCodeFrame");
		assertEquals(1, frame.select("p").size());
		assertEquals(0, _warnings.size());
	}

	/**
	 * A stored text with markup in a style element is displayed as HTML, and the browser builds no
	 * element from the markup, although the display reads the text as XML and writes it again.
	 */
	public void testDisplayMarkupInStyle() {
		String displayed = display(MARKUP_IN_STYLE);
		assertNoEventHandler("Displayed", displayed);
		Element frame = Jsoup.parse(displayed).selectFirst(".immutableSourceCodeFrame");
		assertEquals(1, frame.select("p > style").size());
		assertEquals(0, _warnings.size());
	}

	/** Saves a text with markup in a style element. */
	public void testSaveMarkupInStyle() {
		String stored = save(MARKUP_IN_STYLE);
		assertNotNull(stored);
		assertNoEventHandler("Stored", stored);
	}

	/**
	 * A renderer that writes a control for each value logs a refused stored text at the debug
	 * level, so that a table of such texts does not fill the log with warnings.
	 */
	public void testRendererLogsNoWarning() throws IOException {
		StringWriter buffer = new StringWriter();
		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			HTMLRenderer.INSTANCE.write(displayContext(), new TagWriter(buffer), new StructuredText(ABRUPT_COMMENT));
		} finally {
			warnings.deactivate();
		}
		assertEquals(0, warnings.getLogEntries().size());
		Element frame = Jsoup.parse(buffer.toString()).selectFirst(".immutableSourceCodeFrame");
		assertEquals(ABRUPT_COMMENT, frame.wholeText());
	}

	/**
	 * Sends the given text from the editor, as the client does, and gives the stored text,
	 * <code>null</code> if nothing is stored.
	 */
	private String save(String html) {
		StringField field = FormFactory.newStringField("text");
		StructuredTextControl control = new StructuredTextControl(field);
		writeControl(control);
		try {
			executeControlCommand(control, "valueChanged", Collections.singletonMap("value", html));
		} catch (RuntimeException ex) {
			// Refused by the check of the control.
		}
		return (String) field.getValue();
	}

	/**
	 * The output of the control that displays the given stored text to a reader.
	 *
	 * <p>
	 * The warnings logged meanwhile are kept in {@link #_warnings}.
	 * </p>
	 */
	private String display(String html) {
		StringField field = FormFactory.newStringField("text");
		field.setValue(html);
		field.setImmutable(true);
		StructuredTextControl control = new StructuredTextControl(field);
		StringWriter buffer = new StringWriter();
		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			control.write(displayContext(), new TagWriter(buffer));
		} catch (IOException ex) {
			throw new AssertionError(ex);
		} finally {
			warnings.deactivate();
		}
		_warnings = warnings.getLogEntries();
		return buffer.toString();
	}

	/**
	 * The content that an editor receives when its value changes to the given text.
	 */
	private String update(String html) {
		StringField field = FormFactory.newStringField("text");
		field.setValue(PLAIN_TEXT);
		StructuredTextControl control = new StructuredTextControl(field);
		writeControl(control);

		field.setValue(html);
		StringWriter buffer = new StringWriter();
		revalidate(control, buffer);
		String script = Jsoup.parse(buffer.toString(), "", Parser.xmlParser()).wholeText();
		int call = script.indexOf("StructuredText.replaceContent(");
		assertTrue(script, call >= 0);
		List<String> arguments = jsStrings(script, call);
		assertEquals(script, 3, arguments.size());
		return arguments.get(2);
	}

	/**
	 * The values of the JavaScript string literals in the given script from the given position up
	 * to the end of the call.
	 */
	private static List<String> jsStrings(String script, int start) {
		List<String> result = new ArrayList<>();
		StringBuilder value = null;
		char quote = 0;
		for (int n = start; n < script.length(); n++) {
			char c = script.charAt(n);
			if (value == null) {
				if (c == '\'' || c == '"') {
					quote = c;
					value = new StringBuilder();
				} else if (c == ')') {
					break;
				}
			} else if (c == quote) {
				result.add(value.toString());
				value = null;
			} else if (c == '\\') {
				char escaped = script.charAt(++n);
				switch (escaped) {
					case 'u':
						value.append((char) Integer.parseInt(script.substring(n + 1, n + 5), 16));
						n += 4;
						break;
					case 'n':
						value.append('\n');
						break;
					case 'r':
						value.append('\r');
						break;
					case 't':
						value.append('\t');
						break;
					default:
						value.append(escaped);
				}
			} else {
				value.append(c);
			}
		}
		return result;
	}

	private static String nonNull(String html) {
		return html == null ? "" : html;
	}

	private static void assertNoEventHandler(String what, String html) {
		if (html == null) {
			return;
		}
		Elements handlers = Jsoup.parseBodyFragment(html).select("[^on]");
		assertTrue(what + " text gives an element with an event attribute to an HTML parser: " + handlers
			+ " Text: " + html, handlers.isEmpty());
	}

	/**
	 * The suite starting the services of the control.
	 */
	public static Test suite() {
		return suite(ServiceTestSetup.createSetup(TestStructuredTextParseAgreement.class,
			StructuredTextConfigService.Module.INSTANCE,
			SafeHTML.Module.INSTANCE));
	}

}
