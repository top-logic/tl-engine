/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link BinaryOperation} testing, whether {@link #left()} and {@link #right()} have a
 * non-empty intersection.
 * 
 * <p>
 * Both operands {@link #left()} and {@link #right()} are expected to be of collection type.
 * The result is {@link Boolean}.
 * </p>
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record ContainsSome(SearchExpression left, SearchExpression right)
		implements BinaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> set = SearchExpression.asCollection(left().evalWith(definitions, args));
		Collection<?> test = SearchExpression.asCollection(right().evalWith(definitions, args));
		for (Object element : test) {
			if (set.contains(element)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public ContainsSome withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new ContainsSome(newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
