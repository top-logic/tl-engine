/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Extracts the text layer of a PDF page by page, keeping the columns of its lines.
 *
 * <p>
 * A plain text extraction joins the cells of a table row with single spaces, so that the values of
 * one column start at a different place in every line and the table can no longer be read. Here, a
 * piece of text that stands apart from the text before it in its line - farther than a word space -
 * is indented to the column its position on the page gives it: the page is divided into columns of
 * the average width of its characters, counted from its leftmost text. Values that start at the same
 * position on the page therefore start at the same character offset in their lines. Text that runs
 * on within a line, such as the words of a paragraph, keeps its single spaces.
 * </p>
 *
 * <p>
 * Only the text layer is read: a scanned page without one gives no text.
 * </p>
 */
public final class PdfPageText {

	/**
	 * How far, in average character widths, a piece of text must stand apart from the text before it
	 * in its line to be placed at its column rather than after a single space.
	 */
	private static final float COLUMN_GAP = 2f;

	/** The fewest spaces between a piece of text placed at its column and the text before it. */
	private static final int MIN_COLUMN_SPACES = 2;

	private PdfPageText() {
		// Static utility.
	}

	/**
	 * The line that starts the text of a page, e.g. {@code --- Page 3 of 60 ---}.
	 *
	 * @param page
	 *        The number of the page, counted from 1.
	 * @param pageCount
	 *        The number of pages of the document.
	 */
	public static String pageMarker(int page, int pageCount) {
		return "--- Page " + page + " of " + pageCount + " ---";
	}

	/**
	 * The text of the pages of a document, in one pass over its pages.
	 *
	 * <p>
	 * Extraction stops after {@code maxPages} pages, or after the page at which the text of all pages
	 * read so far reached {@code maxChars} characters.
	 * </p>
	 *
	 * @param document
	 *        The document to read.
	 * @param maxPages
	 *        The most pages to read.
	 * @param maxChars
	 *        The number of characters after which no further page is read.
	 * @return The text of each page read, the first page first; the empty string for a page without
	 *         text. Each text is stripped of leading and trailing white space.
	 * @throws IOException
	 *         When the content of a page cannot be parsed.
	 */
	public static List<String> read(PDDocument document, int maxPages, long maxChars) throws IOException {
		int pageCount = document.getNumberOfPages();
		LayoutStripper stripper = new LayoutStripper(maxChars);
		stripper.setSortByPosition(true);
		stripper.setEndPage(Math.min(pageCount, maxPages));
		stripper.writeText(document, stripper.output());
		return stripper.finish(pageCount);
	}

	/**
	 * A text stripper that collects the text page by page and places the pieces of a line at their
	 * columns.
	 *
	 * <p>
	 * One pass: a stripper asked for one page at a time walks the page tree from the start for every
	 * page. The stripper writes a page's text to {@link #output()}; {@link #endPage(PDPage)} moves it
	 * to the collected pages. A page without content is never processed, so the pages before a
	 * processed page are added empty when it ends, and the last pages by {@link #finish(int)}.
	 * </p>
	 */
	private static final class LayoutStripper extends PDFTextStripper {

		private final long _maxChars;

		private final StringWriter _output = new StringWriter();

		private final List<String> _pages = new ArrayList<>();

		private long _chars;

		/** The x position of the leftmost character of the current page, the start of column 0. */
		private float _left;

		/** The average width of a character of the current page, the width of one column. */
		private float _columnWidth;

		/** Whether nothing has been written to the current line yet. */
		private boolean _lineStart;

		/** The column the next character written to the current line has. */
		private int _column;

		/** Where the text written last to the current line ends on the page. */
		private float _lastEnd;

		/** Whether the text written last to the current line ends with white space. */
		private boolean _lastWasSpace;

		/** Whether the stripper asked for a word separator since the text written last. */
		private boolean _pendingSpace;

		LayoutStripper(long maxChars) {
			_maxChars = maxChars;
		}

		/** Where the stripper writes the text of the page it processes. */
		StringWriter output() {
			return _output;
		}

