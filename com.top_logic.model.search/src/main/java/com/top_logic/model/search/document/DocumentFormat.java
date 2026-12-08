/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.util.ResKey;

/**
 * A file format a {@link DocumentKind} exports a document to.
 *
 * @param name
 *        The name a script uses for the format, also the extension of an exported file without its
 *        dot, e.g. <code>pdf</code>.
 * @param contentType
 *        The content type of an exported file.
 * @param label
 *        What the user is offered, e.g. "PDF".
 */
public record DocumentFormat(String name, String contentType, ResKey label) {

	/** A Markdown text, as written. */
	public static final DocumentFormat MARKDOWN =
		new DocumentFormat("md", "text/markdown", I18NConstants.FORMAT_MARKDOWN);

	/** A complete HTML document. */
	public static final DocumentFormat HTML = new DocumentFormat("html", "text/html", I18NConstants.FORMAT_HTML);

	/** A printable A4 PDF document. */
	public static final DocumentFormat PDF = new DocumentFormat("pdf", "application/pdf", I18NConstants.FORMAT_PDF);

	/**
	 * The extension of an exported file, with its dot.
	 */
	public String extension() {
		return "." + name;
	}

}
