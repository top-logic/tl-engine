/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.pdf;

/**
 * A PDF that cannot be read.
 *
 * <p>
 * The message is an English sentence fragment for a model that says why, e.g. "it needs a
 * password"; the caller puts it into its own sentence.
 * </p>
 */
public final class PdfException extends Exception {

	/** Why a PDF cannot be read. */
	public enum Reason {

		/** The file is encrypted and cannot be opened without a password. */
		NEEDS_PASSWORD,

		/** The file is not a PDF, is broken, or needs more memory than the parser may use. */
		UNREADABLE,

		/** The file has pages but no text layer, so its text cannot be extracted. */
		NO_TEXT;
	}

	private final Reason _reason;

	private PdfException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		_reason = reason;
	}

	/** A PDF that needs a password. */
	public static PdfException needsPassword() {
		return new PdfException(Reason.NEEDS_PASSWORD, "it needs a password", null);
	}

	/** A file that cannot be parsed as a PDF. */
	public static PdfException unreadable(Exception cause) {
		return new PdfException(Reason.UNREADABLE, "it is not a readable PDF (" + cause.getMessage() + ")", cause);
	}

	/** A file that can be parsed as a PDF but has the given problem. */
	public static PdfException unreadable(String problem) {
		return new PdfException(Reason.UNREADABLE, problem, null);
	}

	/** A PDF of the given number of pages without a text layer. */
	public static PdfException noText(int pageCount) {
		return new PdfException(Reason.NO_TEXT,
			"it has " + pageCount + " pages but no text layer (probably scanned images)", null);
	}

	/** Why the PDF cannot be read. */
	public Reason reason() {
		return _reason;
	}
}
