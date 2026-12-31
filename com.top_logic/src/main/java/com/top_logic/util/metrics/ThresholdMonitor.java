/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sched.DaemonThreadFactory;
import com.top_logic.basic.thread.ThreadContext;

/**
 * Compares recorded values with the configured limits and runs actions when the {@link MetricState} changes.
 *
 * <p>
 * The states are kept in memory. After a restart, a value that is still outside its limits is reported again.
 * </p>
 */
class ThresholdMonitor implements AutoCloseable {

	private static final String ACTION_THREAD = "metrics-action";

	private static final long STOP_TIMEOUT_SECONDS = 5;

	private final Map<String, Threshold> _thresholds = new TreeMap<>();

	private final Map<MetricKey, Status> _status = new ConcurrentHashMap<>();

	private final long _interval;

	private final String _node;

	private final Map<String, MetricInfo> _infos;

	private final Predicate<String> _reports;

	/** A slow action must not delay the recording. */
	private final ExecutorService _executor = Executors.newSingleThreadExecutor(
		DaemonThreadFactory.daemonThreadFactory(action -> new Thread(action, ACTION_THREAD)));

	/**
	 * Creates a {@link ThresholdMonitor}.
	 *
	 * @param interval
	 *        Milliseconds between two calls of {@link #check(long, Collection)}.
	 * @param node
	 *        The name of the cluster node.
	 * @param infos
	 *        The recorded metrics by name.
	 * @param reports
	 *        Whether this cluster node runs the actions of the metric with the given name. Called in the
	 *        system context.
	 */
	ThresholdMonitor(InstantiationContext context, Collection<ThresholdConfig> configs, long interval, String node,
			Map<String, MetricInfo> infos, Predicate<String> reports) {
		_interval = interval;
		_node = node;
		_infos = infos;
		_reports = reports;
		for (ThresholdConfig config : configs) {
			Double warning = config.getWarning();
			Double error = config.getError();
			if (warning == null && error == null) {
				context.error("No limit for the metric '" + config.getName() + "'.");
			} else if (warning != null && error != null && warning.doubleValue() != error.doubleValue()
				&& config.getDirection().exceeds(warning, error)) {
				context.error("The limit for a warning of the metric '" + config.getName()
					+ "' is only reached after the one for an error.");
			} else if (!infos.containsKey(config.getName())) {
				Logger.error("The limits of the metric '" + config.getName()
					+ "' have no effect, because it is not recorded.", ThresholdMonitor.class);
			} else {
				_thresholds.put(config.getName(),
					new Threshold(config, TypedConfiguration.getInstanceList(context, config.getActions())));
			}
		}
	}

	/**
	 * Compares the values of a recording interval with the limits.
	 *
	 * @param time
	 *        The start of the interval.
	 */
	void check(long time, Collection<MetricSample> samples) {
		long end = time + _interval;
		Set<MetricKey> present = new HashSet<>();
		for (MetricSample sample : samples) {
			MetricKey key = sample.key();
			Threshold threshold = _thresholds.get(key.metric());
			if (threshold == null) {
				continue;
			}
			present.add(key);
			Status status = _status.computeIfAbsent(key, any -> new Status(threshold));
			update(key, status, time, end, sample.sum() / sample.count());
		}
		_status.forEach((key, status) -> {
			// A single failed measurement is no reason to end an alert.
			if (!present.contains(key) && end - status._lastSeen >= status._threshold.config().getMinDuration()) {
				_status.remove(key);
				if (status._state != MetricState.OK) {
					change(key, status, MetricState.OK);
				}
			}
		});
	}

	private void update(MetricKey key, Status status, long time, long end, double value) {
		ThresholdConfig config = status._threshold.config();
		status._value = value;
		status._lastSeen = end;
		status._warningSince = since(status._warningSince, config, config.getWarning(), value, time);
		status._errorSince = since(status._errorSince, config, config.getError(), value, time);

		MetricState state = isOver(status._errorSince, config, end) ? MetricState.ERROR
			: isOver(status._warningSince, config, end) ? MetricState.WARNING
			: MetricState.OK;
		// An error that has become a mere warning did last long enough.
		if (state == MetricState.OK && status._state != MetricState.OK && status._warningSince != null) {
			state = MetricState.WARNING;
		}
		if (state != status._state) {
			change(key, status, state);
		}
	}

