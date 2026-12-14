/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Generates the PDFs the tests read, so that no test needs a file or the network.
 */
public final class FixturePdf {

	/** The x position of the left margin of the generated text. */
	private static final float LEFT = 40;

	/** The y position of the first line of the generated text. */
	private static final float TOP = 760;

	/** The distance between two lines of the generated text. */
	private static final float LEADING = 12;

	/** The size of the font of the generated text. */
	private static final float FONT_SIZE = 10;

	private FixturePdf() {
		// Static utility.
	}

	/** The text of one page of a generated PDF. */
	public interface PageText {

		/** The text of page {@code page}, counted from 1; empty for a page without text. */
		String of(int page);
	}

	/**
	 * A PDF of {@code pages} letter-size pages, each holding the text {@code text} gives for it, in
	 * lines of at most 95 characters - at most about 5,500 characters a page.
	 */
	public static byte[] of(int pages, PageText text) throws IOException {
		try (PDDocument document = new PDDocument()) {
			for (int page = 1; page <= pages; page++) {
				PDPage pdPage = new PDPage();
				document.addPage(pdPage);
				String content = text.of(page);
				if (content.isEmpty()) {
					continue;
				}
				try (PDPageContentStream stream = new PDPageContentStream(document, pdPage)) {
					stream.beginText();
					stream.setFont(font(), FONT_SIZE);
					stream.setLeading(LEADING);
					stream.newLineAtOffset(LEFT, TOP);
					for (String line : lines(content, 95)) {
						stream.showText(line);
						stream.newLine();
					}
					stream.endText();
				}
			}
			return save(document);
		}
	}

	/**
	 * A one-page letter-size PDF with a table: each row is a line, and the cell of column
	 * {@code c} starts at the x position {@code columnX[c]}.
	 */
	public static byte[] table(float[] columnX, String[][] rows) throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage();
			document.addPage(page);
			try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
				for (int row = 0; row < rows.length; row++) {
					for (int column = 0; column < rows[row].length; column++) {
						stream.beginText();
						stream.setFont(font(), FONT_SIZE);
						stream.newLineAtOffset(columnX[column], TOP - row * LEADING);
						stream.showText(rows[row][column]);
						stream.endText();
					}
				}
			}
			return save(document);
		}
	}

	/**
	 * A PDF of one page of the given size, in points, that holds no text, only a filled rectangle - as
	 * a scanned page looks to a text extraction.
	 */
	public static byte[] drawing(PDRectangle size) throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage(size);
			document.addPage(page);
			try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
				stream.addRect(50, 50, 200, 100);
				stream.fill();
			}
			return save(document);
		}
	}

	/** A PDF with the given text that cannot be opened without the given password. */
	public static byte[] encrypted(String text, String password) throws IOException {
		try (PDDocument document = org.apache.pdfbox.Loader.loadPDF(of(1, page -> text))) {
			StandardProtectionPolicy policy = new StandardProtectionPolicy(password, password, new AccessPermission());
			policy.setEncryptionKeyLength(128);
			document.protect(policy);
			return save(document);
		}
	}

	private static PDType1Font font() {
		return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
	}

	private static byte[] save(PDDocument document) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		document.save(out);
		return out.toByteArray();
	}

	/** Breaks {@code text} into lines of at most {@code width} characters, at spaces. */
	private static List<String> lines(String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			if (line.length() + word.length() + 1 > width) {
				lines.add(line.toString());
				line.setLength(0);
			}
			if (line.length() > 0) {
				line.append(' ');
			}
			line.append(word);
		}
		lines.add(line.toString());
		return lines;
	}
}
