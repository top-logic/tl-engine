/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.io.Reader;
import java.util.Date;

import com.top_logic.basic.util.ResKey;

/**
 * Builder for the full-text representation of an object.
 *
 * @see FullTexts#generateFullText(com.top_logic.model.TLObject, FullTextBuBuffer)
 * @see FullTextExtractor
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface FullTextBuBuffer {

	/**
	 * Adds the given value to this full-text representation.
	 */
	void add(CharSequence text);

	/**
	 * Adds the given date in the date format of every supported language to this full-text
	 * representation.
	 */
	void add(Date value);

	/**
	 * Adds the texts of the given key in every supported language to this full-text
	 * representation.
	 */
	void add(ResKey key);

	/**
	 * Adds the contents of the given {@link Reader} to this full-text representation.
	 */
	void add(Reader reader);

	/**
	 * Adds the label of the given value to this full-text representation.
	 *
	 * <p>
	 * A number is added without grouping, exponent and trailing zeros of its fraction, and in
	 * the number format of every supported language.
	 * </p>
	 */
	void genericAddLabel(Object value);

}
