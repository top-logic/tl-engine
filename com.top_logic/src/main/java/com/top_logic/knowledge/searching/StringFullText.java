/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
/**
 * {@link FullTextExtractor} contributing a character value as it is.
 *
 * <p>
 * A value that is no {@link CharSequence} contributes its label.
 * </p>
 */
@InApp
@Label("Text as entered")
public class StringFullText implements FullTextExtractor {

	/**
	 * Singleton {@link StringFullText} instance.
	 */
	public static final StringFullText INSTANCE = new StringFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof CharSequence text) {
			buffer.add(text);
		} else {
			buffer.genericAddLabel(value);
		}
	}

}
