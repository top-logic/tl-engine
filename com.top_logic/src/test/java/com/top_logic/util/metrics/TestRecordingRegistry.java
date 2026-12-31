/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import junit.framework.TestCase;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.FunctionTimer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.step.StepRegistryConfig;

/**
 * Tests {@link RecordingRegistry}.
 */
@SuppressWarnings("javadoc")
public class TestRecordingRegistry extends TestCase {

	private static final Duration STEP = Duration.ofMinutes(1);

	private static final String METRIC = "test.metric";

	private static final String TAG = "tag";

	private static final String DETAIL_TAG = "detail";

	private final MockClock _clock = new MockClock();

	private final List<Map<MetricKey, MetricSample>> _recorded = new ArrayList<>();

	/** The details of the last step. */
	private final Map<MetricKey, MetricSample> _details = new HashMap<>();

	private final List<Long> _times = new ArrayList<>();

	private RecordingRegistry _registry;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new RecordingRegistry(_clock, new StepRegistryConfig() {
			@Override
			public String prefix() {
				return "test";
			}

			@Override
			public String get(String key) {
				return null;
			}

			@Override
			public Duration step() {
				return STEP;
			}
		}, Map.of(METRIC, new RecordingRegistry.Selection(List.of(TAG), List.of(DETAIL_TAG))), (time, samples, details) -> {
			Map<MetricKey, MetricSample> values = new HashMap<>();
			samples.forEach(sample -> assertNull(values.put(sample.key(), sample)));
			_times.add(time);
			_recorded.add(values);
			_details.clear();
			details.forEach(sample -> assertNull(_details.put(sample.key(), sample)));
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_registry.close();
		super.tearDown();
	}

	/** What is counted during a step arrives with the start time of the step, and only once. */
	public void testCounter() {
		Counter counter = Counter.builder(METRIC).register(_registry);
		counter.increment(3);

		assertSample(1, 3, 3.0, 3.0, nextStep().get(key()));
		assertEquals(0L, _times.get(0).longValue());

		assertSample(1, 0, 0.0, 0.0, nextStep().get(key()));
		assertEquals(STEP.toMillis(), _times.get(1).longValue());
	}

	/** Values of tags that are not selected are added up. */
	public void testTags() {
		Counter.builder(METRIC).tags(TAG, "a", "other", "1").register(_registry).increment(1);
		Counter.builder(METRIC).tags(TAG, "a", "other", "2").register(_registry).increment(2);
		Counter.builder(METRIC).tags(TAG, "b", "other", "1").register(_registry).increment(4);

		Map<MetricKey, MetricSample> values = nextStep();

		assertEquals(2, values.size());
		assertSample(1, 3, 3.0, 3.0, values.get(key("a")));
		assertSample(1, 4, 4.0, 4.0, values.get(key("b")));
	}

	/** The details are split by more tags and have the same sum. */
	public void testDetails() {
		Counter.builder(METRIC).tags(TAG, "a", DETAIL_TAG, "1").register(_registry).increment(1);
		Counter.builder(METRIC).tags(TAG, "a", DETAIL_TAG, "2").register(_registry).increment(2);

		assertSample(1, 3, 3.0, 3.0, nextStep().get(key("a")));
		assertEquals(2, _details.size());
		assertSample(1, 1, 1.0, 1.0, _details.get(MetricKey.create(METRIC, Map.of(TAG, "a", DETAIL_TAG, "1"))));
		assertSample(1, 2, 2.0, 2.0, _details.get(MetricKey.create(METRIC, Map.of(TAG, "a", DETAIL_TAG, "2"))));
	}

	/** Metrics that are not selected are not recorded. */
	public void testSelection() {
		Counter.builder("test.other").register(_registry).increment();
		assertEquals(Map.of(), nextStep());
	}

	/** Minimum and maximum belong to exactly one step. */
	public void testTimer() {
		Timer timer = Timer.builder(METRIC).register(_registry);
		timer.record(500, TimeUnit.MILLISECONDS);
		timer.record(2, TimeUnit.SECONDS);
		assertSample(2, 2.5, 0.5, 2.0, nextStep().get(key()));

		timer.record(1, TimeUnit.SECONDS);
		assertSample(1, 1, 1.0, 1.0, nextStep().get(key()));

		assertNull("Nothing to record without an event.", nextStep().get(key()));
	}

	public void testDistribution() {
		DistributionSummary summary = DistributionSummary.builder(METRIC).register(_registry);
		summary.record(10);
		summary.record(20);
		assertSample(2, 30, 10.0, 20.0, nextStep().get(key()));
	}

	public void testGauge() {
		AtomicLong value = new AtomicLong(5);
		Gauge.builder(METRIC, value::get).register(_registry);
		assertSample(1, 5, 5.0, 5.0, nextStep().get(key()));
		value.set(7);
		assertSample(1, 7, 7.0, 7.0, nextStep().get(key()));
	}

	public void testLongTaskTimer() {
		LongTaskTimer timer = LongTaskTimer.builder(METRIC).register(_registry);
		LongTaskTimer.Sample task = timer.start();
		assertSample(1, 1, 1.0, 1.0, nextStep().get(key()));
		task.stop();
		assertSample(1, 0, 0.0, 0.0, nextStep().get(key()));
	}

	/** A value that cannot be computed does not prevent the others. */
	public void testFailingAndUndefinedValues() {
		Gauge.builder(METRIC, () -> {
			throw new IllegalStateException("Expected failure.");
		}).tag(TAG, "failing").register(_registry);
		Gauge.builder(METRIC, () -> Double.NaN).tag(TAG, "undefined").register(_registry);
		Gauge.builder(METRIC, () -> Double.POSITIVE_INFINITY).tag(TAG, "infinite").register(_registry);
		FunctionCounter.builder(METRIC, this, self -> {
			throw new IllegalStateException("Expected failure.");
		}).tag(TAG, "counter").register(_registry);
		Gauge.builder(METRIC, () -> 1).tag(TAG, "ok").register(_registry);

		Map<MetricKey, MetricSample> values = nextStep();

		assertSample(1, 1, 1.0, 1.0, values.get(key("ok")));
		assertSample(1, 0, 0.0, 0.0, values.get(key("counter")));
		assertEquals(2, values.size());
	}

	/** Only the increase since the registration is recorded, also after a restart of the counter. */
	public void testFunctionCounter() {
		AtomicLong total = new AtomicLong(1000);
		FunctionCounter.builder(METRIC, total, AtomicLong::get).register(_registry);
		total.set(1003);
		assertSample(1, 3, 3.0, 3.0, nextStep().get(key()));

		total.set(2);
		assertSample(1, 2, 2.0, 2.0, nextStep().get(key()));
	}

	public void testFunctionTimer() {
		AtomicLong count = new AtomicLong(100);
		AtomicLong millis = new AtomicLong(100000);
		FunctionTimer.builder(METRIC, count, AtomicLong::get, x -> millis.get(), TimeUnit.MILLISECONDS)
			.register(_registry);
		count.addAndGet(2);
		millis.addAndGet(3000);
		assertSample(2, 3, null, null, nextStep().get(key()));
	}

	/** Publishing twice during a step, e.g. after a delay, records the values once. */
	public void testPublishTwice() {
		Counter counter = Counter.builder(METRIC).register(_registry);
		counter.increment(3);
		nextStep();
		_registry.publish();
		assertEquals(1, _recorded.size());
	}

	/** Closing records what was measured since the last step, without computing gauges. */
	public void testClose() {
		Counter counter = Counter.builder(METRIC).tag(TAG, "counter").register(_registry);
		Timer timer = Timer.builder(METRIC).tag(TAG, "timer").register(_registry);
		Gauge.builder(METRIC, () -> 1).tag(TAG, "gauge").register(_registry);
		counter.increment();
		nextStep();

		counter.increment(5);
		timer.record(3, TimeUnit.SECONDS);
		_registry.close();

		assertEquals(2, _recorded.size());
		assertEquals(STEP.toMillis(), _times.get(1).longValue());
		Map<MetricKey, MetricSample> values = _recorded.get(1);
		assertSample(1, 5, 5.0, 5.0, values.get(key("counter")));
		assertSample(1, 3, 3.0, 3.0, values.get(key("timer")));
		assertNull(values.get(key("gauge")));
	}

	private Map<MetricKey, MetricSample> nextStep() {
		_clock.add(STEP);
		_registry.publish();
		return _recorded.get(_recorded.size() - 1);
	}

	private static MetricKey key() {
		return MetricKey.create(METRIC, Map.of());
	}

	private static MetricKey key(String tagValue) {
		return MetricKey.create(METRIC, Map.of(TAG, tagValue));
	}

	private static void assertSample(long count, double sum, Double min, Double max, MetricSample sample) {
		assertNotNull("Nothing recorded.", sample);
		assertEquals(count, sample.count());
		assertEquals(sum, sample.sum(), 0.000001);
		assertEquals(min, sample.min());
		assertEquals(max, sample.max());
	}

}
