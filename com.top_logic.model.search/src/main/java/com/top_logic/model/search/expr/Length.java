/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} computing the length of a {@link String}.
 *
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Length(SearchExpression argument)
		implements UnaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return compute(argument().evalWith(definitions, args));
	}

	/**
	 * Performs the computation on concrete arguments.
	 */
	public Object compute(Object value) {
		if (value == null) {
			// Identifiy null and the emtpy string.
			return SearchExpression.toNumber(0);
		}
		if (!(value instanceof CharSequence)) {
			// Cannot compute length.
			return null;
		}
		return SearchExpression.toNumber(((CharSequence) value).length());
	}

	@Override
	public Length withArgument(SearchExpression newArgument) {
		return new Length(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