	private static Long since(Long before, ThresholdConfig config, Double limit, double value, long time) {
		if (limit == null || !config.getDirection().exceeds(value, limit)) {
			return null;
		}
		return before == null ? Long.valueOf(time) : before;
	}

	private static boolean isOver(Long since, ThresholdConfig config, long now) {
		return since != null && now - since >= config.getMinDuration();
	}

	private void change(MetricKey key, Status status, MetricState state) {
		status._former = status._state;
		status._state = state;

		List<MetricAction> actions = status._threshold.actions();
		if (actions.isEmpty()) {
			return;
		}
		MetricAlert alert = alert(key, status);
		_executor.execute(() -> run(actions, alert));
	}

	private void run(List<MetricAction> actions, MetricAlert alert) {
		if (!isReporting(alert.metric())) {
			return;
		}
		for (MetricAction action : actions) {
			try {
				ThreadContext.inSystemContext(ThresholdMonitor.class, () -> {
					action.execute(alert);
					return null;
				});
			} catch (Throwable ex) {
				Logger.error("Action failed for the metric '" + alert.metric() + "' in state '"
					+ alert.state().getExternalName() + "'.", ex, ThresholdMonitor.class);
			}
		}
	}

	/** Asking the cluster for its active nodes needs an interaction. */
	private boolean isReporting(String metric) {
		try {
			return ThreadContext.inSystemContext(ThresholdMonitor.class,
				() -> Boolean.valueOf(_reports.test(metric))).booleanValue();
		} catch (Throwable ex) {
			Logger.error("Cannot determine whether this node runs the actions of the metric '" + metric
				+ "'. Running them.", ex, ThresholdMonitor.class);
			return true;
		}
	}

	private MetricAlert alert(MetricKey key, Status status) {
		MetricInfo info = _infos.get(key.metric());
		ThresholdConfig config = status._threshold.config();
		MetricState state = status._state;
		Double limit = state == MetricState.OK ? null
			: state == MetricState.ERROR ? config.getError() : config.getWarning();
		return new MetricAlert(info, key.tags(), status._value, limit, state, status._former, _node);
	}

	/**
	 * The current states of all metrics with limits, that have been measured.
	 */
	List<MetricAlert> getStates() {
		List<MetricAlert> result = new ArrayList<>();
		_thresholds.keySet().forEach(metric -> _status.forEach((key, status) -> {
			if (key.metric().equals(metric)) {
				result.add(alert(key, status));
			}
		}));
		return result;
	}

	/**
	 * Waits until all actions started before have ended.
	 */
	void awaitActions() throws InterruptedException, ExecutionException {
		_executor.submit(() -> {
			// Only marks the position in the queue.
		}).get();
	}

	/**
	 * The limits of a metric, <code>null</code> without limits.
	 */
	ThresholdConfig getThreshold(String metric) {
		Threshold threshold = _thresholds.get(metric);
		return threshold == null ? null : threshold.config();
	}

	@Override
	public void close() {
		_executor.shutdown();
		try {
			if (!_executor.awaitTermination(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				_executor.shutdownNow();
			}
		} catch (InterruptedException ex) {
			_executor.shutdownNow();
			Thread.currentThread().interrupt();
		}
	}

	private record Threshold(ThresholdConfig config, List<MetricAction> actions) {
		// Pure data.
	}

	/**
	 * State of a metric. Modified only by the recorder, but read by all threads.
	 */
	private static final class Status {

		final Threshold _threshold;

		volatile double _value;

		volatile MetricState _state = MetricState.OK;

		volatile MetricState _former = MetricState.OK;

		long _lastSeen;

		/** Start of the first interval that has reached the limit without interruption, or <code>null</code>. */
		Long _warningSince;

		/** @see #_warningSince */
		Long _errorSince;

		Status(Threshold threshold) {
			_threshold = threshold;
		}

	}

}
