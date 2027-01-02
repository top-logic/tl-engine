/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;


/**
 * {@link SearchExpression} returning either the {@link #ifClause()} result, or the
 * {@link #elseClause()} result depending on the evaluation of a {@link Boolean}
 * {@link #condition()}.
 * 
 * @param condition
 *        The {@link Boolean} condition causing {@link #ifClause()} or {@link #elseClause()} to
 *        be evaluated.
 * @param ifClause
 *        The {@link SearchExpression} being evaluated, if {@link #condition()} evaluates to
 *        <code>true</code>.
 * @param elseClause
 *        The {@link SearchExpression} being evaluated, if {@link #condition()} evaluates to
 *        <code>false</code>.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record IfElse(SearchExpression condition, SearchExpression ifClause, SearchExpression elseClause)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		boolean conditionResult = SearchExpression.evalCondition(condition(), definitions, args);
		if (conditionResult) {
			return ifClause().evalWith(definitions, args);
		} else {
			return elseClause().evalWith(definitions, args);
		}
	}

	@Override
	public IfElse mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newCondition = mapping.apply(condition);
		SearchExpression newIfClause = mapping.apply(ifClause);
		SearchExpression newElseClause = mapping.apply(elseClause);
		return newCondition == condition && newIfClause == ifClause && newElseClause == elseClause ? this
			: new IfElse(newCondition, newIfClause, newElseClause);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
