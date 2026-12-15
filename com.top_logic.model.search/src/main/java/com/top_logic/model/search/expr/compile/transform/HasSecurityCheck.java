/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.transform;

import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.configured.QueryExecutorMethod;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;

/**
 * Decides, whether the visited {@link SearchExpression} contains a part that
 * {@link WithSecurityCheck#usesSecurity() applies the access rights} of the current user.
 *
 * <p>
 * Only such an expression can throw the {@link ReadDenied} signal.
 * </p>
 *
 * <p>
 * The decision is made on the visited expression alone; the body of a called function is not
 * visited. A call of a function whose body may read a secured value is a secured part itself: a
 * call of a configured global script function ({@link QueryExecutorMethod}) and a call of a Java
 * function ({@link TLScriptMethod}) carry the security flag of the calling script, so in a script
 * compiled with security they count as secured parts, whatever their body reads. A call of a
 * configured function additionally counts as having side effects, which excludes the calling
 * script from the structural transformations altogether.
 * </p>
 *
 * <p>
 * Limit: a built-in function that is no {@link WithSecurityCheck} but evaluates another secured
 * script internally (outside the visited expression) is not recognized. Such a function must
 * implement {@link WithSecurityCheck}.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class HasSecurityCheck extends DefaultDescendingVisitor<Boolean, Void> {

	/**
	 * Singleton {@link HasSecurityCheck} instance.
	 */
	public static final HasSecurityCheck INSTANCE = new HasSecurityCheck();

	private HasSecurityCheck() {
		// Singleton constructor.
	}

	@Override
	protected Boolean compose(SearchExpression expr, Void arg, Boolean result) {
		if (expr instanceof WithSecurityCheck secured && secured.usesSecurity()) {
			return Boolean.TRUE;
		}
		return result;
	}

	@Override
	protected Boolean combine(Boolean result1, Boolean result2) {
		if (result1 == null) {
			return result2;
		}
		if (result2 == null) {
			return result1;
		}
		return Boolean.valueOf(result1.booleanValue() || result2.booleanValue());
	}

	@Override
	protected Boolean none() {
		return Boolean.FALSE;
	}

}
