/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import com.top_logic.model.TLPrimitive;

/**
 * Rule of a {@link ConvertPropertyValuesProcessor} that maps a value of a property to a value of
 * another property with a different data type.
 *
 * @see DefaultPropertyValueConversion
 */
public interface PropertyValueConversion {

	/**
	 * Converts a single value.
	 *
	 * <p>
	 * The elements of a property with multiple values are converted one by one.
	 * </p>
	 *
	 * @param sourceType
	 *        The data type of the given value.
	 * @param targetType
	 *        The data type of the result.
	 * @param value
	 *        The application value of the converted property, never <code>null</code>.
	 * @return The application value of the target property, <code>null</code> to store no value.
	 * @throws RuntimeException
	 *         If the value cannot be converted. The migration fails with the message of the exception
	 *         as reason.
	 */
	Object convert(TLPrimitive sourceType, TLPrimitive targetType, Object value);

}
