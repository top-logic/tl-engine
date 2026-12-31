/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;

import com.top_logic.basic.Logger;

/**
 * Total increase of a function since the creation of this object.
 *
 * <p>
 * Protects the recording from a function reporting a total:
 * </p>
 *
 * <ul>
 * <li>What was counted before the recording started, is not reported as an increase.</li>
 * <li>A function that starts again at zero does not lead to a negative increase.</li>
 * <li>A function that fails, or is still being computed by another thread, does not change the total.</li>
 * </ul>
 */
class IncreasingFunction<T> implements ToDoubleFunction<T> {

	private final String _metric;

	private final ToDoubleFunction<T> _function;

	private final BooleanSupplier _stopped;

	private final Lock _lock = new ReentrantLock();

	private double _last = Double.NaN;

	private volatile double _total;

	private boolean _failed;

	/**
	 * Creates an {@link IncreasingFunction}.
	 *
	 * @param metric
	 *        The name of the metric for messages.
	 * @param function
	 *        The function reporting a total.
	 * @param stopped
	 *        Whether the function must not be called any more.
	 */
	IncreasingFunction(String metric, ToDoubleFunction<T> function, BooleanSupplier stopped) {
		_metric = metric;
		_function = function;
		_stopped = stopped;
	}

	@Override
	public double applyAsDouble(T obj) {
		if (!_stopped.getAsBoolean() && _lock.tryLock()) {
			try {
				update(_function.applyAsDouble(obj));
				_failed = false;
			} catch (RuntimeException | LinkageError ex) {
				if (!_failed) {
					_failed = true;
					Logger.error("Failed to compute the metric '" + _metric + "'.", ex, IncreasingFunction.class);
				}
			} finally {
				_lock.unlock();
			}
		}
		return _total;
	}

	private void update(double current) {
		if (!Double.isFinite(current)) {
			return;
		}
		if (!Double.isNaN(_last)) {
			_total += current >= _last ? current - _last : current;
		}
		_last = current;
	}

}
