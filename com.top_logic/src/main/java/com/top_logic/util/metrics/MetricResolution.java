/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.concurrent.TimeUnit;

/**
 * Length of the periods, for which {@link MetricHistory} stores the values of a metric.
 *
 * <p>
 * Periods begin at multiples of their length since the epoch. They depend neither on the time zone nor on
 * daylight saving time.
 * </p>
 */
public enum MetricResolution {

	/** One value for each minute. */
	MINUTE(TimeUnit.MINUTES.toMillis(1)),

	/** One value for each hour. */
	HOUR(TimeUnit.HOURS.toMillis(1));

	private final long _millis;

	MetricResolution(long millis) {
		_millis = millis;
	}

	/**
	 * The length of a period in milliseconds.
	 */
	public long getMillis() {
		return _millis;
	}

	/**
	 * The start of the period containing the given time.
	 *
	 * @param time
	 *        Milliseconds since the epoch.
	 */
	public long floor(long time) {
		return Math.floorDiv(time, _millis) * _millis;
	}

}
