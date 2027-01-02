/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} filtering a {@link #base() collection} based on a boolean
 * {@link #function() decision function}.
 * 
 * <p>
 * The result of a {@link Filter} is the collection that only contains those elements from the
 * {@link #base()} collection that match the filter {@link #function()}. Conceptually, the
 * filter {@link #function()} is evaluated for each element of the {@link #base()} collection
 * by passing the element as argument. The element is added to the result set, if the function
 * {@link #function()} evaluates to <code>true</code>.
 * </p>
 * 
 * @param base
 *        The base collection whose elements are filtered.
 * @param function
 *        A {@link Boolean} {@link Lambda function} expression that is evaluated for each element of
 *        the {@link #base()} collection by passing it as argument.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Filter(SearchExpression base, SearchExpression function)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> base = SearchExpression.asCollection(base().evalWith(definitions, args));
		SearchExpression function = function().evalFunction(definitions);
		List<Object> result = new ArrayList<>();
		for (Object value : base) {
			if (matches(function, definitions, value)) {
				result.add(value);
			}
		}
		return result;
	}

	/**
	 * Whether the given filter function accepts the given value.
	 *
	 * <p>
	 * This is the decision of a {@link Filter} for a single element. Code that applies the function
	 * of a {@link Filter} outside of the {@link Filter} expression itself, e.g. after the filter has
	 * been compiled into a database query, uses this method, so that all these places can be found
	 * by its callers.
	 * </p>
	 *
	 * <p>
	 * If the function reads a value the user must not read ({@link ReadDenied}), the value is not
	 * kept: a decision based on a denied value would reveal information about it.
	 * </p>
	 *
	 * @param function
	 *        The filter function resolved with {@link SearchExpression#evalFunction(EvalContext)},
	 *        see {@link #function()}.
	 * @param definitions
	 *        The context to evaluate the function in.
	 * @param value
	 *        The value to decide for.
	 * @return Whether the value is kept in the result of the filter.
	 */
	public static boolean matches(SearchExpression function, EvalContext definitions, Object value) {
		try {
			return function.testWith(definitions, Args.some(value));
		} catch (ReadDenied ex) {
			return false;
		}
	}

	@Override
	public Filter mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newBase = mapping.apply(base);
		SearchExpression newFunction = mapping.apply(function);
		return newBase == base && newFunction == function ? this
			: new Filter(newBase, newFunction);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
