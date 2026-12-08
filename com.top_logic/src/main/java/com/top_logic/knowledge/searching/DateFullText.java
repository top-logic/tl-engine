/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.util.Date;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;

/**
 * {@link FullTextExtractor} contributing the date of a {@link Date} value in the date format of
 * every supported language.
 *
 * <p>
 * A value that is no {@link Date} contributes its label.
 * </p>
 *
 * @see FullTextBuBuffer#add(Date)
 */
@InApp
@Label("Date in all languages")
public class DateFullText implements FullTextExtractor {

	/**
	 * Singleton {@link DateFullText} instance.
	 */
	public static final DateFullText INSTANCE = new DateFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof Date date) {
			buffer.add(date);
		} else {
			buffer.genericAddLabel(value);
		}
	}

}
