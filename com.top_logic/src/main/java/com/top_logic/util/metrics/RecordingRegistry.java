/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToLongFunction;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.core.instrument.distribution.pause.PauseDetector;
import io.micrometer.core.instrument.step.StepDistributionSummary;
import io.micrometer.core.instrument.step.StepMeterRegistry;
import io.micrometer.core.instrument.step.StepRegistryConfig;
import io.micrometer.core.instrument.step.StepTimer;

/**
 * {@link MeterRegistry} that passes the values of selected metrics to a {@link Recorder} in regular steps.
 *
 * <p>
 * Metrics that are not selected cause no effort.
 * </p>
 */
class RecordingRegistry extends StepMeterRegistry {

	/**
	 * Receiver of the values.
	 */
	interface Recorder {

		/**
		 * Processes the values of a step.
		 *
		 * @param time
		 *        The start of the step in milliseconds since the epoch.
		 * @param samples
		 *        The values, at most one entry for each {@link MetricSample#key()}.
		 * @param details
		 *        The same values split by the {@link Selection#detailTags()}, only of metrics having such tags.
		 */
		void record(long time, Collection<MetricSample> samples, Collection<MetricSample> details);

	}

	/**
	 * How a metric is recorded.
	 *
	 * @param tags
	 *        The names of the tags, by which the metric is split.
	 * @param detailTags
	 *        The names of the tags, by which the metric is split in addition for the details, empty for a metric
	 *        without details.
	 */
	record Selection(List<String> tags, List<String> detailTags) {

		/** Records a metric without details. */
		Selection(String... tags) {
			this(List.of(tags), List.of());
		}

	}

	private static final String EVALUATOR_THREAD = "metrics-evaluator";

	private static final long EVALUATION_PATIENCE = 500;

	private static final long EVALUATION_TIMEOUT = 5000;

	private final long _stepMillis;

	private final Map<String, Selection> _selection;

	private final Recorder _recorder;

	private final ConcurrentEvaluator<Meter.Id, Double> _gauges =
		new ConcurrentEvaluator<>(EVALUATOR_THREAD, EVALUATION_PATIENCE, EVALUATION_TIMEOUT);

	/** Number of the last step passed to the {@link Recorder}. */
	private final AtomicLong _lastStep;

	private volatile boolean _closing;

	/**
	 * Creates a {@link RecordingRegistry}.
	 *
	 * @param clock
	 *        The clock defining the steps.
	 * @param config
	 *        The length of the steps.
	 * @param selection
	 *        The names of the metrics to record, and for each of them how it is split.
	 * @param recorder
	 *        The receiver of the values.
	 */
	RecordingRegistry(Clock clock, StepRegistryConfig config, Map<String, Selection> selection,
			Recorder recorder) {
		super(config, clock);
		_stepMillis = config.step().toMillis();
		_selection = selection;
		_recorder = recorder;
		_lastStep = new AtomicLong(currentStep() - 1);
		config().meterFilter(MeterFilter.denyUnless(id -> selection.containsKey(id.getName())));
	}

	private long currentStep() {
		return Math.floorDiv(clock.wallTime(), _stepMillis);
	}

	@Override
	protected TimeUnit getBaseTimeUnit() {
		return TimeUnit.SECONDS;
	}

	@Override
	protected Timer newTimer(Meter.Id id, DistributionStatisticConfig config, PauseDetector pauseDetector) {
		return new RangeTimer(id, clock, config, pauseDetector, getBaseTimeUnit(), _stepMillis);
	}

	@Override
	protected DistributionSummary newDistributionSummary(Meter.Id id, DistributionStatisticConfig config,
			double scale) {
		return new RangeSummary(id, clock, config, scale, _stepMillis);
	}

	@Override
	protected <T> FunctionCounter newFunctionCounter(Meter.Id id, T obj, ToDoubleFunction<T> countFunction) {
		return super.newFunctionCounter(id, obj, increase(id, obj, countFunction));
	}

	@Override
	protected <T> FunctionTimer newFunctionTimer(Meter.Id id, T obj, ToLongFunction<T> countFunction,
			ToDoubleFunction<T> totalTimeFunction, TimeUnit totalTimeFunctionUnit) {
		IncreasingFunction<T> count = increase(id, obj, countFunction::applyAsLong);
		IncreasingFunction<T> totalTime = increase(id, obj, totalTimeFunction);
		return super.newFunctionTimer(id, obj, value -> (long) count.applyAsDouble(value), totalTime,
			totalTimeFunctionUnit);
	}

	private <T> IncreasingFunction<T> increase(Meter.Id id, T obj, ToDoubleFunction<T> function) {
		IncreasingFunction<T> result = new IncreasingFunction<>(id.getName(), function, () -> _closing);
		// What was counted before does not belong to the first step.
		result.applyAsDouble(obj);
		return result;
	}

	@Override
	protected void publish() {
		long step = currentStep() - 1;
		if (step == _lastStep.get()) {
			if (!_closing) {
				// Late, e.g. because the recorder was blocked. The values are recorded already.
				return;
			}
			// All complete steps have been recorded. These are the values of the one just started.
			step++;
		}
		_lastStep.set(step);
		Samples samples = samples();
		_recorder.record(step * _stepMillis, samples._values.values(), samples._details.values());
	}

