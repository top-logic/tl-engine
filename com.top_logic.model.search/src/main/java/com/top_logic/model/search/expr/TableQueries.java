/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.model.search.expr.interpreter.CollectionValues;

/**
 * Finds the database queries an expression combines without evaluating them.
 *
 * <p>
 * Supported are a single {@link KBQuery} and a {@link Union} of queries to different tables, which is,
 * {@link CollectionValues#asList(SearchExpression) converted to a list}, the form of a query for a type
 * with several tables. The results of two queries to the same table may
 * overlap, so that their union must be built.
 * </p>
 */
final class TableQueries {

	private final List<KBQuery> _queries = new ArrayList<>();

	private final Set<String> _tables = new HashSet<>();

	private TableQueries() {
		// See the static method.
	}

	/**
	 * The queries whose concatenated results are the elements of the collection the given expression
	 * evaluates to, in this order and without duplicates.
	 *
	 * @return <code>null</code>, if the expression must be evaluated instead.
	 */
	static List<KBQuery> of(SearchExpression expr) {
		TableQueries result = new TableQueries();
		return result.addQueries(expr) ? result._queries : null;
	}

	private boolean addQueries(SearchExpression expr) {
		if (expr instanceof KBQuery query) {
			_queries.add(query);
			return _tables.add(query.instances().table().getName());
		}
		if (expr instanceof Union union) {
			return addQueries(union.left()) && addQueries(union.right());
		}
		if (expr instanceof Filter(var base, var function) && CollectionValues.isAlways(function, true)) {
			// The elements of the base as list.
			return CollectionValues.isCollection(base) && addQueries(base);
		}
		return CollectionValues.isEmptyCollection(expr);
	}

}
