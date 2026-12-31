/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.List;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;

/**
 * Limits for the values of a metric.
 *
 * <p>
 * If the history of the metric is split by tags, the limits apply to each part on its own. For a duration, the
 * average of a recording interval is compared, for a counter the number of events in the interval.
 * </p>
 */
public interface ThresholdConfig extends NamedConfigMandatory {

	/** @see #getWarning() */
	String WARNING = "warning";

	/** @see #getError() */
	String ERROR = "error";

	/** @see #getDirection() */
	String DIRECTION = "direction";

	/** @see #getMinDuration() */
	String MIN_DURATION = "min-duration";

	/** @see #getActions() */
	String ACTIONS = "actions";

	/**
	 * The name of a recorded metric.
	 */
	@Override
	@Label("Metric")
	String getName();

	/**
	 * The first value that causes a warning.
	 *
	 * <p>
	 * A warning is displayed in the application monitor, but the application still counts as available.
	 * </p>
	 */
	@Name(WARNING)
	Double getWarning();

	/**
	 * The first value that counts as an error.
	 *
	 * <p>
	 * An error is displayed in the application monitor. The application then no longer counts as OK for an
	 * external monitoring.
	 * </p>
	 */
	@Name(ERROR)
	Double getError();

	/**
	 * Whether high or low values are a problem.
	 */
	@Name(DIRECTION)
	Direction getDirection();

	/**
	 * For how long the limit must be exceeded.
	 *
	 * <p>
	 * A shorter peak causes neither a warning nor an error.
	 * </p>
	 */
	@Name(MIN_DURATION)
	@LongDefault(5 * 60 * 1000)
	@Format(MillisFormat.class)
	@Label("Minimum duration")
	long getMinDuration();

	/**
	 * What happens when the state of the metric changes, once when a limit is exceeded and once when the
	 * metric is back to normal.
	 */
	@Name(ACTIONS)
	@EntryTag("action")
	List<PolymorphicConfiguration<? extends MetricAction>> getActions();

	/**
	 * Values exceeding a limit.
	 */
	enum Direction implements ExternallyNamed {

		/** The limit and all higher values are a problem. */
		ABOVE("above"),

		/** The limit and all lower values are a problem. */
		BELOW("below");

		private final String _externalName;

		Direction(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}

		/**
		 * Whether the value has reached the limit.
		 */
		public boolean exceeds(double value, double limit) {
			return this == ABOVE ? value >= limit : value <= limit;
		}
	}

}
