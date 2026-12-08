/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;

/**
 * {@link FullTextExtractor} contributing nothing.
 *
 * <p>
 * Annotated at a type, the values of this type are not part of the full text of any object, e.g.
 * for a type whose values are secrets or whose label carries no information.
 * </p>
 */
@InApp
@Label("Nothing")
public class NoFullText implements FullTextExtractor {

	/**
	 * Singleton {@link NoFullText} instance.
	 */
	public static final NoFullText INSTANCE = new NoFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		// Contributes nothing.
	}

}
