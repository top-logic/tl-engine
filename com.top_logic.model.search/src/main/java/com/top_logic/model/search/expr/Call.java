/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * Invocation of a function expression passing an argument.
 * 
 * @param function
 *        The function expression that is invoked.
 * @param argument
 *        The argument that is passed to the {@link #function()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Call(SearchExpression function, SearchExpression argument)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object funResult = function().eval(definitions);
		if (!(funResult instanceof SearchExpression)) {
			// A plain value is interpreted as "constant function" returning this value.
			return funResult;
		}
		SearchExpression fun = (SearchExpression) funResult;
		Object argument = argument().evalWith(definitions, Args.none());
		return fun.evalWith(definitions, Args.cons(argument, args));
	}

	@Override
	public Call mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newFunction = mapping.apply(function);
		SearchExpression newArgument = mapping.apply(argument);
		return newFunction == function && newArgument == argument ? this
			: new Call(newFunction, newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
