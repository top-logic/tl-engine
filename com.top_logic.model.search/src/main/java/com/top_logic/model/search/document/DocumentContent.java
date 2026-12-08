/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * What a {@link DocumentKind} reads of a document.
 *
 * @param name
 *        The name of the document, its title; an exported file is named after it.
 * @param source
 *        The source, never <code>null</code>.
 * @param file
 *        The file stored with the document, <code>null</code> when there is none, see
 *        {@link DocumentKind#generate(String)}.
 */
public record DocumentContent(String name, String source, BinaryData file) {

	/**
	 * The content of a document without a stored file.
	 */
	public static DocumentContent of(String name, String source) {
		return new DocumentContent(name, source, null);
	}

}
