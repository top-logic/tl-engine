/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.List;
import java.util.OptionalLong;

import com.top_logic.model.search.expr.query.Args;

/**
 * Counts the results of database queries without building the result.
 *
 * <p>
 * Used by functions that only need the number of elements of their argument.
 * </p>
 *
 * @see KBQuery#count(EvalContext)
 */
final class ResultCount {

	private ResultCount() {
		// Only static utility methods.
	}

	/**
	 * The number of elements of the collection the given expression evaluates to.
	 *
	 * <p>
	 * Counted are the {@link TableQueries queries} the expression combines.
	 * </p>
	 *
	 * @return Empty, if the expression must be evaluated instead. Nothing has been evaluated in this
	 *         case.
	 */
	static OptionalLong of(SearchExpression expr, EvalContext definitions) {
		List<KBQuery> queries = TableQueries.of(expr);
		if (queries == null) {
			return OptionalLong.empty();
		}
		return OptionalLong.of(queries.stream().mapToLong(query -> query.count(definitions)).sum());
	}

	/**
	 * Whether the given expression evaluates to something {@link SearchExpression#isTrue(Object)
	 * equivalent to true}, where only this decision is used, but not the value.
	 *
	 * <p>
	 * A query is true, if it has a result. This is decided by {@link #of(SearchExpression, EvalContext)
	 * counting}, if possible.
	 * </p>
	 *
	 * @param args
	 *        The arguments for the evaluation of the condition.
	 */
	static boolean isTrue(SearchExpression condition, EvalContext definitions, Args args) {
		if (condition instanceof Or or) {
			// An evaluation of the expression would deliver the value of an operand.
			return isTrue(or.getLeft(), definitions, args) || isTrue(or.getRight(), definitions, args);
		}
		OptionalLong count = of(condition, definitions);
		if (count.isPresent()) {
			return count.getAsLong() > 0;
		}
		return SearchExpression.isTrue(condition.evalWith(definitions, args));
	}

}
