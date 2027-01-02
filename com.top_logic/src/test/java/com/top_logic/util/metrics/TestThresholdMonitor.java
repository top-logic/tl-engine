/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.util.metrics.ThresholdConfig.Direction;
import com.top_logic.util.monitor.MonitorMessage;
import com.top_logic.util.monitor.MonitorMessage.Status;
import com.top_logic.util.monitor.MonitorResult;

/**
 * Tests {@link ThresholdMonitor}.
 */
@SuppressWarnings("javadoc")
public class TestThresholdMonitor extends TestCase {

	private static final String METRIC = "test.usage";

	private static final MetricInfo INFO =
		new MetricInfo(METRIC, ResKey.text("Usage"), MetricDisplay.PERCENT, null, false, false);

	private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);

	private static final MetricKey KEY = MetricKey.create(METRIC, Map.of());

	private static final List<MetricAlert> ALERTS = Collections.synchronizedList(new ArrayList<>());

	private ThresholdMonitor _monitor;

	private long _time;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ALERTS.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		if (_monitor != null) {
			_monitor.close();
		}
		super.tearDown();
	}

	/** A peak shorter than the minimum duration has no effect. */
	public void testShortPeak() throws Exception {
		start(config(0.8, 0.95, Direction.ABOVE));
		values(0.5, 0.99, 0.99, 0.99, 0.99, 0.5, 0.99, 0.99, 0.99, 0.99);
		assertState(MetricState.OK);
		assertAlerts();
	}

	/** Each change of the state runs the actions once, although one of them fails. */
	public void testExceedAndReturn() throws Exception {
		start(config(0.8, 0.95, Direction.ABOVE));
		values(0.85, 0.85, 0.85, 0.85);
		assertState(MetricState.OK);
		values(0.85, 0.85);
		assertState(MetricState.WARNING);
		values(0.95, 0.96, 0.97, 0.98);
		assertState(MetricState.WARNING);
		values(0.99, 0.99);
		assertState(MetricState.ERROR);
		values(0.9, 0.9);
		assertState(MetricState.WARNING);
		values(0.1, 0.1);
		assertState(MetricState.OK);
		assertAlerts(MetricState.WARNING, MetricState.ERROR, MetricState.WARNING, MetricState.OK);

		MetricAlert error = ALERTS.get(1);
		assertEquals(METRIC, error.metric());
		assertEquals(MetricState.WARNING, error.former());
		assertEquals(0.99, error.value());
		assertEquals("node", error.node());
		assertNull(ALERTS.get(3).limit());
	}

	/** A pool lending more connections than intended has a usage of more than 100 %. */
	public void testMoreThanFull() throws Exception {
		start(config(0.8, 0.95, Direction.ABOVE));
		values(1.3, 1.5, 1.3, 1.5, 1.3);
		assertState(MetricState.ERROR);
		assertAlerts(MetricState.ERROR);
	}

	/** A limit for an error does not need one for a warning. */
	public void testErrorOnly() throws Exception {
		start(config(null, 1.0, Direction.ABOVE));
		values(1, 1, 1, 1);
		assertState(MetricState.OK);
		values(1);
		assertState(MetricState.ERROR);
		values(0);
		assertState(MetricState.OK);
	}

	public void testBelow() throws Exception {
		start(config(10.0, 5.0, Direction.BELOW));
		values(11, 11, 11, 11, 11);
		assertState(MetricState.OK);
		values(10, 10, 10, 10, 10);
		assertState(MetricState.WARNING);
		values(5, 4, 3, 2, 1);
		assertState(MetricState.ERROR);
	}

	/** A single missing value does not end an alert, a permanently missing one does. */
	public void testMissingValue() throws Exception {
		start(config(0.8, 0.95, Direction.ABOVE));
		values(1, 1, 1, 1, 1);
		step(List.of());
		assertState(MetricState.ERROR);
		values(1);
		assertAlerts(MetricState.ERROR);
		for (int n = 0; n < 5; n++) {
			step(List.of());
		}
		assertEquals(List.of(), _monitor.getStates());
		assertAlerts(MetricState.ERROR, MetricState.OK);
	}

	/** If the active nodes are unknown, an action rather runs twice than not at all. */
	public void testUnknownNodes() throws Exception {
		start(metric -> {
			throw new IllegalStateException("Test: no active nodes.");
		}, config(0.8, 0.95, Direction.ABOVE));
		values(1, 1, 1, 1, 1);
		assertAlerts(MetricState.ERROR);
	}

	/** Each part of a split metric has a state of its own. */
	public void testTags() throws Exception {
		start(config(0.8, 0.95, Direction.ABOVE));
		MetricKey first = MetricKey.create(METRIC, Map.of("pool", "first"));
		MetricKey second = MetricKey.create(METRIC, Map.of("pool", "second"));
		for (int n = 0; n < 5; n++) {
			step(List.of(MetricSample.single(first, 0.1), MetricSample.single(second, 1)));
		}
		assertAlerts(MetricState.ERROR);
		assertEquals(Map.of("pool", "second"), ALERTS.get(0).tags());
	}

	/** Only the node responsible for the metric runs the actions, but all know the state. */
	public void testOtherNode() throws Exception {
		start(false, config(0.8, 0.95, Direction.ABOVE));
		values(1, 1, 1, 1, 1);
		assertState(MetricState.ERROR);
		assertAlerts();
	}

	public void testInvalidLimits() throws Exception {
		for (ThresholdConfig config : List.of(config(null, null, Direction.ABOVE), config(0.9, 0.8, Direction.ABOVE),
			config(5.0, 10.0, Direction.BELOW))) {
			try {
				start(config);
			} catch (RuntimeException ex) {
				continue;
			}
			fail("Invalid limits accepted.");
		}
	}

	/** Only an error makes the application unavailable for an external monitoring. */
	public void testMonitorResult() {
		MonitorResult warning = new MonitorResult();
		warning.addMessage(message(MetricState.WARNING));
		assertTrue(warning.isOK());

		MonitorResult error = new MonitorResult();
		error.addMessage(message(MetricState.ERROR));
		assertFalse(error.isOK());
	}

	private static MonitorMessage message(MetricState state) {
		MetricAlert alert = new MetricAlert(INFO, Map.of("pool", "a"), 1.3, 0.95, state, MetricState.OK, "node");
		MonitorMessage result = MetricsMonitor.message(alert, new MetricsMonitor());
		for (String part : List.of("Usage", "(a)", MetricDisplay.PERCENT.format(1.3), MetricDisplay.PERCENT.format(0.95))) {
			assertTrue(result.getMessage(), result.getMessage().contains(part));
		}
		assertEquals(state == MetricState.ERROR ? Status.ERROR : Status.INFO, result.getType());
		return result;
	}

	private void values(double... values) {
		for (double value : values) {
			step(List.of(MetricSample.single(KEY, value)));
		}
	}

	private void step(List<MetricSample> samples) {
		_monitor.check(_time, samples);
		_time += MINUTE;
	}

	private void assertState(MetricState expected) {
		assertEquals(expected, _monitor.getStates().get(0).state());
	}

	/** Waits for the actions, too. */
	private void assertAlerts(MetricState... expected) throws Exception {
		_monitor.awaitActions();
		assertEquals(List.of(expected), ALERTS.stream().map(MetricAlert::state).toList());
	}

	private void start(ThresholdConfig config) {
		start(true, config);
	}

	private void start(boolean reports, ThresholdConfig config) {
		// The real condition reads the active cluster nodes from the database, which needs an interaction.
		start(metric -> reports && ThreadContextManager.getInteraction() != null, config);
	}

	private void start(Predicate<String> reports, ThresholdConfig config) {
		_monitor = new ThresholdMonitor(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, List.of(config),
			MINUTE, "node",
			Map.of(METRIC, INFO),
			reports);
	}

	private static ThresholdConfig config(Double warning, Double error, Direction direction) throws Exception {
		ThresholdConfig result = TypedConfiguration.newConfigItem(ThresholdConfig.class);
		set(result, ThresholdConfig.NAME_ATTRIBUTE, METRIC);
		set(result, ThresholdConfig.WARNING, warning);
		set(result, ThresholdConfig.ERROR, error);
		set(result, ThresholdConfig.DIRECTION, direction);
		result.getActions().add(action(FailingAction.class));
		result.getActions().add(action(RecordingAction.class));
		return result;
	}

	private static <T extends MetricAction> PolymorphicConfiguration<T> action(Class<T> action) throws Exception {
		return TypedConfiguration.createConfigItemForImplementationClass(action);
	}

	private static void set(ThresholdConfig config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/** Keeps all calls. */
	public static class RecordingAction implements MetricAction {
		@Override
		public void execute(MetricAlert alert) {
			ALERTS.add(alert);
		}
	}

	/** Always fails. */
	public static class FailingAction implements MetricAction {
		@Override
		public void execute(MetricAlert alert) {
			throw new IllegalStateException("Expected failure.");
		}
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestThresholdMonitor.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
