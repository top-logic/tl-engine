/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.db.sql.NullOrder;

/**
 * The attribute of the compared objects that a comparison function of a {@link Sort} compares.
 *
 * @param access
 *        The access to the attribute.
 * @param descending
 *        Whether the greatest value is first.
 * @param nullOrder
 *        The position of the objects without a value.
 */
record SortKey(Access access, boolean descending, NullOrder nullOrder) {

	/**
	 * Analyzes the given comparison function.
	 *
	 * @return <code>null</code>, if the function does something else than comparing the values of a single
	 *         attribute.
	 */
	static SortKey of(SearchExpression comparator) {
		if (comparator instanceof Desc desc) {
			// The whole order is reversed, including the position of the objects without a value.
			SortKey key = of(desc.getArgument());
			return key == null ? null
				: new SortKey(key.access(), !key.descending(),
					key.nullOrder() == NullOrder.LAST ? NullOrder.FIRST : NullOrder.LAST);
		}
		if (!(comparator instanceof Lambda first && first.getBody() instanceof Lambda second)) {
			return null;
		}
		Bound left = new Bound(null, Map.of());
		Bound right = new Bound(null, Map.of());
		Bound comparison = new Bound(second.getBody(), Map.of()).with(first, left).with(second, right).reduce();
		if (!(comparison.expr() instanceof Compare compare)) {
			return null;
		}
		SortKey leftKey = comparison.at(compare.getLeft()).keyOf(left);
		SortKey rightKey = comparison.at(compare.getRight()).keyOf(right);
		if (leftKey == null || rightKey == null || leftKey.descending() != rightKey.descending()
			|| leftKey.access().getPart() != rightKey.access().getPart()
			|| leftKey.access().usesSecurity() != rightKey.access().usesSecurity()) {
			return null;
		}
		return leftKey;
	}

	/**
	 * An expression with the values of the variables it uses.
	 *
	 * @param expr
	 *        The expression, <code>null</code> for one of the compared objects.
	 * @param variables
	 *        The values of the variables, indexed by {@link Lambda#getKey()}. The value of an unknown
	 *        variable is missing.
	 */
	private record Bound(SearchExpression expr, Map<Object, Bound> variables) {

		/** The given part of this expression. */
		Bound at(SearchExpression part) {
			return new Bound(part, variables);
		}

		/** This expression with the parameter of the given function set to the given value. */
		Bound with(Lambda function, Bound value) {
			Map<Object, Bound> extended = new HashMap<>(variables);
			extended.put(function.getKey(), value);
			return new Bound(expr, extended);
		}

		/**
		 * Resolves variables and applies functions.
		 */
		Bound reduce() {
			if (expr instanceof Var variable) {
				Bound value = variables.get(variable.getKey());
				return value == null ? this : value.reduce();
			}
			if (expr instanceof Call call) {
				Bound function = at(call.getFunction()).reduce();
				if (function.expr() instanceof Lambda lambda) {
					return function.at(lambda.getBody()).with(lambda, at(call.getArgument())).reduce();
				}
			}
			return this;
		}

		/**
		 * The attribute of the given compared object that is the value of this expression.
		 */
		SortKey keyOf(Bound object) {
			Bound value = reduce();
			boolean descending = value.expr() instanceof Desc;
			if (descending) {
				value = value.at(((Desc) value.expr()).getArgument()).reduce();
			}
			if (value.expr() instanceof Access access && value.at(access.getSelf()).reduce() == object) {
				return new SortKey(access, descending, NullOrder.LAST);
			}
			return null;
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

}
