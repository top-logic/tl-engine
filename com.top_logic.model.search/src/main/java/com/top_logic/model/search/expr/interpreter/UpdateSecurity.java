/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.interpreter;

import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.SearchExpression;

/**
 * Switches the {@link WithSecurityCheck#usesSecurity() security check} on or off for a whole
 * expression tree.
 *
 * <p>
 * The result is a tree of its own, if anything changes. The given tree stays as it is, so that it can
 * be executed with another setting at the same time.
 * </p>
 *
 * <p>
 * The typical use is {@link #disableSecurity(SearchExpression)} on a freshly compiled expression of
 * an internal query that must operate regardless of the current user's access rights (e.g. the
 * navigation rules in security computation itself).
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public final class UpdateSecurity {

	private UpdateSecurity() {
		// Static methods only.
	}

	/**
	 * The given expression without security check in any of its parts.
	 *
	 * <p>
	 * Shortcut for {@link #updateSecurity(SearchExpression, boolean) updateSecurity(expr, false)}.
	 * </p>
	 *
	 * @param expr
	 *        The root of the expression tree to evaluate without applying the user's access rights.
	 * @return The expression to evaluate.
	 */
	public static SearchExpression disableSecurity(SearchExpression expr) {
		return updateSecurity(expr, false);
	}

	/**
	 * The given expression with the given value for {@link WithSecurityCheck#usesSecurity()} in all
	 * of its parts.
	 *
	 * @param expr
	 *        The root of the expression tree.
	 * @param value
	 *        The value for {@link WithSecurityCheck#usesSecurity()}; <code>false</code> to evaluate
	 *        without any security check.
	 * @return The given expression, if nothing changes.
	 */
	public static SearchExpression updateSecurity(SearchExpression expr, boolean value) {
		SearchExpression result = expr.mapParts(part -> updateSecurity(part, value));
		return result instanceof WithSecurityCheck secured ? secured.withSecurity(value) : result;
	}

}
