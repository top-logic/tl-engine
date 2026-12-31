/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * The properties of a call of a TL-Script function that depend on the arguments of the call.
 *
 * @see CallDependent
 */
public interface CallProperties {

	/**
	 * Checks the argument expressions of a call when the script is compiled.
	 *
	 * @param call
	 *        The source of the call for error messages, <code>null</code> if there is none.
	 * @param arguments
	 *        The arguments, for a function without variable argument list with the defaults of omitted
	 *        optional arguments.
	 * @throws ConfigurationException
	 *         If the call is invalid.
	 */
	default void check(Expr call, SearchExpression[] arguments) throws ConfigurationException {
		// Nothing to check in general.
	}

	/**
	 * Whether a call with the given argument expressions is free of side effects.
	 *
	 * <p>
	 * Only asked, if the method is annotated with {@link SideEffectFree}. A call that is not free of side
	 * effects has the effect {@link SideEffect#OUTSIDE}.
	 * </p>
	 */
	default boolean isSideEffectFree(SearchExpression[] arguments) {
		return true;
	}

	/**
	 * Whether a call with the given argument values can be replaced by its result when the script is
	 * compiled.
	 *
	 * <p>
	 * The answer is used instead of {@link SideEffectFree#canEvaluateAtCompileTime()}, also for a method
	 * with a {@link UsesSecurity} parameter. For arguments accepted here, the method must neither use its
	 * {@link EvalContext} nor deliver a result depending on the current user. A function
	 * {@link RequiresOperation requiring an operation} is not evaluated in any case.
	 * </p>
	 */
	boolean canEvaluateAtCompileTime(Object[] arguments);

	/**
	 * Computes the result of a call from the expressions of its arguments, if this is cheaper than
	 * evaluating them, e.g. with a single database query.
	 *
	 * @return The result a call with the values of the arguments would have, <code>null</code> if the
	 *         arguments must be evaluated.
	 */
	default Computed compute(SearchExpression[] arguments, EvalContext definitions) {
		return null;
	}

	/**
	 * Result of {@link CallProperties#compute(SearchExpression[], EvalContext)}.
	 *
	 * @param value
	 *        The result of the call, may be <code>null</code>.
	 */
	record Computed(Object value) {
		// Pure value.
	}

	/**
	 * {@link CallProperties} of a function with {@link UsesSecurity} parameter that is evaluated at compile
	 * time for all arguments.
	 */
	class Constant implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return true;
		}
	}

	/**
	 * {@link CallProperties} of a function whose result for <code>null</code> as first argument depends on
	 * nothing else.
	 */
	class ConstantForNull implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return arguments[0] == null;
		}
	}

}
