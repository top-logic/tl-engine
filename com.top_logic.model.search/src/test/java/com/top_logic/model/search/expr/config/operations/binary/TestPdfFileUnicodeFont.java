/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.lowagie.text.pdf.PdfDictionary;
import com.lowagie.text.pdf.PdfName;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test of the font {@link PdfFile#UNICODE_FONT_FAMILY} that {@link PdfFile} embeds for characters
 * the built-in fonts of a PDF do not know.
 */
public class TestPdfFileUnicodeFont extends AbstractSearchExpressionTest {

	private static final String TEXT = "Saldo −120 → offen";

	public void testNamedFontKeepsCharactersBeyondCodePage() throws Exception {
		byte[] pdf = render("<style>body{font-family:" + PdfFile.UNICODE_FONT_FAMILY + "}</style>");

		PdfReader reader = new PdfReader(pdf);
		try {
			assertEquals(TEXT, new PdfTextExtractor(reader).getTextFromPage(1).trim());
			Set<String> fonts = fonts(reader);
			assertTrue("Embedded subset of the font: " + fonts,
				fonts.stream().anyMatch(font -> font.matches("/[A-Z]{6}\\+Inter.*")));
		} finally {
			reader.close();
		}
	}

	public void testPageWithoutTheFontKeepsTheBuiltInFonts() throws Exception {
		byte[] pdf = render("");

		PdfReader reader = new PdfReader(pdf);
		try {
			Set<String> fonts = fonts(reader);
			assertFalse("No Inter font: " + fonts, fonts.stream().anyMatch(font -> font.contains("Inter")));
		} finally {
			reader.close();
		}
	}

	private static Set<String> fonts(PdfReader reader) {
		Set<String> result = new HashSet<>();
		PdfDictionary fonts = reader.getPageN(1).getAsDict(PdfName.RESOURCES).getAsDict(PdfName.FONT);
		for (PdfName key : fonts.getKeys()) {
			result.add(fonts.getAsDict(key).getAsName(PdfName.BASEFONT).toString());
		}
		return result;
	}

	private static byte[] render(String style) throws Exception {
		String html = "<html><head>" + style + "</head><body><p>" + TEXT + "</p></body></html>";
		Expr expr = ExprFormat.INSTANCE.getValue("pdf", "html -> pdfFile($html, \"test.pdf\", offline: true)");
		BinaryData pdf = (BinaryData) QueryExecutor.compile(expr).execute(html);
		return bytes(pdf);
	}

	private static byte[] bytes(BinaryData pdf) throws IOException {
		try (InputStream in = pdf.getStream()) {
			return in.readAllBytes();
		}
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestPdfFileUnicodeFont.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules()));
	}

}
