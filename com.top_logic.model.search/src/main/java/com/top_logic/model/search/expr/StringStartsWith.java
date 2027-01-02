/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Locale;

import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.util.TLContext;

/**
 * {@link SearchExpression} representing {@link #left()} "starts with" {@link #right()}
 * operation.
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 * @param caseSensitive
 *        Whether the comparison is case sensitive.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record StringStartsWith(SearchExpression left, SearchExpression right, boolean caseSensitive)
		implements StringOperation {

	@Override
	public Boolean evalInternal(String left, String right, boolean caseSensitive) {
		if (caseSensitive) {
			return left.startsWith(right);
		} else {
			Locale locale = TLContext.getLocale();
			return left.toLowerCase(locale).startsWith(right.toLowerCase(locale));
		}
	}

	@Override
	public StringStartsWith withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new StringStartsWith(newLeft, newRight, caseSensitive);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
