/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;


/**
 * {@link BinaryOperation} computing the boolean and operation.
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record And(SearchExpression left, SearchExpression right)
		implements BinaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return Boolean.valueOf(SearchExpression.evalCondition(left(), definitions, args)
			&& SearchExpression.evalCondition(right(), definitions, args));
	}

	@Override
	public And withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new And(newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
