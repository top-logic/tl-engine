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
 * {@link BinaryOperation} testing, whether {@link #right()} is an element of the collection
 * {@link #left()}.
 * 
 * <p>
 * The operand {@link #left()} is expected to be of collection type. The operand
 * {@link #right()} is of the collection contents type. The result is {@link Boolean}.
 * </p>
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record ContainsElement(SearchExpression left, SearchExpression right)
		implements BinaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> set = SearchExpression.asCollection(left().evalWith(definitions, args));
		Object element = right().evalWith(definitions, args);
		return set.contains(element);
	}

	@Override
	public ContainsElement withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new ContainsElement(newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
