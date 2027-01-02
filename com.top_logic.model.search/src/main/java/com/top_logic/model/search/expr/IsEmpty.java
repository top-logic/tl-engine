/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Collection;
import java.util.Map;
import java.util.OptionalLong;

import com.top_logic.basic.util.WithEmptiness;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link UnaryOperation} deciding whether a value is considered empty.
 * 
 * <p>
 * The {@link #argument()} is considered to be of any type. The result is {@link Boolean}. A
 * value is considered empty, if it is <code>null</code>, the empty collection, the empty map, the
 * empty string, or a {@link WithEmptiness} value that {@link WithEmptiness#isEmpty() reports itself
 * empty}.
 * </p>
 * 
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record IsEmpty(SearchExpression argument)
		implements UnaryOperation, BooleanExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		OptionalLong count = ResultCount.of(argument(), definitions);
		if (count.isPresent()) {
			return count.getAsLong() == 0;
		}
		Object value = argument().evalWith(definitions, args);
		return compute(value);
	}

	/**
	 * Computes the result based on concrete values.
	 */
	public static final boolean compute(Object value) {
		if (value == null) {
			return true;
		}
		if (value instanceof Collection<?> col) {
			return col.isEmpty();
		}
		if (value instanceof Map<?, ?> map) {
			return map.isEmpty();
		}
		if (value instanceof String str) {
			return str.isEmpty();
		}
		if (value instanceof WithEmptiness emptiness) {
			return emptiness.isEmpty();
		}
		return false;
	}

	@Override
	public IsEmpty withArgument(SearchExpression newArgument) {
		return new IsEmpty(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
