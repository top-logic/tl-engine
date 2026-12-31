/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.metrics.CustomMetric;

/**
 * Metric computed by a TL-Script expression.
 */
@InApp
@Label("Metric by TL-Script")
public class ScriptMetric extends CustomMetric<ScriptMetric.Config> {

	/**
	 * Configuration options for {@link ScriptMetric}.
	 */
	public interface Config extends CustomMetric.Config<ScriptMetric> {

		/** @see #getExpr() */
		String EXPR = "expr";

		/**
		 * Expression without arguments computing the value, e.g. the number of open orders.
		 *
		 * <p>
		 * The result must be a number. Without a result, nothing is recorded. The expression is evaluated
		 * without a user, so that it sees all objects.
		 * </p>
		 */
		@Name(EXPR)
		@Mandatory
		@Label("Value")
		Expr getExpr();

	}

	private final QueryExecutor _expr;

	/**
	 * Creates a {@link ScriptMetric} from configuration.
	 */
	public ScriptMetric(InstantiationContext context, Config config) {
		super(context, config);
		_expr = QueryExecutor.compile(config.getExpr());
		// Computed by the system for the whole application.
		_expr.disableSecurity();
	}

	@Override
	protected Number compute() {
		Object result = _expr.execute();
		if (result == null) {
			return null;
		}
		if (result instanceof Number value) {
			return value;
		}
		throw new IllegalArgumentException(
			"The expression has not returned a number, but '" + result + "' (" + result.getClass().getName() + ").");
	}

}
