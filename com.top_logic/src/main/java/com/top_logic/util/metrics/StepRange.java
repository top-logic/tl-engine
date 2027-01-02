/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.concurrent.atomic.DoubleAccumulator;
import java.util.function.Supplier;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.step.StepValue;

/**
 * Smallest and largest value recorded during a step.
 *
 * <p>
 * The maximum of the Micrometer timers fades out over several steps and would be stored for periods without
 * such a value.
 * </p>
 */
class StepRange extends StepValue<StepRange.Range> {

	/**
	 * The result of a step.
	 *
	 * @param min
	 *        The smallest value, <code>null</code> without a value.
	 * @param max
	 *        The largest value, <code>null</code> without a value.
	 */
	record Range(Double min, Double max) {

		static final Range EMPTY = new Range(null, null);

	}

	private final DoubleAccumulator _min = new DoubleAccumulator(Math::min, Double.POSITIVE_INFINITY);

	private final DoubleAccumulator _max = new DoubleAccumulator(Math::max, Double.NEGATIVE_INFINITY);

	StepRange(Clock clock, long stepMillis) {
		super(clock, stepMillis);
	}

	void record(double value) {
		_min.accumulate(value);
		_max.accumulate(value);
	}

	@Override
	protected Supplier<Range> valueSupplier() {
		return () -> {
			double min = _min.getThenReset();
			double max = _max.getThenReset();
			return new Range(finite(min), finite(max));
		};
	}

	private static Double finite(double value) {
		return Double.isFinite(value) ? Double.valueOf(value) : null;
	}

	@Override
	protected Range noValue() {
		return Range.EMPTY;
	}

	/** Ends the current step before its time. */
	void closingRollover() {
		_closingRollover();
	}

}
