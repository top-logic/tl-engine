/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import com.top_logic.basic.Logger;
import com.top_logic.basic.sched.DaemonThreadFactory;
import com.top_logic.basic.thread.ThreadContext;

/**
 * Computes the values of the {@link CustomMetric}s in the background.
 *
 * <p>
 * Each computation has a thread of its own, so that a slow one does not delay the others.
 * </p>
 */
class CustomMetrics implements MeterBinder, AutoCloseable {

	private static final String SCHEDULER_THREAD = "metrics-scheduler";

	private static final String COMPUTATION_THREAD = "metrics-computation";

	private final List<Value> _values = new ArrayList<>();

	private final ScheduledExecutorService _scheduler;

	private final ExecutorService _computations;

	/**
	 * Creates {@link CustomMetrics}.
	 */
	CustomMetrics(List<CustomMetric<?>> metrics) {
		_scheduler = Executors.newSingleThreadScheduledExecutor(threads(SCHEDULER_THREAD));
		_computations = Executors.newCachedThreadPool(threads(COMPUTATION_THREAD));
		for (CustomMetric<?> metric : metrics) {
			_values.add(new Value(metric));
		}
	}

	private static ThreadFactory threads(String name) {
		return DaemonThreadFactory.daemonThreadFactory(action -> new Thread(action, name));
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		for (Value value : _values) {
			CustomMetric.Config<?> config = value._metric.getConfig();
			Gauge.builder(config.getName(), value::get).baseUnit(config.getUnit()).register(registry);
			_scheduler.scheduleAtFixedRate(value::update, 0, config.getInterval(), TimeUnit.MILLISECONDS);
		}
	}

	@Override
	public void close() {
		_scheduler.shutdownNow();
		_computations.shutdownNow();
	}

	/**
	 * The last value of a metric.
	 */
	private final class Value {

		final CustomMetric<?> _metric;

		private final AtomicBoolean _running = new AtomicBoolean();

		private volatile double _value = Double.NaN;

		private volatile long _computedAt;

		/** Whether the last computation has failed. */
		private boolean _failed;

		Value(CustomMetric<?> metric) {
			_metric = metric;
		}

		/** The last value, {@link Double#NaN} if it is too old, because the computation does not end. */
		double get() {
			long age = System.nanoTime() - _computedAt;
			long maxAge = TimeUnit.MILLISECONDS.toNanos(2 * _metric.getConfig().getInterval()) + TimeUnit.MINUTES.toNanos(1);
			return age > maxAge ? Double.NaN : _value;
		}

		void update() {
			if (_running.compareAndSet(false, true)) {
				_computations.execute(() -> {
					try {
						compute();
					} finally {
						_running.set(false);
					}
				});
			}
		}

		private void compute() {
			double value;
			try {
				Number result = ThreadContext.inSystemContext(CustomMetrics.class, _metric::compute);
				value = result == null ? Double.NaN : result.doubleValue();
				_failed = false;
			} catch (Throwable ex) {
				value = Double.NaN;
				if (!_failed && !_scheduler.isShutdown()) {
					_failed = true;
					Logger.error("Failed to compute the metric '" + _metric.getConfig().getName()
						+ "'. It has no value until the computation succeeds again.", ex, CustomMetrics.class);
				}
			}
			_computedAt = System.nanoTime();
			_value = value;
		}

	}

}
