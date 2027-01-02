/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search;

import com.top_logic.model.search.expr.SearchExpression;

/**
 * A {@link SearchExpression} whose evaluation is subject to the current user's access rights.
 *
 * <p>
 * Such an expression either reads model elements - and must then drop those that the current user
 * is not allowed to see from its (intermediate) result - or modifies the model - and must then
 * ensure that the user has the required write permission. Whether this check is actually applied is
 * decided per expression by {@link #usesSecurity()}.
 * </p>
 *
 * <p>
 * The security check is enabled by default. A caller that wants to evaluate an expression without
 * applying the user's access rights (e.g. for an internal query that must operate on all elements
 * regardless of the current user) has to switch it off explicitly. This is normally not done on a
 * single expression but recursively on a whole expression tree, see
 * {@link com.top_logic.model.search.expr.interpreter.UpdateSecurity}.
 * </p>
 *
 * @see com.top_logic.model.search.expr.FunctionCall
 * @see com.top_logic.model.search.expr.interpreter.UpdateSecurity
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface WithSecurityCheck {

	/**
	 * Whether this expression applies the current user's access rights when it is evaluated.
	 *
	 * @implSpec Returns <code>true</code> by default. The security check has to be switched off
	 *           explicitly, see {@link #withSecurity(boolean)}.
	 */
	boolean usesSecurity();

	/**
	 * This expression with or without the {@link #usesSecurity() security check}.
	 *
	 * @param value
	 *        <code>true</code> to apply the user's access rights during evaluation,
	 *        <code>false</code> to evaluate without any security check.
	 * @return This expression, if nothing changes.
	 */
	SearchExpression withSecurity(boolean value);

}
