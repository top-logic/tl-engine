/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

import java.io.IOException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;

/**
 * Recognizes and opens PDF files whose origin is not trusted.
 *
 * <p>
 * A PDF comes from the web or from a user, and its size says little about its work: compressed
 * streams can expand far beyond the size of the file. The parser therefore keeps decoded streams in
 * a bounded amount of memory and temporary file space; a PDF that needs more is not read.
 * </p>
 */
public final class PdfDocuments {

	/** The first bytes of every PDF file. */
	private static final byte[] MAGIC = { '%', 'P', 'D', 'F', '-' };

	/** The media type of a PDF. */
	public static final String MEDIA_TYPE = "application/pdf";

	/** The media type some servers send for a PDF instead of {@link #MEDIA_TYPE}. */
	private static final String MEDIA_TYPE_X = "application/x-pdf";

	/** The memory the parser keeps decoded streams in before it moves them to a temporary file. */
	private static final long MAX_MAIN_MEMORY = 16L * 1024 * 1024;

	/**
	 * The most memory and temporary file space the parser uses for decoded streams together; a PDF
	 * that needs more is not read.
	 */
	private static final long MAX_STORAGE = 256L * 1024 * 1024;

	private PdfDocuments() {
		// Static utility.
	}

	/**
	 * Whether a body with the given content type and first bytes is a PDF.
	 *
	 * <p>
	 * A server that does not know the type sends {@code application/octet-stream} or nothing, so
	 * then the first bytes decide.
	 * </p>
	 *
	 * @param contentType
	 *        The lower-case content type, or the empty string when none is known.
	 * @param body
	 *        The file, or at least its first bytes.
	 */
	public static boolean isPdf(String contentType, byte[] body) {
		if (contentType.contains(MEDIA_TYPE) || contentType.contains(MEDIA_TYPE_X)) {
			return true;
		}
		boolean unknownType = contentType.isEmpty() || contentType.contains("octet-stream");
		return unknownType && startsWithMagic(body);
	}

	private static boolean startsWithMagic(byte[] body) {
		if (body.length < MAGIC.length) {
			return false;
		}
		for (int i = 0; i < MAGIC.length; i++) {
			if (body[i] != MAGIC[i]) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Opens a complete PDF file within the parser's memory bounds.
	 *
	 * @param body
	 *        The complete file.
	 * @return The document; the caller closes it.
	 * @throws PdfException
	 *         When the file needs a password or cannot be parsed as a PDF.
	 */
	public static PDDocument load(byte[] body) throws PdfException {
		try {
			return Loader.loadPDF(body, "", null, null,
				MemoryUsageSetting.setupMixed(MAX_MAIN_MEMORY, MAX_STORAGE).streamCache);
		} catch (InvalidPasswordException ex) {
			throw PdfException.needsPassword();
		} catch (IOException ex) {
			throw PdfException.unreadable(ex);
		}
	}
}
