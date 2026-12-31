/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.wysiwyg.ui;

import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredText;
import com.top_logic.layout.wysiwyg.ui.tlscript.StructuredTextKind;
import com.top_logic.model.search.expr.config.operations.TranslationFunctions;

/**
 * Test for {@link StructuredTextKind}, the processing of {@link StructuredText} by the TL-Script functions
 * of {@link TranslationFunctions}.
 */
@SuppressWarnings("javadoc")
public class TestStructuredTextKind extends AbstractSearchExpressionTest {

	private static final StructuredText GERMAN = new StructuredText("<p>Haus</p>");

	private static final StructuredText ENGLISH = new StructuredText("<p>house</p>");

	public void testInternationalize() throws Exception {
		I18NStructuredText text = (I18NStructuredText) execute(
			search("de -> en -> internationalize({'de': $de, 'en': $en}, translate: false)"), GERMAN, ENGLISH);

		assertEquals("<p>Haus</p>", text.localize(Locale.GERMAN).getSourceCode());
		assertEquals("<p>house</p>", text.localize(Locale.ENGLISH).getSourceCode());
	}

	public void testLocalize() throws Exception {
		I18NStructuredText text =
			new I18NStructuredText(Map.of(Locale.GERMAN, GERMAN, Locale.ENGLISH, ENGLISH));

		assertEquals(ENGLISH, execute(search("text -> localize($text, 'en')"), text));
		assertEquals(GERMAN, execute(search("text -> localize($text, 'de')"), text));
		assertEquals("A text in a single language is the text in each language.", GERMAN,
			execute(search("text -> localize($text, 'en')"), GERMAN));
	}

	public void testPlainText() throws Exception {
		Object text = eval("internationalize({'de': 'Haus', 'en': 'house'}, translate: false)");

		assertInstanceof(text, ResKey.class);
		assertEquals("house", execute(search("text -> localize($text, 'en')"), text));
	}

	/**
	 * A dictionary without texts is no text, neither a structured nor a plain one.
	 */
	public void testNoTexts() throws Exception {
		assertNull(eval("texts -> internationalize($texts, translate: false)", Map.of()));
	}

	public void testTranslationKeepsImages() {
		BinaryData logo = BinaryDataFactory.createBinaryData(new byte[] { 1 }, "image/png", "logo.png");
		StructuredText text = new StructuredText("<p>Haus</p>", Map.of("logo.png", logo));
		StructuredTextKind kind = new StructuredTextKind();

		assertTrue(kind.isText(text));
		assertFalse(kind.isText("Haus"));
		StructuredText translated = (StructuredText) kind.translated(text, "<p>house</p>");
		assertEquals("<p>house</p>", translated.getSourceCode());
		assertEquals(Map.of("logo.png", logo), translated.getImages());
	}

	public void testMissingLanguagesTranslated() {
		I18NStructuredText text = (I18NStructuredText) new StructuredTextKind()
			.internationalized(Map.of(Locale.GERMAN, GERMAN), Map.of(Locale.ENGLISH, "<p>house</p>"));

		assertEquals("<p>Haus</p>", text.localize(Locale.GERMAN).getSourceCode());
		assertEquals("<p>house</p>", text.localize(Locale.ENGLISH).getSourceCode());
	}

	/**
	 * The test suite, run against the default database only, because no test accesses the database.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestStructuredTextKind.class, getModules()));
	}

}
