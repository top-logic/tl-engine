/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.wysiwyg;

import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.wysiwyg.ui.StructuredText;

/**
 * Tests that the {@link ReactWysiwygControl} stores and shows no text from which the HTML parser of
 * a browser builds an element with an event attribute.
 *
 * <p>
 * Each refused text of these tests is text without elements for an XML parser. The HTML parser of
 * a browser builds an element with an event attribute from it. The tests read the stored text and the
 * text that the display puts into the page with an HTML parser.
 * </p>
 *
 * <p>
 * The display shows a stored text that the HTML check refuses as plain text, and an ordinary text
 * unchanged.
 * </p>
 */
public class TestReactWysiwygParseAgreement extends TestCase {

	private static final String HANDLER = "onerror=\"window.tlProbe=1\"";

	private static final String CDATA_SECTION = "<p><![CDATA[x><img src=\"x\" " + HANDLER + ">]]></p>";

	private static final String COMMENT_IN_STYLE =
		"<p><style><!--</style><img src=\"x\" " + HANDLER + ">--></style></p>";

	private static final String COMMENT_IN_SCRIPT =
		"<p><script type=\"text/tlscript\"><!--</script><img src=\"x\" " + HANDLER + ">--></script></p>";

	private static final String ABRUPT_COMMENT = "<p><!--><img src=\"x\" " + HANDLER + ">--></p>";

	private static final String PROCESSING_INSTRUCTION = "<p><?x > <img src=\"x\" " + HANDLER + "> ?></p>";

	/** A text with markup in a style element, which the browser reads as the text of the style. */
	private static final String MARKUP_IN_STYLE = "<p><style><img src=\"x\" " + HANDLER + " /></style></p>";

	private static final String PLAIN_TEXT = "<p>text</p>";

	/** A text with an element that the HTML check refuses, from a writer that the editor trusts. */
	private static final String TRUSTED_TEXT = "<p>Clip <video src=\"clip.mp4\"></video></p>";

	/** Another text from a trusted writer. */
	private static final String OTHER_TRUSTED_TEXT = "<p>Other clip <video src=\"other.mp4\"></video></p>";

	private static final String FORMER_TEXT = "<p>former</p>";

	/**
	 * A text as the editor stores it, with an entity, a no-break space, a link, a list, a table, a
	 * pre-formatted text, an image, a style element and a TL-Script element.
	 */
	private static final String ORDINARY_TEXT = "<h2>Title</h2><p>a &amp; b&nbsp;c <strong>bold</strong> "
		+ "<a href=\"https://www.top-logic.com\" target=\"_blank\">link</a></p><ul><li>one</li></ul>"
		+ "<table><tbody><tr><td colspan=\"2\">cell</td></tr></tbody></table><pre>x &lt; y</pre>"
		+ "<p><img src=\"x.png\" alt=\"x\"></p><style>p > b { color: red; }</style>"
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
		assertEquals(PLAIN_TEXT, display(PLAIN_TEXT));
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
		assertPlainText(CDATA_SECTION, display(CDATA_SECTION));

