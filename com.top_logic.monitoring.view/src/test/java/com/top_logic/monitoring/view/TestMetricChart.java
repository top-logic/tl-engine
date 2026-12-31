/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.util.metrics.MetricDisplay;
import com.top_logic.util.metrics.MetricInfo;
import com.top_logic.util.metrics.MetricPoint;
import com.top_logic.util.metrics.MetricResolution;
import com.top_logic.util.metrics.MetricTimeline;
import com.top_logic.util.metrics.MetricsService;
import com.top_logic.util.metrics.ThresholdConfig;

/**
 * Tests {@link MetricChart} and {@link ChartPeriod}.
 */
@SuppressWarnings("javadoc")
public class TestMetricChart extends TestCase {

	private static final String METRIC = "test.metric";

	private static final long NOW = Instant.parse("2026-06-10T10:20:30Z").toEpochMilli();

	private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);

	/** Returns prepared values. */
	private static class TestingService extends MetricsService {

		final List<MetricTimeline> _history = new ArrayList<>();

		final ThresholdConfig _threshold = TypedConfiguration.newConfigItem(ThresholdConfig.class);

		TestingService() {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				TypedConfiguration.newConfigItem(MetricsService.Config.class));
		}

		void add(String node, Map<String, String> tags, MetricPoint... points) {
			_history.add(new MetricTimeline(node, METRIC, tags, MetricResolution.MINUTE, List.of(points)));
		}

		void limits(double warning, double error) {
			_threshold.update(_threshold.descriptor().getProperty(ThresholdConfig.WARNING), warning);
			_threshold.update(_threshold.descriptor().getProperty(ThresholdConfig.ERROR), error);
		}

		@Override
		public List<MetricTimeline> query(String metric, String node, long from, long to) {
			return _history.stream()
				.filter(timeline -> node == null || node.equals(timeline.node()))
				.map(timeline -> new MetricTimeline(timeline.node(), metric, timeline.tags(), timeline.resolution(),
					timeline.points().stream().filter(point -> point.time() >= from && point.time() < to).toList()))
				.toList();
		}

		@Override
		public ThresholdConfig getThreshold(String metric) {
			return _threshold.getWarning() == null ? null : _threshold;
		}
	}

	private final TestingService _service = new TestingService();

	private Map<String, Object> _result;

	/** A line for each node, never a sum of nodes; the most critical value in the head; limits. */
	public void testNodes() throws Exception {
		_service.limits(0.8, 0.95);
		_service.add("a", Map.of(), value(2, 0.5), value(1, 0.7));
		_service.add("b", Map.of(), value(2, 1.2), value(1, 0.9));

		create(MetricDisplay.PERCENT, MetricChart.MEAN, null, Map.of());

		assertEquals(List.of("Metric: a", "Metric: b", "Limit for a warning", "Limit for an error"), labels());
		assertEquals(List.of(0.5, 0.7), values(0));
		assertEquals(List.of(1.2, 0.9), values(1));
		assertEquals(0.8, values(2).get(0));
		assertEquals("warning", _result.get(MetricChart.STATE));
		assertEquals("90%", _result.get(MetricChart.VALUE));
		assertEquals("Metric: a: 70%\nMetric: b: 90%", _result.get(MetricChart.VALUES));

		create(MetricDisplay.PERCENT, MetricChart.MEAN, "a", Map.of());
		assertEquals(List.of("Metric", "Limit for a warning", "Limit for an error"), labels());
		assertEquals("ok", _result.get(MetricChart.STATE));

		// Also beyond 100 %.
		_service.add("c", Map.of(), value(1, 1.3));
		create(MetricDisplay.PERCENT, MetricChart.MEAN, null, Map.of());
		assertEquals("error", _result.get(MetricChart.STATE));
		assertEquals("130%", _result.get(MetricChart.VALUE));
	}

	/** The value of the first metric is displayed until another one reaches its limit. */
	public void testSeveralMetrics() throws Exception {
		MetricInfo used = new MetricInfo("used", ResKey.text("Used"), MetricDisplay.NUMBER, null, false, false);
		MetricInfo max = new MetricInfo("max", ResKey.text("Max"), MetricDisplay.NUMBER, null, false, false);
		Map<String, List<String>> tags = Map.of("area", List.of("heap"));
		TestingService service = new TestingService() {
			@Override
			public List<MetricTimeline> query(String metric, String node, long from, long to) {
				return List.of(new MetricTimeline("a", metric, Map.of("area", "heap"), MetricResolution.MINUTE,
					List.of(value(1, metric.equals("used") ? 5 : 100))));
			}

			@Override
			public ThresholdConfig getThreshold(String metric) {
				return metric.equals("max") ? super.getThreshold(metric) : null;
			}
		};
		ChartPeriod period = ChartPeriod.create(PeriodCounts.HOUR, Instant.ofEpochMilli(NOW), MINUTE);
		service.limits(200, 300);
		_result = new MetricChart(service, List.of(used, max), period, null, MetricChart.MEAN, tags, NOW).create();
		assertEquals("5", _result.get(MetricChart.VALUE));
		assertEquals("Without the only displayed tag value.", List.of("Used", "Max"), labels().subList(0, 2));

		service.limits(50, 300);
		_result = new MetricChart(service, List.of(used, max), period, null, MetricChart.MEAN, tags, NOW).create();
		assertEquals("100", _result.get(MetricChart.VALUE));
		assertEquals("warning", _result.get(MetricChart.STATE));
	}

	/** An old value is displayed in the chart, but it is not the current one. */
	public void testOutdated() throws Exception {
		_service.limits(1, 2);
		_service.add("a", Map.of(), value(30, 5));
		create(MetricDisplay.NUMBER, MetricChart.MEAN, null, Map.of());

		assertEquals(List.of(5.0), values(0));
		assertNull(_result.get(MetricChart.VALUE));
		assertNull(_result.get(MetricChart.STATE));
	}

	/** Totals per node, only of the selected tag values. */
	public void testEvents() throws Exception {
		_service.add("a", Map.of("level", "warn"), value(30, 3), value(2, 4));
		_service.add("a", Map.of("level", "error"), value(2, 1));
		_service.add("a", Map.of("level", "info"), value(2, 1000));
		_service.add("b", Map.of("level", "error"), value(2, 5));
		create(MetricDisplay.NUMBER, MetricChart.SUM, null, Map.of("level", List.of("warn", "error")));

		assertEquals(3, labels().size());
		assertEquals("bar", chart().get("type"));
		assertEquals("The node with the most events.", "8", _result.get(MetricChart.VALUE));
	}

	/** Several minutes of a section are averaged by the number of measurements. */
	public void testSections() throws Exception {
		_service.add("a", Map.of(), new MetricPoint(time(3), 1, 10, 10.0, 10.0),
			new MetricPoint(time(2), 3, 6, 1.0, 4.0));
		ChartPeriod day = ChartPeriod.create(PeriodCounts.DAY, Instant.ofEpochMilli(NOW), MINUTE);

		create(day, MetricDisplay.SECONDS, MetricChart.MEAN, null, Map.of());
		assertEquals(List.of(4.0), values(0));
		create(day, MetricDisplay.SECONDS, MetricChart.MAX, null, Map.of());
		assertEquals(List.of(10.0), values(0));
		create(day, MetricDisplay.SECONDS, MetricChart.COUNT, null, Map.of());
		assertEquals(List.of(4.0), values(0));
		assertEquals("4", _result.get(MetricChart.VALUE));
	}

	public void testNothingRecorded() throws Exception {
		create(MetricDisplay.NUMBER, MetricChart.MEAN, null, Map.of());
		assertEquals(List.of(), labels());
		assertNull(_result.get(MetricChart.VALUE));
	}

	public void testPeriods() {
		for (String name : List.of(PeriodCounts.HOUR, PeriodCounts.DAY, PeriodCounts.WEEK, PeriodCounts.MONTH,
			PeriodCounts.YEAR)) {
			ChartPeriod period = ChartPeriod.create(name, Instant.ofEpochMilli(NOW), MINUTE);
			int size = period.starts().size();
			assertTrue(name + ": " + size, size > 50 && size < 370);
			assertEquals(size, period.labels().size());
			assertEquals(size - 1, period.indexOf(NOW));
			assertEquals(0, period.indexOf(period.start()));
			assertEquals(-1, period.indexOf(period.start() - 1));
			assertTrue(period.end() > NOW);
		}
	}

	private void create(MetricDisplay display, String aggregation, String node, Map<String, List<String>> tags)
			throws Exception {
		create(ChartPeriod.create(PeriodCounts.HOUR, Instant.ofEpochMilli(NOW), MINUTE), display, aggregation, node,
			tags);
	}

	private void create(ChartPeriod period, MetricDisplay display, String aggregation, String node,
			Map<String, List<String>> tags) throws Exception {
		MetricInfo info = new MetricInfo(METRIC, ResKey.text("Metric"), display, null, false, false);
		_result = new MetricChart(_service, List.of(info), period, node, aggregation, tags, NOW).create();
	}

	private Map<?, ?> chart() {
		return (Map<?, ?>) _result.get(MetricChart.CHART);
	}

	private List<Map<?, ?>> datasets() {
		@SuppressWarnings("unchecked")
		List<Map<?, ?>> result = (List<Map<?, ?>>) ((Map<?, ?>) chart().get("data")).get("datasets");
		return result;
	}

	private List<?> labels() {
		return datasets().stream().map(dataset -> dataset.get("label")).toList();
	}

	/** The values that are present. */
	private List<?> values(int index) {
		return ((List<?>) datasets().get(index).get("data")).stream().filter(value -> value != null).toList();
	}

	private static MetricPoint value(int minutesAgo, double value) {
		return new MetricPoint(time(minutesAgo), 1, value, value, value);
	}

	private static long time(int minutesAgo) {
		return Math.floorDiv(NOW, MINUTE) * MINUTE - minutesAgo * MINUTE;
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestMetricChart.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
