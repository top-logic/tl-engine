/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link UnaryOperation} representing the {@link Boolean} not operation.
 * 
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Not(SearchExpression argument)
		implements UnaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		boolean value = SearchExpression.evalCondition(argument(), definitions, args);
		return Boolean.valueOf(!value);
	}

	@Override
	public Not withArgument(SearchExpression newArgument) {
		return new Not(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
