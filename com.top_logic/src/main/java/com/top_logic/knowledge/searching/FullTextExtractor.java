/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import com.top_logic.model.annotate.TLFullText;

/**
 * Algorithm computing the full-text representation of an attribute value.
 *
 * <p>
 * An extractor is chosen by the {@link TLFullText} annotation of an attribute or of the type of
 * its values. For a multi-valued attribute, it is called once for each element of the value.
 * </p>
 *
 * @see FullTexts#generateFullText(com.top_logic.model.TLObject, FullTextBuBuffer)
 */
public interface FullTextExtractor {

	/**
	 * Adds the text of the given value to the given buffer.
	 *
	 * @param value
	 *        A single value of an attribute, never <code>null</code>.
	 * @param buffer
	 *        The {@link FullTextBuBuffer} to add the text to.
	 */
	void extract(Object value, FullTextBuBuffer buffer);

}
