/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.model.search.expr.query.Args;

/**
 * {@link SearchExpression} representing a comparison of the texts {@link #left()} and {@link #right()}.
 * 
 * <p>
 * The result is <code>null</code>, if one of the values is no {@link String}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface StringOperation extends BinaryOperation, BooleanExpression {

	/**
	 * Whether the comparison is case sensitive.
	 */
	boolean caseSensitive();

	@Override
	default Boolean internalEval(EvalContext definitions, Args args) {
		Object left = left().evalWith(definitions, args);
		if (!(left instanceof String)) {
			return null;
		}
		Object right = right().evalWith(definitions, args);
		if (!(right instanceof String)) {
			return null;
		}
		return evalInternal((String) left, (String) right, caseSensitive());
	}

	/**
	 * @see #evalWith(EvalContext, Args)
	 * 
	 * @param left
	 *        Never null.
	 * @param right
	 *        Never null.
	 */
	Boolean evalInternal(String left, String right, boolean caseSensitive);

}
