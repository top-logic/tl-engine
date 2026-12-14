/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.InputStream;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test that {@link PdfFile} keeps quotation marks with the word they enclose when it wraps a line.
 */
public class TestPdfFileLineBreaks extends AbstractSearchExpressionTest {

	private static final String TEXT = "Er sagte „Hallo“ und »sagt« es.";

	/**
	 * Renders the text in boxes of many widths, so that each possible break point of the text is
	 * used in one of them.
	 */
	public void testNoLineStartsWithClosingQuote() throws Exception {
		StringBuilder html = new StringBuilder("<html><body style=\"font-size:20px\">");
		int boxes = 0;
		for (int width = 40; width <= 400; width += 4) {
			html.append("<div style=\"width:").append(width).append("px\">").append(TEXT).append("</div>");
			boxes++;
		}
		html.append("</body></html>");

		Expr expr = ExprFormat.INSTANCE.getValue("pdf", "html -> pdfFile($html, \"test.pdf\", offline: true)");
		BinaryData pdf = (BinaryData) QueryExecutor.compile(expr).execute(html.toString());
		byte[] bytes;
		try (InputStream in = pdf.getStream()) {
			bytes = in.readAllBytes();
		}

		PdfReader reader = new PdfReader(bytes);
		try {
			PdfTextExtractor extractor = new PdfTextExtractor(reader);
			int lines = 0;
			for (int page = 1; page <= reader.getNumberOfPages(); page++) {
				for (String line : extractor.getTextFromPage(page).split("\n")) {
					String text = line.strip();
					assertFalse(text, text.startsWith("“") || text.startsWith("«"));
					assertFalse(text, text.endsWith("„") || text.endsWith("»"));
					lines++;
				}
			}
			assertTrue("The text wraps in the narrow boxes.", lines > boxes);
		} finally {
			reader.close();
		}
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestPdfFileLineBreaks.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules()));
	}

}
