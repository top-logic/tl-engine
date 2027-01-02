/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.function.UnaryOperator;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.util.error.FailureWithValue;

/**
 * {@link SearchExpression} implementing try-catch functionality for exception handling.
 *
 * <p>
 * Executes a try function and provides fallback behavior through a catch function if an exception
 * occurs.
 * </p>
 *
 * @param tryBlock
 *        The {@link SearchExpression} being executed in the try block.
 * @param catchBlock
 *        The optional {@link SearchExpression} being executed when an exception occurs.
 *
 * @author <a href="mailto:jhu@top-logic.com">jhu</a>
 */
public record Try(SearchExpression tryBlock, SearchExpression catchBlock)
		implements SearchExpression {

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		try {
			// Execute the try block
			return tryBlock().eval(definitions);
		} catch (Exception e) {
			if (definitions.isCancelled()) {
				// The cancellation is not for the script to handle.
				throw e;
			}
			// If no catch function provided, return null
			if (catchBlock() == null) {
				return null;
			}

			// Execute the catch block with the error message and the thrown value as arguments.
			return catchBlock().evalFunction(definitions).eval(definitions, FailureWithValue.message(e),
				FailureWithValue.value(e));
		}
	}

	@Override
	public Try mapParts(UnaryOperator<SearchExpression> mapping) {
		SearchExpression newTryBlock = mapping.apply(tryBlock);
		SearchExpression newCatchBlock = catchBlock == null ? null : mapping.apply(catchBlock);
		return newTryBlock == tryBlock && newCatchBlock == catchBlock ? this
			: new Try(newTryBlock, newCatchBlock);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
