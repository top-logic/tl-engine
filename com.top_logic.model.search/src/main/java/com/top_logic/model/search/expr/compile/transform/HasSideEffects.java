/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.transform;

import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.Update;

/**
 * Decides, whether a {@link SearchExpression} may have side-effects.
 * 
 * @see Update
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class HasSideEffects {

	private HasSideEffects() {
		// Static methods only.
	}

	/**
	 * Whether the given expression may have side-effects.
	 * 
	 * <p>
	 * The {@link FunctionCall#isSideEffectFree() function} decides about a call together with its
	 * arguments.
	 * </p>
	 */
	public static boolean test(SearchExpression expr) {
		return switch (expr) {
			case Update update -> true;
			case FunctionCall call -> !call.isSideEffectFree();
			default -> expr.parts().stream().anyMatch(HasSideEffects::test);
		};
	}

}
