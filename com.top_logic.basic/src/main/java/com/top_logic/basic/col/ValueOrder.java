/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.col;

import java.util.ServiceLoader;

/**
 * Order of values that are not {@link Comparable} themselves, but have an order defined in a
 * higher layer.
 *
 * <p>
 * The generic value comparator {@link ComparableComparator} consults every {@link ValueOrder}
 * registered through the {@link ServiceLoader} mechanism (a file
 * <code>META-INF/services/com.top_logic.basic.col.ValueOrder</code> naming the implementation
 * class) before it falls back to the {@link Comparable natural order}.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface ValueOrder {

	/**
	 * Whether this order decides about the given value.
	 *
	 * @param value
	 *        A value, not <code>null</code>.
	 */
	boolean appliesTo(Object value);

	/**
	 * Compares two values this order {@link #appliesTo(Object) applies to}.
	 *
	 * @return A negative number, zero, or a positive number, if the first value is ordered before,
	 *         equal to, or after the second value.
	 *
	 * @see java.util.Comparator#compare(Object, Object)
	 */
	int compareValues(Object value1, Object value2);

}
