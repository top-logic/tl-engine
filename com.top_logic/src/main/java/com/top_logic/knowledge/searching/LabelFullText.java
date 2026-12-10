/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.layout.provider.MetaLabelProvider;

/**
 * {@link FullTextExtractor} contributing the label of a value.
 *
 * <p>
 * This is the extractor of an attribute without {@link com.top_logic.model.annotate.TLFullText}
 * annotation, neither at the attribute nor at its type.
 * </p>
 *
 * @see MetaLabelProvider
 */
@InApp
@Label("Label")
public class LabelFullText implements FullTextExtractor {

	/**
	 * Singleton {@link LabelFullText} instance.
	 */
	public static final LabelFullText INSTANCE = new LabelFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		buffer.genericAddLabel(value);
	}

}
