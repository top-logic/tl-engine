/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

/**
 * Values of a metric during one period.
 *
 * @param time
 *        The start of the period in milliseconds since the epoch.
 * @param count
 *        The number of values. For a duration, this is the number of events. For all other metrics, this is
 *        the number of measurements.
 * @param sum
 *        The sum of the values, e.g. the number of events for a metric that counts events, or the total
 *        time in seconds for a duration.
 * @param min
 *        The smallest value, <code>null</code> if the metric only reports totals.
 * @param max
 *        The largest value, <code>null</code> if the metric only reports totals.
 *
 * @see MetricTimeline#points()
 */
public record MetricPoint(long time, long count, double sum, Double min, Double max) {

	/**
	 * The average of the values.
	 */
	public double mean() {
		return sum / count;
	}

}
