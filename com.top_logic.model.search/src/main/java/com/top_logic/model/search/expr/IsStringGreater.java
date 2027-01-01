/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} representing the "is greater than" comparison of {@link #left()} and
 * {@link #right()}.
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 * @param caseSensitive
 *        Whether the comparison is case sensitive.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record IsStringGreater(SearchExpression left, SearchExpression right, boolean caseSensitive)
		implements StringOperation {

	@Override
	public Boolean evalInternal(String left, String right, boolean caseSensitive) {
		if (caseSensitive) {
			return left.compareTo(right) > 0;
		} else {
			return left.compareToIgnoreCase(right) > 0;
		}
	}

	@Override
	public IsStringGreater withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new IsStringGreater(newLeft, newRight, caseSensitive);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
