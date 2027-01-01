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
 * {@link SearchExpression} applying a {@link #function()} to each element of a
 * {@link #base()} collection.
 * 
 * <p>
 * The result is the collection of evaluation results of the {@link #function()} on each element
 * of the {@link #base()} collection.
 * </p>
 * 
 * <p>
 * If {@link #skipReadDenied()} is set (TL-Script function <code>map</code>), an element for
 * which the function reads a value the user must not read ({@link ReadDenied}) is dropped from the
 * result. Otherwise (TL-Script function <code>foreach</code>, meant for side effects), the signal
 * propagates, since skipping an element would silently lose a write.
 * </p>
 * 
 * @param base
 *        The input collection.
 * @param function
 *        The function to apply to each element of {@link #base()}.
 * @param skipReadDenied
 *        Whether an element is dropped from the result, if the {@link #function()} reads a value
 *        the user must not read ({@link ReadDenied}).
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Foreach(SearchExpression base, SearchExpression function, boolean skipReadDenied)
		implements SearchExpression {

	private static final Object SKIP_READ_DENIED_ID = List.of(Foreach.class, "skip-read-denied");

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> base = SearchExpression.asCollection(base().evalWith(definitions, args));
		SearchExpression function = function().evalFunction(definitions);
		List<Object> result = new ArrayList<>(base.size());
		for (Object element : base) {
			Object elementResult;
			try {
				elementResult = function.eval(definitions, element);
			} catch (ReadDenied ex) {
				if (skipReadDenied()) {
					// The element depends on a value the user must not read.
					continue;
				}
				throw ex;
			}
			result.add(elementResult);
		}
		return result;
	}

	@Override
	public Object getId() {
		return id(skipReadDenied());
	}

	/**
	 * The {@link #getId() identifier} of a {@link Foreach} with the given
	 * {@link #skipReadDenied()} setting.
	 * 
	 * <p>
	 * A {@link Foreach} that propagates the {@link ReadDenied} signal keeps the default identifier
	 * (its class), the skipping variant has an identifier of its own, so that a transformation of
	 * the expression tree creates the variant again.
	 * </p>
	 */
	public static Object id(boolean skipReadDenied) {
		return skipReadDenied ? SKIP_READ_DENIED_ID : Foreach.class;
	}

	@Override
	public Foreach mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newBase = mapping.apply(base);
		SearchExpression newFunction = mapping.apply(function);
		return newBase == base && newFunction == function ? this
			: new Foreach(newBase, newFunction, skipReadDenied);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
