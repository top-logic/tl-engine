/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.HashMap;
import java.util.Map;

/**
 * An expression with the values of the variables it uses.
 *
 * <p>
 * This is used to analyze what a function does with its arguments, without evaluating it.
 * </p>
 *
 * @param expr
 *        The expression, <code>null</code> for an {@link #object() object}.
 * @param variables
 *        The values of the variables, indexed by {@link Lambda#getKey()}. The value of an unknown
 *        variable is missing.
 */
record BoundExpression(SearchExpression expr, Map<Object, BoundExpression> variables) {

	/**
	 * Placeholder for a value that is only known during the evaluation, e.g. the argument of an analyzed
	 * function.
	 */
	static BoundExpression object() {
		return of(null);
	}

	/** An expression without known variables. */
	static BoundExpression of(SearchExpression expr) {
		return new BoundExpression(expr, Map.of());
	}

	/**
	 * The attribute the given function reads from its argument, <code>null</code>, if the function does
	 * something else.
	 */
	static Access accessOf(SearchExpression function) {
		if (!(function instanceof Lambda lambda)) {
			return null;
		}
		BoundExpression object = object();
		return of(lambda.getBody()).with(lambda, object).accessTo(object);
	}

	/**
	 * Whether the given function computes the size of its argument.
	 */
	static boolean isSize(SearchExpression function) {
		if (!(function instanceof Lambda lambda)) {
			return false;
		}
		BoundExpression object = object();
		BoundExpression value = of(lambda.getBody()).with(lambda, object).reduce();
		return value.expr() instanceof Size size && value.at(size.getArgument()).reduce() == object;
	}

	/** The given part of this expression. */
	BoundExpression at(SearchExpression part) {
		return new BoundExpression(part, variables);
	}

	/** This expression with the parameter of the given function set to the given value. */
	BoundExpression with(Lambda function, BoundExpression value) {
		Map<Object, BoundExpression> extended = new HashMap<>(variables);
		extended.put(function.getKey(), value);
		return new BoundExpression(expr, extended);
	}

	/**
	 * Resolves variables and applies functions.
	 */
	BoundExpression reduce() {
		if (expr instanceof Var variable) {
			BoundExpression value = variables.get(variable.getKey());
			return value == null ? this : value.reduce();
		}
		if (expr instanceof Call call) {
			BoundExpression function = at(call.getFunction()).reduce();
			if (function.expr() instanceof Lambda lambda) {
				return function.at(lambda.getBody()).with(lambda, at(call.getArgument())).reduce();
			}
		}
		return this;
	}

	/**
	 * The access to an attribute of the given {@link #object() object} that computes the value of this
	 * expression, <code>null</code>, if the value is something else.
	 */
	Access accessTo(BoundExpression object) {
		BoundExpression value = reduce();
		return value.expr() instanceof Access access && value.at(access.getSelf()).reduce() == object ? access : null;
	}

	@Override
	public boolean equals(Object obj) {
		return obj == this;
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(this);
	}

}
