/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.List;
import java.util.Optional;

import com.top_logic.knowledge.service.db2.NumberSummary;

/**
 * Summarizes numbers in an attribute of the results of database queries without building the results.
 *
 * <p>
 * Used by functions that reduce a list of numbers to a single one. The answer is only given, if it is
 * the same as the one computed from the loaded numbers.
 * </p>
 *
 * @see KBQuery#summarize(Access, boolean, EvalContext)
 */
public final class ResultNumbers {

	/**
	 * All integers up to this one have an exact representation as <code>double</code>.
	 */
	private static final double MAX_EXACT = 1L << 53;

	private ResultNumbers() {
		// Only static utility methods.
	}

	/**
	 * The {@link NumberSummary#count() count} and the {@link NumberSummary#sum() sum} of the numbers in
	 * the given arguments of a function.
	 *
	 * <p>
	 * Floating point numbers are added in memory: the last digits of their sum depend on the order of the
	 * additions, which the database chooses. The same holds for integers, if the sum may be too large for
	 * an exact representation as <code>double</code>.
	 * </p>
	 *
	 * @return Empty, if the arguments must be evaluated instead.
	 */
	public static Optional<NumberSummary> sumOf(SearchExpression[] arguments, EvalContext definitions) {
		return summarize(arguments, true, definitions).filter(ResultNumbers::isExactSum);
	}

	/**
	 * The {@link NumberSummary#count() count}, the {@link NumberSummary#min() minimum} and the
	 * {@link NumberSummary#max() maximum} of the numbers in the given arguments of a function.
	 *
	 * @return Empty, if the arguments must be evaluated instead.
	 */
	public static Optional<NumberSummary> rangeOf(SearchExpression[] arguments, EvalContext definitions) {
		return summarize(arguments, false, definitions).filter(ResultNumbers::isExactRange);
	}

	private static boolean isExactSum(NumberSummary numbers) {
		return numbers.count() == 0
			|| numbers.count() * Math.max(-numbers.min(), numbers.max()) <= MAX_EXACT;
	}

	private static boolean isExactRange(NumberSummary numbers) {
		if (numbers.count() == 0 || numbers.sum() != null) {
			return true;
		}
		// Databases differ in the order of the special values: whether there is a value that is not a
		// number, and which of the two representations of zero is found.
		return !Double.isNaN(numbers.min()) && !Double.isNaN(numbers.max())
			&& numbers.min() != 0 && numbers.max() != 0;
	}

	private static Optional<NumberSummary> summarize(SearchExpression[] arguments, boolean sum,
			EvalContext definitions) {
		if (arguments.length != 1) {
			return Optional.empty();
		}
		SearchExpression objects;
		Access attribute;
		if (arguments[0] instanceof Access access) {
			objects = access.getSelf();
			attribute = access;
		} else if (arguments[0] instanceof Foreach foreach) {
			objects = foreach.getBase();
			attribute = BoundExpression.accessOf(foreach.getFunction());
		} else {
			return Optional.empty();
		}
		List<KBQuery> queries = attribute == null ? null : TableQueries.of(objects);
		if (queries == null) {
			return Optional.empty();
		}
		NumberSummary result = NumberSummary.EMPTY;
		for (KBQuery query : queries) {
			NumberSummary numbers = query.summarize(attribute, sum, definitions);
			if (numbers == null) {
				return Optional.empty();
			}
			result = result.with(numbers);
		}
		return Optional.of(result);
	}

}
