/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui.i18n;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.knowledge.searching.FullTextBuBuffer;
import com.top_logic.knowledge.searching.FullTextExtractor;
import com.top_logic.layout.wysiwyg.ui.HtmlFullText;
import com.top_logic.layout.wysiwyg.ui.StructuredText;

/**
 * {@link FullTextExtractor} contributing the texts of all languages of an
 * {@link I18NStructuredText} value without their markup.
 *
 * <p>
 * A value that is no {@link I18NStructuredText} contributes its label.
 * </p>
 */
@InApp
@Label("Texts in all languages without markup")
public class I18NHtmlFullText implements FullTextExtractor {

	/**
	 * Singleton {@link I18NHtmlFullText} instance.
	 */
	public static final I18NHtmlFullText INSTANCE = new I18NHtmlFullText();

	@Override
	public void extract(Object value, FullTextBuBuffer buffer) {
		if (value instanceof I18NStructuredText text) {
			for (StructuredText content : text.getEntries().values()) {
				HtmlFullText.addText(content, buffer);
			}
		} else {
			buffer.genericAddLabel(value);
		}
	}

}
