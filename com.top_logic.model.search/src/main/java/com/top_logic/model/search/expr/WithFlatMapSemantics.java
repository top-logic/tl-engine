/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Function;

import com.top_logic.model.search.expr.interpreter.SearchExpressionPart;

/**
 * Mix-in interface for {@link SearchExpressionPart}s that implement implicit flat-map-semantics.
 * 
 * @param <P>
 *        A parameter type for the evaluation.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface WithFlatMapSemantics<P> extends SearchExpressionPart {

	/**
	 * Evaluates this expression on the base value.
	 * 
	 * <p>
	 * If base is a {@link Collection}, {@link #evalDirect(EvalContext, Object, Object) evaluate}
	 * the expression on all entries an return the collection of the results.
	 * </p>
	 *
	 * @param definitions
	 *        See {@link SearchExpression#eval(EvalContext)}.
	 * @param base
	 *        The base value to evaluate the expression on.
	 * @param param
	 *        A parameter as defined by the context.
	 * @return The evaluation result.
	 */
	default Object evalPotentialFlatMap(EvalContext definitions, Object base, P param) {
		return evalPotentialFlatMap(base, value -> evalDirect(definitions, value, param));
	}

	/**
	 * Evaluates {@link #evalDirect(EvalContext, Object, Object)} on each entry of the base
	 * collection value.
	 * 
	 * <p>
	 * An entry for which the evaluation reads a value the user must not read ({@link ReadDenied})
	 * is dropped, like in <code>map</code>.
	 * </p>
	 */
	default Object evalFlatMap(EvalContext definitions, Collection<?> base, P param) {
		return evalFlatMap(base, value -> evalDirect(definitions, value, param));
	}

	/**
	 * Computes a function on a value, or on each entry, if the value is a collection.
	 *
	 * @see #evalPotentialFlatMap(EvalContext, Object, Object)
	 */
	static Object evalPotentialFlatMap(Object base, Function<Object, ?> function) {
		if (base instanceof Collection<?> collection) {
			return evalFlatMap(collection, function);
		} else {
			return function.apply(base);
		}
	}

	private static Object evalFlatMap(Collection<?> base, Function<Object, ?> function) {
		Collection<Object> result = new ArrayList<>();
		for (Object entry : base) {
			Object entryResult;
			try {
				entryResult = function.apply(entry);
			} catch (ReadDenied ex) {
				// The entry depends on a value the user must not read.
				continue;
			}
			if (entryResult == null) {
				continue;
			}
			if (entryResult instanceof Collection<?>) {
				result.addAll((Collection<?>) entryResult);
			} else {
				result.add(entryResult);
			}
		}
		return result;
	}

	/**
	 * Evaluates this expression on the given singleton value.
	 */
	Object evalDirect(EvalContext definitions, Object singletonValue, P param);

}