		@Override
		protected void writePage() throws IOException {
			measure(getCharactersByArticle());
			startLine();
			super.writePage();
		}

		private void measure(List<List<TextPosition>> articles) {
			float left = Float.MAX_VALUE;
			double width = 0;
			int chars = 0;
			for (List<TextPosition> article : articles) {
				for (TextPosition position : article) {
					String unicode = position.getUnicode();
					if (unicode == null || unicode.isBlank()) {
						continue;
					}
					left = Math.min(left, position.getXDirAdj());
					width += position.getWidthDirAdj();
					chars += unicode.length();
				}
			}
			_left = chars == 0 ? 0 : left;
			_columnWidth = chars == 0 || width <= 0 ? 1 : (float) (width / chars);
		}

		private void startLine() {
			_lineStart = true;
			_column = 0;
			_lastWasSpace = false;
			_pendingSpace = false;
		}

		@Override
		protected void writeLineSeparator() throws IOException {
			super.writeLineSeparator();
			startLine();
		}

		@Override
		protected void writeWordSeparator() throws IOException {
			// Decided by the position of the next text, see place(float).
			_pendingSpace = true;
		}

		@Override
		protected void writeString(String text, List<TextPosition> positions) throws IOException {
			if (positions.isEmpty()) {
				write(text);
				return;
			}
			if (text.equals(concat(positions))) {
				// The pieces of the word can be placed one by one, so that a far gap within it, after a
				// space character of the content stream, is also placed at its column.
				for (TextPosition position : positions) {
					place(position.getXDirAdj());
					write(position.getVisuallyOrderedUnicode());
					_lastEnd = end(position);
				}
			} else {
				// The text was normalized (ligatures, right-to-left), so it is placed as a whole.
				place(positions.get(0).getXDirAdj());
				write(text);
				_lastEnd = end(positions.get(positions.size() - 1));
			}
		}

		private static String concat(List<TextPosition> positions) {
			StringBuilder result = new StringBuilder();
			for (TextPosition position : positions) {
				result.append(position.getVisuallyOrderedUnicode());
			}
			return result.toString();
		}

		private static float end(TextPosition position) {
			return position.getXDirAdj() + position.getWidthDirAdj();
		}

		/** Writes the spaces that put text starting at {@code x} where it belongs in the line. */
		private void place(float x) throws IOException {
			if (_lineStart) {
				pad(column(x));
			} else if (x - _lastEnd > COLUMN_GAP * _columnWidth) {
				pad(Math.max(_column + (_lastWasSpace ? 1 : MIN_COLUMN_SPACES), column(x)));
			} else if (_pendingSpace && !_lastWasSpace) {
				write(" ");
			}
			_pendingSpace = false;
		}

		private int column(float x) {
			return Math.max(0, Math.round((x - _left) / _columnWidth));
		}

		private void pad(int column) throws IOException {
			if (column > _column) {
				write(" ".repeat(column - _column));
			}
		}

		private void write(String text) throws IOException {
			if (text.isEmpty()) {
				return;
			}
			_output.write(text);
			_column += text.codePointCount(0, text.length());
			_lastWasSpace = Character.isWhitespace(text.charAt(text.length() - 1));
			_lineStart = false;
		}

		@Override
		protected void endPage(PDPage page) throws IOException {
			super.endPage(page);
			int number = getCurrentPageNo();
			addEmptyPagesBefore(number);
			StringBuffer written = _output.getBuffer();
			addPage(written.toString().strip());
			written.setLength(0);
			if (_chars >= _maxChars) {
				// The pages after this one are not processed.
				setEndPage(number);
			}
		}

		/**
		 * Adds the pages without content after the last processed one.
		 *
		 * @return The text of every page read.
		 */
		List<String> finish(int pageCount) {
			int last = Math.min(pageCount, getEndPage());
			addEmptyPagesBefore(last + 1);
			return _pages;
		}

		private void addEmptyPagesBefore(int page) {
			while (_pages.size() < page - 1) {
				addPage("");
			}
		}

		private void addPage(String pageText) {
			_pages.add(pageText);
			_chars += pageText.length();
		}
	}
}
