/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;

import junit.framework.TestCase;

/**
 * Tests for {@link PdfPageText}: the text of a page keeps its columns, and running text keeps its
 * single spaces.
 */
public class TestPdfPageText extends TestCase {

	private static final float[] COLUMNS = { 40, 80, 220, 280 };

	private static final String[][] TABLE = {
		{ "Pos", "Article", "Qty", "Price" },
		{ "1", "Widget", "10", "12.50" },
		{ "2", "Gear wheel, large", "250", "3.75" },
		{ "3", "WWWWWWWWWWWW", "7", "1,024.00" },
	};

	/** The values of one table column start at the same character offset in every line. */
	public void testTableColumnsStayAligned() throws Exception {
		String text = textOf(FixturePdf.table(COLUMNS, TABLE));

		String[] lines = text.split("\n");
		assertEquals(text, TABLE.length, lines.length);
		for (int column = 0; column < COLUMNS.length; column++) {
			int expected = offsets(lines[0], TABLE[0])[column];
			for (int row = 1; row < TABLE.length; row++) {
				assertEquals("column " + column + " of line " + row + " in:\n" + text, expected,
					offsets(lines[row], TABLE[row])[column]);
			}
		}
		assertTrue("the first column starts the line: " + text, lines[1].startsWith("1 "));
	}

	/** Running text keeps single spaces between its words. */
	public void testRunningTextKeepsSingleSpaces() throws Exception {
		String text = textOf(FixturePdf.of(1, page -> "Finding 1 of the report, with figures of the quarter."));

		assertEquals("Finding 1 of the report, with figures of the quarter.", text);
	}

	/** Each page of the result belongs to its page; a page without text is empty. */
	public void testPagesWithoutTextAreEmpty() throws Exception {
		byte[] pdf = FixturePdf.of(3, page -> page == 2 ? "" : "Page " + page + ".");
		try (PDDocument document = PdfDocuments.load(pdf)) {
			assertEquals(List.of("Page 1.", "", "Page 3."), PdfPageText.read(document, 10, Long.MAX_VALUE));
			assertEquals(List.of("Page 1.", ""), PdfPageText.read(document, 2, Long.MAX_VALUE));
		}
	}

	/** The page marker names the page and the page count. */
	public void testPageMarker() {
		assertEquals("--- Page 3 of 60 ---", PdfPageText.pageMarker(3, 60));
	}

	private static String textOf(byte[] pdf) throws Exception {
		try (PDDocument document = PdfDocuments.load(pdf)) {
			return PdfPageText.read(document, 1, Long.MAX_VALUE).get(0);
		}
	}

	/** Where each of the given values starts in the line, searched for one after the other. */
	private static int[] offsets(String line, String[] values) {
		int[] result = new int[values.length];
		int from = 0;
		for (int i = 0; i < values.length; i++) {
			int at = line.indexOf(values[i], from);
			assertTrue("'" + values[i] + "' in '" + line + "'", at >= 0);
			result[i] = at;
			from = at + values[i].length();
		}
		return result;
	}
}
