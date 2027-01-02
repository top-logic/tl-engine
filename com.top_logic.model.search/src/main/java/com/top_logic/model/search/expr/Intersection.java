/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Set;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} representing the intersection of two sets.
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Intersection(SearchExpression left, SearchExpression right)
		implements BinaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> result1 = SearchExpression.asCollection(left().evalWith(definitions, args));
		Collection<?> result2 = SearchExpression.asCollection(right().evalWith(definitions, args));
		@SuppressWarnings({ "unchecked", "rawtypes" })
		Set<?> result = CollectionUtil.intersection((Collection) result1, result2);
		return result;
	}

	@Override
	public Intersection withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new Intersection(newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
