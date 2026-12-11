/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import com.top_logic.basic.io.binary.BinaryData;

/**
 * What a write of the source of a {@link com.top_logic.ai.core.execution.model.GeneratedDocument}
 * stores.
 *
 * @param source
 *        The new source, never <code>null</code>.
 * @param file
 *        The file made of it, <code>null</code> for a kind whose files are exports made on demand.
 *
 * @see GeneratedDocuments#prepare(com.top_logic.model.TLClassifier, String)
 */
public record DocumentContent(String source, BinaryData file) {

	/**
	 * The content of a text document, which stores no file.
	 */
	public static DocumentContent text(String source) {
		return new DocumentContent(source == null ? "" : source, null);
	}

}
