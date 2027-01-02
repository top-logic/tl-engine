/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import static com.top_logic.basic.util.NumberUtil.*;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} rounding a floating point value to a given number of digits.
 * 
 * @param left
 *        The left operand.
 * @param right
 *        The right operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record Round(SearchExpression left, SearchExpression right)
		implements BinaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Object value = left().evalWith(definitions, args);
		Object precision = right().evalWith(definitions, args);

		return compute(value, precision);
	}

	/**
	 * Performs the actual {@link Round} computation with the given values.
	 */
	public Double compute(Object value, Object precision) {
		if (value == null) {
			return Double.valueOf(0.0);
		}

		int precisionValue = precision == null ? 0 : ((Number) precision).intValue();

		double rounded = round(((Number) value).doubleValue(), precisionValue);
		return Double.valueOf(rounded);
	}

	@Override
	public Round withOperands(SearchExpression newLeft, SearchExpression newRight) {
		return new Round(newLeft, newRight);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
