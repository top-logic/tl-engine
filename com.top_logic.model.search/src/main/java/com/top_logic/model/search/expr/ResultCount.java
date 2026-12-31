/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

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

	private final List<KBQuery> _queries = new ArrayList<>();

	private final Set<String> _tables = new HashSet<>();

	private ResultCount() {
		// See the static method.
	}

	/**
	 * The number of elements of the collection the given expression evaluates to.
	 *
	 * <p>
	 * Counted are a single {@link KBQuery} and a {@link Union} of queries to different tables, which is
	 * the form of a query for a type with several tables. The results of two queries to the same table
	 * may overlap, so that their union must be built.
	 * </p>
	 *
	 * @return Empty, if the expression must be evaluated instead. Nothing has been evaluated in this
	 *         case.
	 */
	static OptionalLong of(SearchExpression expr, EvalContext definitions) {
		ResultCount count = new ResultCount();
		if (!count.addQueries(expr)) {
			return OptionalLong.empty();
		}
		return OptionalLong.of(count._queries.stream().mapToLong(query -> query.count(definitions)).sum());
	}

	private boolean addQueries(SearchExpression expr) {
		if (expr instanceof KBQuery query) {
			_queries.add(query);
			return _tables.add(query.getInstances().table().getName());
		}
		if (expr instanceof Union union) {
			return addQueries(union.getLeft()) && addQueries(union.getRight());
		}
		return expr instanceof Literal literal && literal.getValue() instanceof Collection<?> elements
			&& elements.isEmpty();
	}

}
