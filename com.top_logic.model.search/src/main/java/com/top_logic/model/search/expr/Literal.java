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
 * {@link SearchExpression} representing a literal value.
 * 
 * @param value
 *        The literal value object.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Literal(Object value)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return value();
	}

	@Override
	public Literal mapParts(UnaryOperator<SearchExpression> mapping) {
		return this;
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
