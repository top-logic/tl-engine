/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;

/**
 * {@link FullTextExtractor} contributing the texts of a {@link ResKey} value in every supported
 * language.
 *
 * <p>
 * A value that is no {@link ResKey} contributes its label.
 * </p>
 *
 * @see FullTextBuBuffer#add(ResKey)
 */
@InApp
@Label("Texts in all languages")
public class ResKeyFullText implements FullTextExtractor {

	/**
	 * Singleton {@link ResKeyFullText} instance.
	 */
	public static final ResKeyFullText INSTANCE = new ResKeyFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof ResKey key) {
			buffer.add(key);
		} else {
			buffer.genericAddLabel(value);
		}
	}

}