	private Samples samples() {
		Samples result = new Samples();
		Map<Meter.Id, Supplier<Double>> gauges = new LinkedHashMap<>();
		for (Meter meter : getMeters()) {
			if (meter instanceof Gauge gauge) {
				gauges.put(meter.getId(), gauge::value);
			} else if (meter instanceof LongTaskTimer timer) {
				gauges.put(meter.getId(), () -> Double.valueOf(timer.activeTasks()));
			} else if (meter instanceof Counter counter) {
				result.addPart(meter.getId(), counter.count());
			} else if (meter instanceof FunctionCounter counter) {
				result.addPart(meter.getId(), counter.count());
			} else if (meter instanceof RangeTimer timer) {
				StepRange.Range range = timer.range();
				result.append(meter.getId(), key -> new MetricSample(key, timer.count(), timer.totalTime(TimeUnit.SECONDS),
					range.min(), range.max()));
			} else if (meter instanceof RangeSummary summary) {
				StepRange.Range range = summary.range();
				result.append(meter.getId(), key -> new MetricSample(key, summary.count(), summary.totalAmount(),
					range.min(), range.max()));
			} else if (meter instanceof FunctionTimer timer) {
				result.append(meter.getId(), key -> new MetricSample(key, Math.round(timer.count()),
					timer.totalTime(TimeUnit.SECONDS), null, null));
			}
		}

		if (!_closing) {
			_gauges.evaluate(gauges).forEach((id, value) -> result.addPart(id, value));
		}
		return result;
	}

	/**
	 * The values of a step.
	 */
	private final class Samples {

		final Map<MetricKey, MetricSample> _values = new LinkedHashMap<>();

		final Map<MetricKey, MetricSample> _details = new LinkedHashMap<>();

		void addPart(Meter.Id id, double value) {
			add(id, key -> MetricSample.single(key, value), MetricSample::addPart);
		}

		void append(Meter.Id id, Function<MetricKey, MetricSample> sample) {
			add(id, sample, MetricSample::append);
		}

		private void add(Meter.Id id, Function<MetricKey, MetricSample> sample,
				BinaryOperator<MetricSample> combination) {
			Selection selection = _selection.get(id.getName());
			add(_values, sample.apply(key(id, selection.tags())), combination);
			if (!selection.detailTags().isEmpty()) {
				List<String> tags = new ArrayList<>(selection.tags());
				tags.addAll(selection.detailTags());
				add(_details, sample.apply(key(id, tags)), combination);
			}
		}

		private void add(Map<MetricKey, MetricSample> result, MetricSample sample,
				BinaryOperator<MetricSample> combination) {
			if (sample.isStorable()) {
				result.merge(sample.key(), sample, combination);
			}
		}

		private MetricKey key(Meter.Id id, List<String> tagNames) {
			Map<String, String> tags = new HashMap<>();
			for (String name : tagNames) {
				String value = id.getTag(name);
				if (value != null) {
					tags.put(name, value);
				}
			}
			return MetricKey.create(id.getName(), tags);
		}

	}

	/**
	 * Records what has been measured since the last step, and stops the recording.
	 *
	 * <p>
	 * The current values of gauges are not computed any more.
	 * </p>
	 */
	@Override
	public void close() {
		_closing = true;
		_gauges.close();
		super.close();
	}

	/**
	 * {@link StepTimer} with exact minimum and maximum of the step.
	 */
	private static final class RangeTimer extends StepTimer {

		private final StepRange _range;

		RangeTimer(Id id, Clock clock, DistributionStatisticConfig config, PauseDetector pauseDetector,
				TimeUnit baseTimeUnit, long stepMillis) {
			super(id, clock, config, pauseDetector, baseTimeUnit, stepMillis, false);
			_range = new StepRange(clock, stepMillis);
		}

		@Override
		protected void recordNonNegative(long amount, TimeUnit unit) {
			super.recordNonNegative(amount, unit);
			_range.record(unit.toNanos(amount) / (double) TimeUnit.SECONDS.toNanos(1));
		}

		@Override
		public long count() {
			// Called at the start of each step.
			_range.poll();
			return super.count();
		}

		/** The durations of the last step in seconds. */
		StepRange.Range range() {
			return _range.poll();
		}

		@Override
		public void _closingRollover() {
			super._closingRollover();
			_range.closingRollover();
		}
	}

	/**
	 * {@link StepDistributionSummary} with exact minimum and maximum of the step.
	 */
	private static final class RangeSummary extends StepDistributionSummary {

		private final StepRange _range;

		RangeSummary(Id id, Clock clock, DistributionStatisticConfig config, double scale, long stepMillis) {
			super(id, clock, config, scale, stepMillis, false);
			_range = new StepRange(clock, stepMillis);
		}

		@Override
		protected void recordNonNegative(double amount) {
			super.recordNonNegative(amount);
			_range.record(amount);
		}

		@Override
		public long count() {
			// Called at the start of each step.
			_range.poll();
			return super.count();
		}

		/** The amounts of the last step. */
		StepRange.Range range() {
			return _range.poll();
		}

		@Override
		public void _closingRollover() {
			super._closingRollover();
			_range.closingRollover();
		}
	}

}
