/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.util.Collection;

import com.top_logic.layout.provider.MetaLabelProvider;

/**
 * Conversions of values computed by a TL-Script that need no script engine.
 */
public final class ScriptValues {

	private ScriptValues() {
		// Utility class.
	}

	/**
	 * Converts the given script value to a {@link String}.
	 *
	 * <p>
	 * A collection with a single element stands for its element, an empty collection for
	 * <code>null</code>. A number is formatted independently of the locale of the user, without
	 * fraction digits, if it is integral. A boolean and a text is taken literally. Any other value
	 * is converted to its label, see {@link MetaLabelProvider}.
	 * </p>
	 *
	 * @param value
	 *        The script value, may be <code>null</code>.
	 * @param defaultValue
	 *        The result for <code>null</code>.
	 * @return The text the given value stands for.
	 */
	public static String asString(Object value, String defaultValue) {
		if (value instanceof Collection<?> collectionValue) {
			switch (collectionValue.size()) {
				case 0:
					return defaultValue;
				case 1:
					value = collectionValue.iterator().next();
					break;
			}
		}
		if (value == null) {
			return defaultValue;
		}
		if (value instanceof Number number) {
			/* Do not use MetaLabelProvider for numbers, because the result depends on the locale of
			 * the user. */
			double x = number.doubleValue();
			if (Math.floor(x) == x) {
				// Do not insist in marking numbers as floating point values. In TL-Script, all
				// numbers are treated as Double internally.
				return Long.toString((long) x);
			}
			return value.toString();
		}
		if (value instanceof Boolean || value instanceof CharSequence) {
			return value.toString();
		}
		return MetaLabelProvider.INSTANCE.getLabel(value);
	}

}
