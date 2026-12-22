/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;

/**
 * {@link SearchExpression} applying a {@link #getFunction()} to each element of a
 * {@link #getBase()} collection.
 * 
 * <p>
 * The result is the collection of evaluation results of the {@link #getFunction()} on each element
 * of the {@link #getBase()} collection.
 * </p>
 * 
 * <p>
 * If {@link #isSkipReadDenied()} is set (TL-Script function <code>map</code>), an element for
 * which the function reads a value the user must not read ({@link ReadDenied}) is dropped from the
 * result. Otherwise (TL-Script function <code>foreach</code>, meant for side effects), the signal
 * propagates, since skipping an element would silently lose a write.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class Foreach extends SearchExpression {

	private static final Object SKIP_READ_DENIED_ID = List.of(Foreach.class, "skip-read-denied");

	private SearchExpression _base;

	private SearchExpression _function;

	private final boolean _skipReadDenied;

	/**
	 * Creates a {@link Foreach}.
	 * 
	 * @param base
	 *        See {@link #getBase()}.
	 * @param function
	 *        See {@link #getFunction()}.
	 * @param skipReadDenied
	 *        See {@link #isSkipReadDenied()}.
	 */
	Foreach(SearchExpression base, SearchExpression function, boolean skipReadDenied) {
		_base = base;
		_function = function;
		_skipReadDenied = skipReadDenied;
	}

	/**
	 * Whether an element is dropped from the result, if the {@link #getFunction()} reads a value
	 * the user must not read ({@link ReadDenied}).
	 */
	public boolean isSkipReadDenied() {
		return _skipReadDenied;
	}

	/**
	 * The input collection.
	 */
	public SearchExpression getBase() {
		return _base;
	}

	/**
	 * @see #getBase()
	 */
	public void setBase(SearchExpression base) {
		_base = base;
	}

	/**
	 * The function to apply to each element of {@link #getBase()}.
	 */
	public SearchExpression getFunction() {
		return _function;
	}

	/**
	 * @see #getFunction()
	 */
	public void setFunction(SearchExpression function) {
		_function = function;
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitForeach(this, arg);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Collection<?> base = asCollection(getBase().evalWith(definitions, args));
		SearchExpression function = getFunction().evalFunction(definitions);
		List<Object> result = new ArrayList<>(base.size());
		for (Object element : base) {
			Object elementResult;
			try {
				elementResult = function.eval(definitions, element);
			} catch (ReadDenied ex) {
				if (_skipReadDenied) {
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
		return id(_skipReadDenied);
	}

	/**
	 * The {@link #getId() identifier} of a {@link Foreach} with the given
	 * {@link #isSkipReadDenied()} setting.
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

}