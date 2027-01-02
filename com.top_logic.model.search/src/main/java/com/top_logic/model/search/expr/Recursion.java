/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} that creates a result set by recursively applying a function to a start
 * collection.
 *
 * @param start
 *        Expression producing the start value(s) of the recursion.
 * @param function
 *        Function that is applied recursively.
 * @param minDepth
 *        Minimum application of the {@link #function()}.
 * @param maxDepth
 *        Maximum applications of the {@link #function()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Recursion(SearchExpression start, SearchExpression function, SearchExpression minDepth,
		SearchExpression maxDepth)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		int minDepth = toNumber(minDepth().evalWith(definitions, args)).intValue();
		int maxDepth = toNumber(maxDepth().evalWith(definitions, args)).intValue();
		Collection<?> startCollection = toCollection(start().evalWith(definitions, args));

		SearchExpression function = function().evalFunction(definitions);

		List<Object> result = new ArrayList<>();
		Set<Object> all = new HashSet<>();
		fill(result, all, function, definitions, startCollection, 0, minDepth, maxDepth);
		return result;
	}

	private void fill(Collection<Object> result, Set<Object> all, SearchExpression function, EvalContext definitions,
			Collection<?> values, int depth, int minDepth, int maxDepth) {
		boolean produce = depth >= minDepth;

		int nextDepth = depth + 1;
		boolean proceed = maxDepth < 0 || nextDepth <= maxDepth;

		for (Object value : values) {
			if (!all.add(value)) {
				// Duplicate.
				continue;
			}
			if (produce) {
				result.add(value);
			}
			if (proceed) {
				Collection<?> next = toCollection(function.eval(definitions, value));
				fill(result, all, function, definitions, next, nextDepth, minDepth, maxDepth);
			}
		}
	}

	private static Collection<?> toCollection(Object result) {
		if (result instanceof Collection<?>) {
			return (Collection<?>) result;
		}
		return CollectionUtilShared.singletonOrEmptyList(result);
	}

	private static Number toNumber(Object result) {
		if (result == null) {
			return Integer.valueOf(0);
		}
		return (Number) result;
	}

	@Override
	public Recursion mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newStart = mapping.apply(start);
		SearchExpression newFunction = mapping.apply(function);
		SearchExpression newMinDepth = mapping.apply(minDepth);
		SearchExpression newMaxDepth = mapping.apply(maxDepth);
		return newStart == start && newFunction == function && newMinDepth == minDepth && newMaxDepth == maxDepth ? this
			: new Recursion(newStart, newFunction, newMinDepth, newMaxDepth);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
