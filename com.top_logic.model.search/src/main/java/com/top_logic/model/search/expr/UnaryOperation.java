/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

/**
 * {@link SearchExpression} implementing an operator that takes a single {@link #argument()}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface UnaryOperation extends SearchExpression {

	/**
	 * The single operand to this {@link UnaryOperation}.
	 */
	SearchExpression argument();

	/**
	 * An operation of the same kind with the given {@link #argument()}.
	 */
	UnaryOperation withArgument(SearchExpression newArgument);

	@Override
	default UnaryOperation mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newArgument = mapping.apply(argument());
		return newArgument == argument() ? this : withArgument(newArgument);
	}

}
