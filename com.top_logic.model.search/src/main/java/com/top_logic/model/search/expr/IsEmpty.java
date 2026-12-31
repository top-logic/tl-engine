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
import com.top_logic.model.search.expr.visit.Visitor;

/**
 * {@link UnaryOperation} deciding whether a value is considered empty.
 * 
 * <p>
 * The {@link #getArgument()} is considered to be of any type. The result is {@link Boolean}. A
 * value is considered empty, if it is <code>null</code>, the empty collection, the empty map, the
 * empty string, or a {@link WithEmptiness} value that {@link WithEmptiness#isEmpty() reports itself
 * empty}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class IsEmpty extends UnaryOperation implements BooleanExpression {

	/**
	 * Creates a {@link IsEmpty}.
	 * 
	 * @param arg
	 *        See {@link #getArgument()}.
	 */
	IsEmpty(SearchExpression arg) {
		super(arg);
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		OptionalLong count = ResultCount.of(getArgument(), definitions);
		if (count.isPresent()) {
			return count.getAsLong() == 0;
		}
		Object value = getArgument().evalWith(definitions, args);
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
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitIsEmpty(this, arg);
	}

}