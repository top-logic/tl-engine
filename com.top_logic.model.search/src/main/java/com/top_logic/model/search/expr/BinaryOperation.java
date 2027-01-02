/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

/**
 * {@link SearchExpression} representing an operation with two operands.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface BinaryOperation extends SearchExpression {

	/**
	 * The left operand of this {@link BinaryOperation}.
	 */
	SearchExpression left();

	/**
	 * The right operand of this {@link BinaryOperation}.
	 */
	SearchExpression right();

	/**
	 * An operation of the same kind with the given operands.
	 */
	BinaryOperation withOperands(SearchExpression newLeft, SearchExpression newRight);

	@Override
	default BinaryOperation mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newLeft = mapping.apply(left());
		SearchExpression newRight = mapping.apply(right());
		return newLeft == left() && newRight == right() ? this : withOperands(newLeft, newRight);
	}

}
