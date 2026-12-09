/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.searching;

import com.top_logic.knowledge.searching.FullTextBuBuffer;
import com.top_logic.knowledge.searching.FullTextExtractor;

/**
 * {@link FullTextExtractor} for {@link TestFullTexts} contributing the upper case form of a value.
 */
public class UpperCaseFullText implements FullTextExtractor {

	/**
	 * Singleton {@link UpperCaseFullText} instance.
	 */
	public static final UpperCaseFullText INSTANCE = new UpperCaseFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		buffer.add(value.toString().toUpperCase());
	}

}
