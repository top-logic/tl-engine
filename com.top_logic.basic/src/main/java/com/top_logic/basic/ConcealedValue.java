/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic;

/**
 * A value that never shows its content.
 *
 * <p>
 * The text form of such a value ({@link Object#toString()}) is {@link #CONCEALED_TEXT}, whatever it
 * holds. Only Java code reads its content, through an accessor of the implementing class. Every
 * output that writes values instead of their text form - a JSON serialization, an export of
 * instances - writes {@link #CONCEALED_TEXT} for such a value or leaves it out.
 * </p>
 */
public interface ConcealedValue {

	/**
	 * The text that stands for a {@link ConcealedValue}, whatever it holds.
	 */
	String CONCEALED_TEXT = "***";

	/**
	 * Whether values of the given class are {@link ConcealedValue}s.
	 *
	 * @param valueType
	 *        The class of the values, may be <code>null</code>.
	 */
	static boolean isConcealed(Class<?> valueType) {
		return valueType != null && ConcealedValue.class.isAssignableFrom(valueType);
	}

}
