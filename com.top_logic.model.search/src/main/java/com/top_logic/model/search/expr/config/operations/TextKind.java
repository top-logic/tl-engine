/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.Locale;
import java.util.Map;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * A kind of text the TL-Script functions {@link TranslationFunctions#translate},
 * {@link TranslationFunctions#internationalize} and {@link TranslationFunctions#localize} can process besides
 * plain text.
 *
 * <p>
 * A module defining its own representation of texts registers an implementation in
 * {@link SearchBuilder.Config#getTextKinds()}. The functions decide which translations are required, the
 * {@link TextKind} only converts between its texts and their source.
 * </p>
 */
public interface TextKind {

	/**
	 * Whether the given value is a text of this kind in a single language.
	 */
	boolean isText(Object value);

	/**
	 * The source of a {@link #isText(Object) text} that is passed to the translator.
	 */
	String getSource(Object text);

	/**
	 * Creates the translation of a {@link #isText(Object) text}.
	 *
	 * @param text
	 *        The original text.
	 * @param translation
	 *        The translated {@link #getSource(Object) source}.
	 */
	Object translated(Object text, String translation);

	/**
	 * Creates an internationalized text, the counterpart of a {@link ResKey} for plain text.
	 *
	 * @param texts
	 *        The given {@link #isText(Object) texts} by their language.
	 * @param translations
	 *        The translated {@link #getSource(Object) sources} for further languages.
	 */
	Object internationalized(Map<Locale, Object> texts, Map<Locale, String> translations);

	/**
	 * Whether the given value can be passed to {@link #localize(Object, Locale)}.
	 */
	boolean isLocalizable(Object value);

	/**
	 * The text in the given language.
	 *
	 * @param value
	 *        A text of this kind in a single language, or an
	 *        {@link #internationalized(Map, Map) internationalized} one.
	 * @param locale
	 *        The requested language.
	 */
	Object localize(Object value, Locale locale);

}
