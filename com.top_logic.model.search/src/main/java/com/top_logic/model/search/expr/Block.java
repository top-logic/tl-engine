/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.List;
import java.util.function.UnaryOperator;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} that executes a sequential sequence of subexpressions with potential
 * side-effects.
 * 
 * @param contents
 *        Sub-expressions to execute in sequence.
 *
 *        <p>
 *        The result of this {@link SearchExpression} is the result of the last expression in the list.
 *        </p>
 *
 * @see Update
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Block(List<SearchExpression> contents)
		implements SearchExpression {

	/**
	 * Creates a {@link Block}.
	 */
	public Block {
		contents = List.copyOf(contents);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object lastResult = null;
		for (SearchExpression content : contents()) {
			lastResult = content.eval(definitions);
		}
		return lastResult;
	}

	@Override
	public Block mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newContents = SearchExpression.mapAll(contents, mapping);
		return newContents == contents ? this
			: new Block(newContents);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
