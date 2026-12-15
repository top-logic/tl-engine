/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;

/**
 * {@link ValueConverter} converting a script value to the CSS class it denotes.
 *
 * <p>
 * A <code>null</code> or empty value denotes no CSS class (<code>null</code>). The members of a
 * {@link Collection} are converted separately and joined by a space. Every other value is used as
 * text, which may contain several classes separated by white space.
 * </p>
 *
 * @see ScriptConversion
 * @see CssClassProvider#getCssClass(com.top_logic.model.TLObject,
 *      com.top_logic.model.TLStructuredTypePart, Object)
 */
public final class ToCssClass implements ValueConverter {

	/** Singleton {@link ToCssClass} instance. */
	public static final ToCssClass INSTANCE = new ToCssClass();

	private ToCssClass() {
		// Singleton constructor.
	}

	@Override
	public String fromScript(Object scriptValue) {
		return toCssClass(scriptValue);
	}

	/**
	 * Converts the result of a CSS class function to the CSS class it denotes.
	 *
	 * @param result
	 *        The function result.
	 * @return <code>null</code> for a <code>null</code> or empty result, the space-separated classes
	 *         of the members of a {@link Collection}, the text of any other value.
	 */
	public static String toCssClass(Object result) {
		if (StringServices.isEmpty(result)) {
			return null;
		}
		if (result instanceof Collection<?> collection) {
			return collection.stream()
				.map(ToCssClass::toCssClass)
				.filter(Objects::nonNull)
				.collect(Collectors.joining(" "));
		}
		return result.toString();
	}

}
