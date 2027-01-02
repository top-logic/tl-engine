/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * Value of a {@link Lambda} that was evaluated without arguments.
 * 
 * <p>
 * The value keeps the variables in scope at the place where the function is written, so that it can be
 * applied everywhere.
 * </p>
 * 
 * <p>
 * Two values are equal only if they are the same object: the same function evaluated twice may see
 * different variables.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class FunctionValue implements SearchExpression {

	private final Lambda _function;

	private final EvalContext _scope;

	/**
	 * Creates a {@link FunctionValue}.
	 * 
	 * @param function
	 *        See {@link #getFunction()}.
	 * @param scope
	 *        The variables in scope at the place of the function. The context must no longer change.
	 */
	FunctionValue(Lambda function, EvalContext scope) {
		_function = function;
		_scope = scope;
	}

	/**
	 * The function as written in the script.
	 */
	public Lambda getFunction() {
		return _function;
	}

	@Override
	public FunctionValue mapParts(UnaryOperator<SearchExpression> mapping) {
		Lambda function = (Lambda) mapping.apply(_function);
		return function == _function ? this : new FunctionValue(function, _scope);
	}

	@Override
	public SearchExpression evalFunction(EvalContext definitions) {
		return this;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		if (!args.hasValue()) {
			return this;
		}
		return _function.body().evalWith(bodyContext(args), args.next());
	}

	@Override
	public boolean testWith(EvalContext context, Args args) {
		if (!args.hasValue()) {
			return SearchExpression.super.testWith(context, args);
		}
		context.enterNested();
		try {
			return SearchExpression.evalCondition(_function.body(), bodyContext(args), args.next());
		} finally {
			context.leaveNested();
		}
	}

	private EvalContext bodyContext(Args args) {
		// Copy to avoid race conditions.
		EvalContext result = _scope.snapshot();
		result.defineVar(_function.key(), args.value());
		return result;
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
