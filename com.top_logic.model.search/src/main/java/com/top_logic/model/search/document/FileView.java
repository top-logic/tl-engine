/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * How a stored file of one format is shown, e.g. a presentation as the pictures of its slides.
 *
 * <p>
 * A module that can read a format contributes a view of it to {@link DocumentKinds}. A file of a
 * format without a view is shown as a card naming it, see {@link ScriptKind}.
 * </p>
 */
public interface FileView {

	/**
	 * Configuration of a {@link FileView}.
	 */
	interface Config<I extends FileView> extends PolymorphicConfiguration<I> {

		/** @see #getFormat() */
		String FORMAT = "format";

		/**
		 * The name of the format the view shows, the extension of its files without the dot, e.g.
		 * <code>pptx</code>.
		 */
		@Name(FORMAT)
		@Mandatory
		String getFormat();
	}

	/**
	 * The file as a complete HTML page, for a frame that runs no script.
	 *
	 * @param name
	 *        The name of the document, the title of the page.
	 * @param file
	 *        The file.
	 */
	String view(String name, BinaryData file);

	/**
	 * A short text about the content of the file, for a reader who does not see it, e.g. the titles
	 * of the slides of a presentation.
	 *
	 * @param file
	 *        The file.
	 * @return The text, <code>null</code> when there is nothing to say beyond the name, format and
	 *         size of the file.
	 */
	default String describe(BinaryData file) {
		return null;
	}

}
