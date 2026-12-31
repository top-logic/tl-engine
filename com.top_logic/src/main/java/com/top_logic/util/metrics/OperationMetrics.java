/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;

import com.top_logic.basic.Logger;

/**
 * Metrics of operations started by users: their number, duration and result, and those currently running.
 *
 * <p>
 * An operation is identified by the values of a fixed list of tags. The number of different operations is
 * limited, because each of them needs memory in all outputs of the metrics. All operations above the limit are
 * counted together as {@link #OTHER}.
 * </p>
 */
public class OperationMetrics {

	/** Value of all tags for the operations above the limit. */
	public static final String OTHER = "other";

	private final String _name;

	private final String _description;

	private final String _runningName;

	private final String _runningDescription;

	private final int _limit;

	private final List<String> _tagNames;

	private final Map<List<String>, Operation> _operations = new ConcurrentHashMap<>();

	private final AtomicBoolean _limitReported = new AtomicBoolean();

	/**
	 * Creates {@link OperationMetrics}.
	 *
	 * @param name
	 *        The name of the metric with the duration of the operations.
	 * @param description
	 *        Description of this metric.
	 * @param runningName
	 *        The name of the metric with the running operations, <code>null</code> to not measure them.
	 * @param runningDescription
	 *        Description of this metric.
	 * @param limit
	 *        The maximum number of different operations.
	 * @param tagNames
	 *        The names of the tags identifying an operation.
	 */
	public OperationMetrics(String name, String description, String runningName, String runningDescription, int limit,
			String... tagNames) {
		_name = name;
		_description = description;
		_runningName = runningName;
		_runningDescription = runningDescription;
		_limit = limit;
		_tagNames = List.of(tagNames);
	}

	/**
	 * The operation with the given values of the tags.
	 *
	 * <p>
	 * The metrics are registered once for each operation.
	 * </p>
	 */
	public Operation operation(String... tagValues) {
		List<String> key = List.of(tagValues);
		Operation known = _operations.get(key);
		if (known != null) {
			return known;
		}
		if (_operations.size() >= _limit) {
			if (_limitReported.compareAndSet(false, true)) {
				Logger.warn("More than " + _limit + " different operations in the metric '" + _name
					+ "'. All others are counted as '" + OTHER + "', e.g. " + key + ".", OperationMetrics.class);
			}
			key = Collections.nCopies(_tagNames.size(), OTHER);
		}
		return _operations.computeIfAbsent(key, Operation::new);
	}

	/**
	 * The operations currently running on this cluster node, the longest running first.
	 */
	public List<Running> getRunning() {
		List<Running> result = new ArrayList<>();
		for (Operation operation : _operations.values()) {
			operation.addRunning(result);
		}
		result.sort((a, b) -> Double.compare(b.seconds(), a.seconds()));
		return result;
	}

	/**
	 * An operation that is currently running.
	 *
	 * @param tags
	 *        The values of the tags identifying the operation.
	 * @param count
	 *        How many times the operation is running at the moment.
	 * @param seconds
	 *        For how long the oldest of them has been running.
	 */
	public record Running(Map<String, String> tags, int count, double seconds) {
		// Pure data.
	}

	/**
	 * Records the calls of a single operation.
	 */
	public final class Operation {

		private final Tags _tags;

		private final Timer[] _timers;

		private final LongTaskTimer _running;

		Operation(List<String> tagValues) {
			List<Tag> tags = new ArrayList<>();
			for (int n = 0; n < tagValues.size(); n++) {
				tags.add(Tag.of(_tagNames.get(n), tagValues.get(n)));
			}
			_tags = Tags.of(tags);
			_timers = Arrays.stream(OperationResult.values())
				.map(result -> Timer.builder(_name)
					.description(_description)
					.tags(_tags)
					.tag(OperationResult.TAG, result.getTagValue())
					.register(Metrics.globalRegistry))
				.toArray(Timer[]::new);
			_running = _runningName == null ? null : LongTaskTimer.builder(_runningName)
				.description(_runningDescription)
				.tags(_tags)
				.register(Metrics.globalRegistry);
		}

		/**
		 * Counts a finished call.
		 */
		public void record(long nanos, OperationResult result) {
			_timers[result.ordinal()].record(nanos, TimeUnit.NANOSECONDS);
		}

		/**
		 * Reports the operation as running.
		 *
		 * @return Ends the report.
		 */
		public Runnable start() {
			if (_running == null) {
				return () -> {
					// Not measured.
				};
			}
			LongTaskTimer.Sample sample = _running.start();
			return sample::stop;
		}

		private void addRunning(List<Running> result) {
			if (_running == null) {
				return;
			}
			int count = _running.activeTasks();
			if (count > 0) {
				Map<String, String> tags = new LinkedHashMap<>();
				_tags.forEach(tag -> tags.put(tag.getKey(), tag.getValue()));
				result.add(new Running(tags, count, _running.max(TimeUnit.SECONDS)));
			}
		}
	}

}
