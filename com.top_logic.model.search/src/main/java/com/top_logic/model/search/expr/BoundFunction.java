/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;

/**
 * A function passed as argument to a function implemented in Java, together with the context to
 * evaluate it in.
 *
 * <p>
 * The function can only be called while the call that received it as argument is being evaluated: the
 * {@link EvalContext} belongs to that evaluation. An error in the function and a {@link ReadDenied
 * denied read access} are thrown to the caller as they are.
 * </p>
 */
public final class BoundFunction {

	private final SearchExpression _function;

	private final EvalContext _context;

	private BoundFunction(SearchExpression function, EvalContext context) {
		_function = function;
		_context = context;
	}

	/**
	 * Binds the given function value to the given context.
	 *
	 * @param value
	 *        The value of the argument. A value that is no function, including <code>null</code>, is
	 *        the constant function with this value, see
	 *        {@link SearchExpression#asSearchExpression(Object)}.
	 * @param context
	 *        The context of the call receiving the function.
	 */
	public static BoundFunction bind(Object value, EvalContext context) {
		SearchExpression function =
			value instanceof SearchExpression expression ? expression : SearchExpressionFactory.literal(value);
		return new BoundFunction(function, context);
	}

	/**
	 * The result of the function for the given argument.
	 */
	public Object apply(Object arg) {
		return _function.evalWith(_context, Args.some(SearchExpression.normalizeValue(arg)));
	}

	/**
	 * The result of the function for the given two arguments.
	 */
	public Object apply(Object arg1, Object arg2) {
		return _function.evalWith(_context,
			Args.some(SearchExpression.normalizeValue(arg1), SearchExpression.normalizeValue(arg2)));
	}

	/**
	 * The result of the function for any number of arguments.
	 */
	public Object applyAll(Object... args) {
		return _function.evalWith(_context, Args.some(args));
	}

	/**
	 * Whether the result of the function for the given argument is
	 * {@link SearchExpression#isTrue(Object) equivalent to true}.
	 */
	public boolean test(Object arg) {
		return _function.testWith(_context, Args.some(SearchExpression.normalizeValue(arg)));
	}

}
