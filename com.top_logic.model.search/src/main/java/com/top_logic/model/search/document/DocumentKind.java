/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.util.List;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.util.error.TopLogicException;

/**
 * How documents of one kind are written, shown and exported: Markdown, HTML, a file made by a
 * script.
 *
 * <p>
 * A kind reads the content of a document and knows nothing of the object holding it. The source is
 * written by a user or an agent and is therefore untrusted. A text kind runs nothing of it and
 * fetches nothing it refers to; its files are exports made on demand. A kind that
 * {@link #generate(String) generates} a file runs the source once, when it is written, read-only and
 * with the rights of the writer, and the file is stored with the document.
 * </p>
 *
 * @see DocumentKinds
 */
public interface DocumentKind {

	/**
	 * Configuration of a {@link DocumentKind}.
	 */
	interface Config<I extends DocumentKind> extends PolymorphicConfiguration<I> {

		/** @see #getName() */
		String NAME = "name";

		/**
		 * The name of the kind, as a {@link TLDocument} annotation names it.
		 */
		@Name(NAME)
		@Mandatory
		String getName();
	}

	/**
	 * The name of the kind, as a {@link TLDocument} annotation names it.
	 */
	String getName();

	/**
	 * Whether a write of the source stores a file made of it, see {@link #generate(String)}.
	 */
	default boolean storesFile() {
		return false;
	}

	/**
	 * The file a write of the given source stores with the document, <code>null</code> for a kind
	 * whose files are exports made on demand.
	 *
	 * <p>
	 * Called by {@link DocumentType#prepare(DocumentKind, String)} only, for every write of the
	 * source.
	 * </p>
	 *
	 * @param source
	 *        The new source, never <code>null</code>.
	 * @throws TopLogicException
	 *         When no file can be made of the source; the source must then not be stored.
	 */
	default BinaryData generate(String source) {
		return null;
	}

	/**
	 * The formats a document is exported to, the default first.
	 */
	List<DocumentFormat> getFormats(DocumentContent document);

	/**
	 * The document as a complete HTML page, for a frame that runs no script.
	 */
	String view(DocumentContent document);

	/**
	 * The document as a file of the given format.
	 *
	 * @param format
	 *        One of the {@link #getFormats(DocumentContent) formats} of the document.
	 */
	BinaryData export(DocumentContent document, DocumentFormat format);

}
