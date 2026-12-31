/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui.tlscript;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredText;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredTextUtil;
import com.top_logic.model.search.expr.config.operations.TextKind;

/**
 * {@link TextKind} of formatted text with images: {@link StructuredText} in a single language and
 * {@link I18NStructuredText} in several languages.
 */
public class StructuredTextKind implements TextKind {

	@Override
	public boolean isText(Object value) {
		return value instanceof StructuredText;
	}

	@Override
	public String getSource(Object text) {
		return ((StructuredText) text).getSourceCode();
	}

	@Override
	public Object translated(Object text, String translation) {
		return new StructuredText(translation, Collections.unmodifiableMap(((StructuredText) text).getImages()));
	}

	@Override
	public Object internationalized(Map<Locale, Object> texts, Map<Locale, String> translations) {
		Map<Locale, StructuredText> content = new HashMap<>();
		texts.forEach((language, text) -> content.put(language, (StructuredText) text));
		I18NStructuredText result = new I18NStructuredText(content);
		for (Entry<Locale, String> translation : translations.entrySet()) {
			result = I18NStructuredTextUtil.updateSourceCode(result, translation.getKey(), translation.getValue());
		}
		return result;
	}

	@Override
	public boolean isLocalizable(Object value) {
		return value instanceof StructuredText || value instanceof I18NStructuredText;
	}

	@Override
	public Object localize(Object value, Locale locale) {
		return value instanceof I18NStructuredText text ? text.localize(locale) : value;
	}

}
