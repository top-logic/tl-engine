/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link UnaryOperation} decomposing a singleton set into its only element.
 * 
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record SingleElement(SearchExpression argument)
		implements UnaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return compute(argument().evalWith(definitions, args));
	}

	/**
	 * Computes the result based on concrete values.
	 */
	public Object compute(Object value) {
		return asSingleElement(value);
	}

	@Override
	public SingleElement withArgument(SearchExpression newArgument) {
		return new SingleElement(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
