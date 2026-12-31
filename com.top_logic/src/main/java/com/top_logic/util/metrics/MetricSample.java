/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

/**
 * Values of a series of a metric recorded during a period.
 *
 * <ul>
 * <li>Gauge: Each measurement counts once with its value.</li>
 * <li>Counter: Each step of the recording counts once with the increase during the step.</li>
 * <li>Timer: Each event counts once with its duration in seconds.</li>
 * <li>Distribution: Each event counts once with its amount.</li>
 * </ul>
 *
 * @param key
 *        The series.
 * @param count
 *        The number of values.
 * @param sum
 *        The sum of the values.
 * @param min
 *        The smallest value, <code>null</code> if it is not known, because the metric only reports totals.
 * @param max
 *        The largest value, <code>null</code> if it is not known, because the metric only reports totals.
 */
record MetricSample(MetricKey key, long count, double sum, Double min, Double max) {

	/**
	 * Creates a {@link MetricSample} for a single value.
	 */
	static MetricSample single(MetricKey key, double value) {
		return new MetricSample(key, 1, value, value, value);
	}

	/**
	 * Whether the values can be stored in a database, which has no infinite or undefined numbers.
	 */
	boolean isStorable() {
		return count > 0 && Double.isFinite(sum) && isStorable(min) && isStorable(max);
	}

	private static boolean isStorable(Double value) {
		return value == null || Double.isFinite(value);
	}

	/**
	 * All values of this and the given sample, e.g. for a longer period.
	 */
	MetricSample append(MetricSample other) {
		return new MetricSample(key, count + other.count, sum + other.sum, min(min, other.min), max(max, other.max));
	}

	/**
	 * Values of a single measurement of two parts, e.g. two memory areas used at the same time.
	 */
	MetricSample addPart(MetricSample other) {
		return single(key, sum + other.sum);
	}

	private static Double min(Double a, Double b) {
		return a == null ? b : b == null ? a : Double.valueOf(Math.min(a, b));
	}

	private static Double max(Double a, Double b) {
		return a == null ? b : b == null ? a : Double.valueOf(Math.max(a, b));
	}

}
