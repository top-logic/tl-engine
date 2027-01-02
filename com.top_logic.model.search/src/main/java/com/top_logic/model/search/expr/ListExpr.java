/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} constructing a list for a given finite number of elements.
 *
 * @param elements
 *        The elements to build a list from.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record ListExpr(List<SearchExpression> elements)
		implements SearchExpression {

	/**
	 * Creates a {@link ListExpr}.
	 */
	public ListExpr {
		elements = List.copyOf(elements);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		List<Object> result = new ArrayList<>(elements().size());
		for (SearchExpression expession : elements()) {
			result.add(expession.evalWith(definitions, args));
		}
		return result;
	}

	@Override
	public ListExpr mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newElements = SearchExpression.mapAll(elements, mapping);
		return newElements == elements ? this
			: new ListExpr(newElements);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
