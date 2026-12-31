/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.util.ResKey;

/**
 * Metric defined by the application, e.g. the number of orders not yet processed.
 *
 * <p>
 * It is recorded, displayed in the dashboard and can have limits like any other metric.
 * </p>
 */
@Label("Own metric")
public abstract class CustomMetric<C extends CustomMetric.Config<?>> extends AbstractConfiguredInstance<C> {

	/**
	 * Configuration options for {@link CustomMetric}.
	 */
	public interface Config<I extends CustomMetric<?>> extends PolymorphicConfiguration<I>, NamedConfigMandatory {

		/** @see #getLabel() */
		String LABEL = "label";

		/** @see #getUnit() */
		String UNIT = "unit";

		/** @see #getInterval() */
		String INTERVAL = "interval";

		/** @see #isClusterWide() */
		String CLUSTER_WIDE = "cluster-wide";

		/**
		 * The technical name of the metric, e.g. <code>orders.open</code>.
		 *
		 * <p>
		 * The history is stored with this name. If it is changed, a new history begins.
		 * </p>
		 */
		@Override
		String getName();

		/**
		 * The name of the metric in the user interface.
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * Unit displayed after the value, e.g. <code>€</code> or <code>km</code>.
		 */
		@Name(UNIT)
		@Nullable
		String getUnit();

		/**
		 * Time between two computations of the value.
		 *
		 * <p>
		 * The value is recorded in each recording interval. A longer time is useful for an expensive
		 * computation.
		 * </p>
		 */
		@Name(INTERVAL)
		@LongDefault(60 * 1000)
		@Format(MillisFormat.class)
		@Label("Computation interval")
		long getInterval();

		/**
		 * Whether the value is the same on all nodes of a cluster, e.g. because it is computed from the data in
		 * the database.
		 *
		 * <p>
		 * The dashboard then displays the value only once, and only one node executes the actions of its
		 * limits.
		 * </p>
		 */
		@Name(CLUSTER_WIDE)
		@BooleanDefault(true)
		@Label("Same value in the whole cluster")
		boolean isClusterWide();

	}

	/**
	 * Creates a {@link CustomMetric} from configuration.
	 */
	public CustomMetric(InstantiationContext context, C config) {
		super(context, config);
		if (config.getInterval() <= 0) {
			context.error("The computation interval of the metric '" + config.getName() + "' must be positive.");
		}
	}

	/**
	 * Computes the current value.
	 *
	 * <p>
	 * Runs in a system context. A slow or failing computation has no effect on other metrics.
	 * </p>
	 *
	 * @return The value, <code>null</code> or {@link Double#NaN} if there is none at the moment.
	 */
	protected abstract Number compute() throws Exception;

	/**
	 * Description of this metric.
	 */
	final MetricInfo getInfo() {
		Config<?> config = getConfig();
		ResKey label = config.getLabel();
		return new MetricInfo(config.getName(), label == null ? ResKey.text(config.getName()) : label,
			MetricDisplay.NUMBER, StringServices.nonEmpty(config.getUnit()), true, config.isClusterWide());
	}

}