		assertEquals(1, _warnings.size());
		String warning = _warnings.get(0).getMessage();
		assertFalse(warning, warning.contains("tlProbe"));
		assertFalse(warning, warning.contains("onerror"));
	}

	/**
	 * A stored text that is no well-formed XML, but has only allowed elements for the browser, is
	 * displayed as HTML.
	 */
	public void testDisplayTextThatIsNoXML() {
		Element body = Jsoup.parseBodyFragment(display("<p>a & b<br>c</p><p>d")).body();
		assertEquals(2, body.select("p").size());
		assertEquals(1, body.select("br").size());
		assertEquals(0, _warnings.size());
	}

	/**
	 * A stored text with markup in a style element is displayed as HTML, and the browser builds no
	 * element from the markup.
	 */
	public void testDisplayMarkupInStyle() {
		String displayed = display(MARKUP_IN_STYLE);
		assertNoEventHandler("Displayed", displayed);
		assertEquals(1, Jsoup.parseBodyFragment(displayed).select("p > style").size());
		assertEquals(0, _warnings.size());
	}

	/**
	 * An editor logs at most one warning for the refused texts it shows.
	 */
	public void testOneWarningPerEditor() {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(CDATA_SECTION));
		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			ReactWysiwygControl editor = new ReactWysiwygControl(context(), model);
			model.setValue(new StructuredText(ABRUPT_COMMENT));
			assertPlainText(ABRUPT_COMMENT, value(editor));
		} finally {
			warnings.deactivate();
		}
		assertEquals(1, warnings.getLogEntries().size());
	}

	/**
	 * An ordinary text is displayed unchanged and without a warning.
	 */
	public void testDisplayOrdinaryText() {
		assertEquals(ORDINARY_TEXT, display(ORDINARY_TEXT));
		assertEquals(0, _warnings.size());
	}

	/**
	 * A changed value that the HTML check refuses is sent to the editor as plain text.
	 */
	public void testUpdateRefusedTextAsPlainText() {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(PLAIN_TEXT));
		ReactWysiwygControl editor = new ReactWysiwygControl(context(), model);

		model.setValue(new StructuredText(ABRUPT_COMMENT));

		assertPlainText(ABRUPT_COMMENT, value(editor));
	}

	/**
	 * An editor without the HTML check trusts the writers of its texts: it shows a stored text that
	 * the check refuses as HTML, also after a change of the value.
	 */
	public void testDisplayWithoutCheck() {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(TRUSTED_TEXT));
		model.setEditable(false);
		ReactWysiwygControl display = new ReactWysiwygControl(context(), model);
		assertPlainText(TRUSTED_TEXT, value(display));

		display.setCheckHtml(false);
		assertEquals(TRUSTED_TEXT, value(display));

		model.setValue(new StructuredText(OTHER_TRUSTED_TEXT));
		assertEquals(OTHER_TRUSTED_TEXT, value(display));
	}

	/**
	 * A text the field has rejected stays in the editor when the HTML check is switched: as plain text
	 * with the check, as HTML without.
	 */
	public void testRejectedTextWithoutCheck() {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(FORMER_TEXT));
		ReactWysiwygControl editor = new ReactWysiwygControl(context(), model);
		editor.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of("value", TRUSTED_TEXT));
		assertNotNull(model.getRejectedInput());

		editor.setCheckHtml(false);
		assertEquals(TRUSTED_TEXT, value(editor));

		editor.setCheckHtml(true);
		assertPlainText(TRUSTED_TEXT, value(editor));

		model.discardRejectedInput();
		assertEquals(FORMER_TEXT, value(editor));
	}

	/**
	 * Sends the given text from the editor, as the client does, and gives the stored text.
	 */
	private static String save(String html) {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(FORMER_TEXT));
		ReactWysiwygControl editor = new ReactWysiwygControl(context(), model);
		editor.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of("value", html));
		return ((StructuredText) model.getValue()).getSourceCode();
	}

	/**
	 * The text that the display of the given stored text puts into the page of a reader.
	 *
	 * <p>
	 * The warnings logged meanwhile are kept in {@link #_warnings}.
	 * </p>
	 */
	private String display(String html) {
		AbstractFieldModel model = new AbstractFieldModel(new StructuredText(html));
		model.setEditable(false);
		CollectingLogListener warnings = new CollectingLogListener(Set.of(Level.WARN), true);
		ReactWysiwygControl display;
		try {
			display = new ReactWysiwygControl(context(), model);
		} finally {
			warnings.deactivate();
		}
		_warnings = warnings.getLogEntries();
		return value(display);
	}

	/**
	 * The value that the given control sends to the client.
	 */
	private static String value(ReactWysiwygControl control) {
		return (String) control.scriptingScalarState().get(FieldState.VALUE__PROP);
	}

	private static DefaultReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * Asserts that the page shows the given text as its characters, without an element.
	 */
	private static void assertPlainText(String expected, String html) {
		Element body = Jsoup.parseBodyFragment(html).body();
		assertEquals(expected, body.wholeText());
		assertEquals(0, body.childrenSize());
	}

	private static void assertNoEventHandler(String what, String html) {
		Elements handlers = Jsoup.parseBodyFragment(html).select("[^on]");
		assertTrue(what + " text gives an element with an event attribute to an HTML parser: " + handlers
			+ " Text: " + html, handlers.isEmpty());
	}

	/**
	 * The suite starting the services of the control.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestReactWysiwygParseAgreement.class,
			ThreadContextManager.Module.INSTANCE,
			SafeHTML.Module.INSTANCE));
	}

}
