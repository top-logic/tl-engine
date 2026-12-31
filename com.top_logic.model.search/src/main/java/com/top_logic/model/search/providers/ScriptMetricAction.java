/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.util.List;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.metrics.MetricAction;
import com.top_logic.util.metrics.MetricAlert;
import com.top_logic.util.metrics.MetricState;

/**
 * {@link MetricAction} executing a TL-Script expression, e.g. to send a mail to the administrator.
 */
@InApp
@Label("Action by TL-Script")
public class ScriptMetricAction extends AbstractConfiguredInstance<ScriptMetricAction.Config>
		implements MetricAction {

	/** Variable with the name of the metric. */
	public static final String METRIC = "metric";

	/** Variable with the current value. */
	public static final String VALUE = "value";

	/** Variable with the name of the current {@link MetricState}. */
	public static final String STATE = "state";

	/** Variable with the name of the cluster node. */
	public static final String NODE = "node";

	/** Variable with a description of the state for users. */
	public static final String MESSAGE = "message";

	/**
	 * Configuration options for {@link ScriptMetricAction}.
	 */
	public interface Config extends PolymorphicConfiguration<ScriptMetricAction> {

		/** @see #getExpr() */
		String EXPR = "expr";

		/**
		 * Expression that is executed when the state of the metric changes.
		 *
		 * <p>
		 * The following variables are available:
		 * </p>
		 *
		 * <ul>
		 * <li><code>$metric</code>: the name of the metric</li>
		 * <li><code>$value</code>: the current value</li>
		 * <li><code>$state</code>: the current state, <code>"warning"</code>, <code>"error"</code>, or
		 * <code>"ok"</code></li>
		 * <li><code>$node</code>: the name of the cluster node that has measured the value</li>
		 * <li><code>$message</code>: a text describing the state in all languages</li>
		 * </ul>
		 *
		 * <p>
		 * The expression is executed in a transaction without a user.
		 * </p>
		 */
		@Name(EXPR)
		@Mandatory
		@Label("Operation")
		Expr getExpr();

	}

	private final QueryExecutor _expr;

	/**
	 * Creates a {@link ScriptMetricAction} from configuration.
	 */
	public ScriptMetricAction(InstantiationContext context, Config config) {
		super(context, config);
		_expr = QueryExecutor.compile(config.getExpr(), List.of(METRIC, VALUE, STATE, NODE, MESSAGE));
		// There is no user.
		_expr.disableSecurity();
	}

	@Override
	public void execute(MetricAlert alert) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(I18NConstants.METRIC_ACTION__METRIC.fill(alert.title()))) {
			_expr.execute(alert.metric(), Double.valueOf(alert.value()), alert.state().getExternalName(), alert.node(),
				alert.message());
			tx.commit();
		}
	}

}
