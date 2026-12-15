/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import org.jsoup.Jsoup;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.knowledge.searching.FullTextBuBuffer;
import com.top_logic.knowledge.searching.FullTextExtractor;

/**
 * {@link FullTextExtractor} contributing the text of a {@link StructuredText} value without its
 * markup.
 *
 * <p>
 * A value that is no {@link StructuredText} contributes its label.
 * </p>
 */
@InApp
@Label("Text without markup")
public class HtmlFullText implements FullTextExtractor {

	/**
	 * Singleton {@link HtmlFullText} instance.
	 */
	public static final HtmlFullText INSTANCE = new HtmlFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof StructuredText text) {
			addText(text, buffer);
		} else {
			buffer.genericAddLabel(value);
		}
	}

	/**
	 * Adds the text of the given {@link StructuredText} without its markup to the given buffer.
	 */
	public static void addText(StructuredText text, FullTextBuBuffer buffer) {
		buffer.add(Jsoup.parse(text.getSourceCode()).text());
	}

}
