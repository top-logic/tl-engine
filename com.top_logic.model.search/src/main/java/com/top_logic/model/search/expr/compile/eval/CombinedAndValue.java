/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.compile.transform.HasSideEffects;

/**
 * Special {@link Value} that represents an {@link And} operation where one part can be
 * {@link #compiled()} and the other must be {@link #interpreted()}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class CombinedAndValue extends AbstractValue {

	private CompiledValue _compiled;

	private SearchExpression _interpreted;

	/**
	 * Creates a {@link CombinedAndValue}.
	 *
	 * @param compiled
	 *        See {@link #compiled()}.
	 * @param interpreted
	 *        See {@link #interpreted()}.
	 */
	public CombinedAndValue(CompiledValue compiled, SearchExpression interpreted) {
		_compiled = compiled;
		_interpreted = interpreted;
	}

	/**
	 * Combines the operands of an <code>or</code> that cannot be evaluated by the database completely.
	 * 
	 * <p>
	 * The <code>or</code> can only be fulfilled, if the {@link #compiled() compiled part} of at least one
	 * operand is. Therefore, the database selects the objects for which this is the case, and the whole
	 * <code>or</code> is evaluated on each of them: {@code (a and x) or (b and y)} is the same as
	 * {@code (a or b) and ((a and x) or (b and y))}.
	 * </p>
	 * 
	 * @param orig
	 *        The <code>or</code> with the given operands.
	 */
	static Value or(Or orig, Value left, Value right) {
		if (isCondition(left.compiled()) && isCondition(right.compiled()) && !HasSideEffects.test(orig)) {
			return new CombinedAndValue(new CompiledOr(left.compiled(), right.compiled()), orig);
		}
		return new InterpretedExpression(orig);
	}

	private static boolean isCondition(CompiledValue value) {
		return value != null && value.notifyExpectedCompiledType(MOPrimitive.BOOLEAN);
	}

	@Override
	public CompiledValue compiled() {
		return _compiled;
	}

	@Override
	public SearchExpression interpreted() {
		return _interpreted;
	}

	@Override
	public Value processAnd(And orig, Value other) {
		SearchExpression interpretedAnd;
		if (other.hasInterpretedPart()) {
			interpretedAnd = SearchExpressionFactory.and(interpreted(), other.interpreted());
		} else {
			interpretedAnd = interpreted();
		}

		CompiledValue compiledAnd;
		CompiledValue otherCompiled = other.compiled();
		if (otherCompiled != null) {
			if (!otherCompiled.notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
				return new InterpretedExpression(orig);
			}
			compiledAnd = new CompiledAnd(compiled(), otherCompiled);
		} else {
			compiledAnd = compiled();
		}
		return new CombinedAndValue(compiledAnd, interpretedAnd);
	}
}
