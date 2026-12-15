/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

import com.top_logic.ai.core.pdf.PdfDocuments;
import com.top_logic.ai.core.pdf.PdfException;
import com.top_logic.ai.core.pdf.PdfPageText;

/**
 * Extracts the text of a PDF for {@link WebFetchTool}, page by page.
 *
 * <p>
 * Each page starts with a {@link PdfPageText#pageMarker(int, int) marker line}, and the offset of
 * each marker is kept, so that an answer can say which pages a window of the text covers. The text
 * of a page keeps its columns, see {@link PdfPageText}. Only the text layer is read: a scanned PDF
 * without one gives no text, and the tool says so. The file comes from the web, so what one
 * extraction costs is bounded: its pages, its characters and the memory of the parser (see
 * {@link PdfDocuments#load(byte[])}).
 * </p>
 */
final class PdfText {

	private PdfText() {
		// Static utility.
	}

	/**
	 * The most pages of one PDF whose text is extracted.
	 *
	 * <p>
	 * A PDF comes from the web, and its size says little about its work: a file of a few megabytes can
	 * have tens of thousands of pages. Together with the bound on the characters, this bounds what one
	 * fetch costs.
	 * </p>
	 */
	static final int MAX_PAGES = 2_000;

	/**
	 * Extracts the text of a PDF, at most {@link #MAX_PAGES} pages and
	 * {@link FetchedDocuments#MAX_DOCUMENT_CHARS} characters of it.
	 *
	 * @param url
	 *        The address the PDF was read from.
	 * @param body
	 *        The complete file.
	 * @return The document with one page marker per page.
	 * @throws PdfException
	 *         When the file cannot be read as a PDF, needs a password, or holds no text.
	 */
	static FetchedDocument extract(String url, byte[] body) throws PdfException {
		return extract(url, body, MAX_PAGES, FetchedDocuments.MAX_DOCUMENT_CHARS);
	}

	/**
	 * Extracts the text of a PDF in one pass over its pages, up to the given bounds.
	 *
	 * <p>
	 * Extraction stops after {@code maxPages} pages, or after the page at which the text reached
	 * {@code maxChars} characters; the text then ends with a note that says after which page it stops.
	 * Package-visible for testing.
	 * </p>
	 */
	static FetchedDocument extract(String url, byte[] body, int maxPages, int maxChars) throws PdfException {
		try (PDDocument document = PdfDocuments.load(body)) {
			int pageCount = document.getNumberOfPages();
			List<String> pages = PdfPageText.read(document, maxPages, maxChars);
			if (pages.stream().allMatch(String::isEmpty)) {
				throw PdfException.noText(pageCount);
			}
			StringBuilder text = new StringBuilder();
			List<Integer> pageStarts = new ArrayList<>();
			for (int page = 1; page <= pages.size(); page++) {
				if (page > 1) {
					text.append("\n\n");
				}
				pageStarts.add(text.length());
				text.append(PdfPageText.pageMarker(page, pageCount)).append("\n\n");
				text.append(pages.get(page - 1));
			}
			int extracted = pages.size();
			if (extracted < pageCount) {
				text.append("\n\n[The text of this document stops here, after page ").append(extracted)
					.append(" of ").append(pageCount).append(": this application reads at most ")
					.append(maxPages).append(" pages and ").append(maxChars).append(" characters of one PDF.]");
			}
			return new FetchedDocument(url, titleOf(document), text.toString(), List.copyOf(pageStarts),
				List.of(), pageCount);
		} catch (IOException ex) {
			throw PdfException.unreadable(ex);
		}
	}

	private static String titleOf(PDDocument document) {
		PDDocumentInformation info = document.getDocumentInformation();
		String title = info == null ? null : info.getTitle();
		return title == null ? "" : title.strip();
	}
}
