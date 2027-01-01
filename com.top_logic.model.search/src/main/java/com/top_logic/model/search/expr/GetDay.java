/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Date;

import com.top_logic.basic.DateUtil;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;

/**
 * {@link SearchExpression} rounding a {@link Date} value to the calendar day.
 * 
 * @param argument
 *        The single operand.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record GetDay(SearchExpression argument)
		implements UnaryOperation {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return compute(argument().evalWith(definitions, args));
	}

	/**
	 * Performs the actual {@link GetDay} computation with the given values.
	 */
	public Date compute(Object value) {
		if (!(value instanceof Date)) {
			return null;
		}
		return DateUtil.adjustToDayBegin((Date) value);
	}

	@Override
	public GetDay withArgument(SearchExpression newArgument) {
		return new GetDay(newArgument);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
