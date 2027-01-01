/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

/**
 * Shared {@link Double} values for small integers.
 * 
 * @see SearchExpression#toNumber(long)
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
final class SmallNumbers {

	private static final int MIN = -128;

	private static final int MAX = 127;

	private static final Double[] CACHE = new Double[MAX - MIN + 1];

	static {
		for (int number = MIN; number <= MAX; number++) {
			CACHE[number - MIN] = Double.valueOf(number);
		}
	}

	private SmallNumbers() {
		// Static methods only.
	}

	/**
	 * The given number as {@link Double}.
	 */
	static Double toDouble(long value) {
		return value >= MIN && value <= MAX ? CACHE[(int) value - MIN] : Double.valueOf(value);
	}

}
