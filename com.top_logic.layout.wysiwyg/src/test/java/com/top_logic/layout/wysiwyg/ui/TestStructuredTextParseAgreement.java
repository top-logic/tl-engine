/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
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
		Element frame = Jsoup.parse(display(CDATA_SECTION)).selectFirst(".immutableSourceCodeFrame");
		assertEquals(CDATA_SECTION, frame.wholeText());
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
		StringField field = FormFactory.newStringField("text");
		field.setValue(PLAIN_TEXT);
		StructuredTextControl control = new StructuredTextControl(field);
		writeControl(control);

		field.setValue(ABRUPT_COMMENT);
		String update = update(control);
		// The update holds the content as a JavaScript string within XML. There, the plain text has
		// its characters as entities, and markup has its "<" as a JavaScript escape.
		assertTrue(update, update.contains("&amp;lt;p&amp;gt;&amp;lt;!--&amp;gt;&amp;lt;img"));
		assertFalse(update, update.contains("\\u003Cimg"));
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
	 * The update that the given control sends to the client.
	 */
	private String update(StructuredTextControl control) {
		StringWriter buffer = new StringWriter();
		revalidate(control, buffer);
		return buffer.toString();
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
