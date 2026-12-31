/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.monitoring.view;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.monitoring.view.MonitorFunctions;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.metrics.MetricsService;

/**
 * Test of {@link MonitorFunctions} with the metrics recorded by the running {@link MetricsService}.
 */
@SuppressWarnings("javadoc")
public class TestMonitorFunctions extends TestCase {

	private static final String MEMORY = "jvm.memory.used";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		awaitRecording();
	}

	/** Waits until values have been recorded. */
	public static void awaitRecording() throws Exception {
		CountDownLatch recorded = new CountDownLatch(2);
		Runnable listener = recorded::countDown;
		MetricsService.addRecordingListener(listener);
		try {
			assertTrue("Metrics are recorded each second.", recorded.await(30, TimeUnit.SECONDS));
		} finally {
			MetricsService.removeRecordingListener(listener);
		}
	}

	public void testHistory() throws Exception {
		List<Map<String, Object>> history = inContext(() -> MonitorFunctions.metricHistory(MEMORY, null, null, null));

		assertEquals("Heap and other memory.", 2, history.size());
		for (Map<String, Object> entry : history) {
			assertEquals(MetricsService.getInstance().getNode(), entry.get(MonitorFunctions.NODE));
			assertTrue(((Map<?, ?>) entry.get(MonitorFunctions.TAGS)).containsKey("area"));
			List<?> points = (List<?>) entry.get(MonitorFunctions.POINTS);
			Map<?, ?> point = (Map<?, ?>) points.get(points.size() - 1);
			assertTrue(point.get(MonitorFunctions.TIME) instanceof Date);
			double mean = (Double) point.get(MonitorFunctions.MEAN);
			assertTrue(mean > 0 && (Double) point.get(MonitorFunctions.MIN) <= mean
				&& mean <= (Double) point.get(MonitorFunctions.MAX));
		}

		assertEquals("Nothing from another node.", List.of(),
			inContext(() -> MonitorFunctions.metricHistory(MEMORY, null, null, "other")));
		try {
			inContext(() -> MonitorFunctions.metricHistory("unknown", null, null, null));
			fail("Error expected.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	public void testMetrics() throws Exception {
		List<Map<String, Object>> metrics = inContext(() -> MonitorFunctions.metrics());
		Map<String, Object> memory = metrics.stream()
			.filter(metric -> MEMORY.equals(metric.get(MonitorFunctions.NAME))).findFirst().get();
		assertEquals(Boolean.FALSE, memory.get(MonitorFunctions.CUSTOM));
		assertEquals(List.of(MetricsService.getInstance().getNode()),
			inContext(() -> MonitorFunctions.metricNodes("hour")));
	}

	public void testChart() throws Exception {
		Map<String, Object> result = inContext(
			() -> MonitorFunctions.metricChart(List.of(MEMORY, "jvm.memory.committed"), "hour", null, "mean",
				Map.of("area", List.of("heap"))));
		Map<?, ?> data = (Map<?, ?>) ((Map<?, ?>) result.get("chart")).get("data");
		assertEquals(2, ((List<?>) data.get("datasets")).size());
		assertTrue(((String) result.get("value")).endsWith("MB"));
	}

	public void testCommands() throws Exception {
		assertEquals(List.of(), inContext(() -> MonitorFunctions.slowCommands("day", null)));
		assertEquals(List.of(), inContext(() -> MonitorFunctions.runningCommands()));
	}

	private interface Call<T> {
		T run();
	}

	private static <T> T inContext(Call<T> call) throws Exception {
		return ThreadContext.inSystemContext(TestMonitorFunctions.class, () -> call.run());
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestMonitorFunctions.class,
			ResourcesModule.Module.INSTANCE, MetricsService.Module.INSTANCE));
	}

}
