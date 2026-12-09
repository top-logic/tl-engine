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
 * Test that {@link PdfFile} converts a page with text of the font size zero.
 */
public class TestPdfFileZeroFontSize extends AbstractSearchExpressionTest {

	/**
	 * A container with <code>font-size: 0</code> and white space between its inline blocks, which
	 * set a font size of their own.
	 */
	public void testInlineBlocksInContainerWithoutFontSize() throws Exception {
		String html = "<html><body><div style=\"font-size:0\"> "
			+ "<span style=\"display:inline-block;font-size:10pt\">First</span> "
			+ "<span style=\"display:inline-block;font-size:10pt\">Second</span> "
			+ "</div></body></html>";

		Expr expr = ExprFormat.INSTANCE.getValue("pdf", "html -> pdfFile($html, \"test.pdf\", offline: true)");
		BinaryData pdf = (BinaryData) QueryExecutor.compile(expr).execute(html);
		byte[] bytes;
		try (InputStream in = pdf.getStream()) {
			bytes = in.readAllBytes();
		}

		PdfReader reader = new PdfReader(bytes);
		try {
			String text = new PdfTextExtractor(reader).getTextFromPage(1);
			assertTrue(text, text.contains("First"));
			assertTrue(text, text.contains("Second"));
		} finally {
			reader.close();
		}
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestPdfFileZeroFontSize.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules()));
	}

}
