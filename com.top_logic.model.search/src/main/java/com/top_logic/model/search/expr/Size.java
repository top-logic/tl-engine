/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Map;
import java.util.OptionalLong;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} computing the size of a {@link Collection}.
 *
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Size(SearchExpression argument)
		implements UnaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		OptionalLong count = ResultCount.of(argument(), definitions);
		if (count.isPresent()) {
			return SearchExpression.toNumber(count.getAsLong());
		}
		return compute(argument().evalWith(definitions, args));
	}

	/**
	 * Performs the computation on concrete arguments.
	 */
	public Object compute(Object list) {
		if (list == null) {
			// Identify null and the empty list.
			return SearchExpression.toNumber(0);
		} else if (list instanceof Collection<?>) {
			return SearchExpression.toNumber(((Collection<?>) list).size());
		} else if (list instanceof Map<?, ?>) {
			return SearchExpression.toNumber(((Map<?, ?>) list).size());
		} else {
			// Identify an object and the singleton list containing only this object.
			return SearchExpression.toNumber(1);
		}
	}

	@Override
	public Size withArgument(SearchExpression newArgument) {
		return new Size(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
