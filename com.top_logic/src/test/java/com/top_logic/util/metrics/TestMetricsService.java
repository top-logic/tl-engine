/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPool;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Tests {@link MetricsService} and the metrics configured for it.
 */
@SuppressWarnings("javadoc")
public class TestMetricsService extends BasicTestCase {

	private static final String COUNTER = "test.service.counter";

	private static final String CUSTOM = "test.custom.constant";

	private static final String BOUND = "test.service.bound";

	/** A metric registered by code, independently of the service. */
	private static final Counter STATIC_COUNTER = Counter.builder(COUNTER).register(Metrics.globalRegistry);

	/** Ends the computation of {@link HangingBinder}, a new one for each test. */
	private static volatile CountDownLatch _releaseHanging;

	/** Ends the computation of {@link HangingMetric}, a new one for each test. */
	private static volatile CountDownLatch _releaseMetric;

	private MetricsService _service;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_releaseHanging = new CountDownLatch(1);
		_releaseMetric = new CountDownLatch(1);
		TestMetricHistory.clearTable();
	}

	@Override
	protected void tearDown() throws Exception {
		stop();
		TestMetricHistory.clearTable();
		super.tearDown();
	}

	/** Values counted before the service stops are in the history, those counted without a service are not. */
	public void testRecording() throws Exception {
		STATIC_COUNTER.increment(1000);

		long before = System.currentTimeMillis();
		start(config());
		STATIC_COUNTER.increment(3);
		stop();
		STATIC_COUNTER.increment(1000);

		start(config());
		STATIC_COUNTER.increment(4);
		stop();

		assertEquals(7.0, total(COUNTER, before));
	}

	/** The values arrive in the history while the service is running. */
	public void testRecordingInSteps() throws Exception {
		MetricsService.Config config = config();
		set(config, MetricsService.Config.INTERVAL, 1000L);
		long before = System.currentTimeMillis();
		start(config);

		long timeout = System.currentTimeMillis() + 20000;
		while (total(COUNTER, before) == 0) {
			assertTrue("Value not recorded in time.", System.currentTimeMillis() < timeout);
			STATIC_COUNTER.increment();
			Thread.sleep(50);
		}
	}

	/** After a restart, each metric of the service exists once, and after its end none. */
	public void testRestart() throws Exception {
		Set<Meter.Id> before = ids(Metrics.globalRegistry);
		Set<MeterRegistry> outputsBefore = Set.copyOf(Metrics.globalRegistry.getRegistries());
		TestingOutput.REGISTRY = new SimpleMeterRegistry();
		start(config());
		Set<Meter.Id> first = ids(TestingOutput.REGISTRY);
		stop();
		assertTrue("Output must be closed.", TestingOutput.REGISTRY.isClosed());
		assertEquals(before, ids(Metrics.globalRegistry));
		assertEquals(outputsBefore, Metrics.globalRegistry.getRegistries());

		TestingOutput.REGISTRY = new SimpleMeterRegistry();
		start(config());
		assertEquals(first, ids(TestingOutput.REGISTRY));
		assertEquals(1, TestingOutput.REGISTRY.find(BOUND).gauges().size());
	}

	/** Neither a binder that fails nor a metric that fails or hangs prevents the others or the shutdown. */
	public void testFailures() throws Exception {
		MetricsService.Config config = config();
		set(config, MetricsService.Config.INTERVAL, 1000L);
		addBinder(config, FailingBinder.class);
		addBinder(config, HangingBinder.class);
		record(config, FailingBinder.METRIC);
		record(config, HangingBinder.METRIC);
		record(config, BOUND);
		long before = System.currentTimeMillis();
		start(config);
		try {
			long timeout = System.currentTimeMillis() + 30000;
			while (total(BOUND, before) == 0) {
				assertTrue("Value not recorded in time.", System.currentTimeMillis() < timeout);
				Thread.sleep(50);
			}
			assertEquals(List.of(), _service.query(HangingBinder.METRIC, null, before, before + 100000));

			long stop = System.nanoTime();
			stop();
			assertTrue("The shutdown waits for the computation of a value.",
				System.nanoTime() - stop < TimeUnit.SECONDS.toNanos(5));
		} finally {
			_releaseHanging.countDown();
		}
	}

	/** A metric of the application is recorded and compared with its limits, although another one fails or hangs. */
	public void testCustomMetrics() throws Exception {
		MetricsService.Config config = config();
		set(config, MetricsService.Config.INTERVAL, 1000L);
		addMetric(config, "test.custom.failing", FailingMetric.class);
		addMetric(config, "test.custom.hanging", HangingMetric.class);
		addMetric(config, "test.custom.none", NoValueMetric.class);
		addMetric(config, CUSTOM, ConstantMetric.class);
		ThresholdConfig threshold = TypedConfiguration.newConfigItem(ThresholdConfig.class);
		set(threshold, ThresholdConfig.NAME_ATTRIBUTE, CUSTOM);
		set(threshold, ThresholdConfig.ERROR, 40.0);
		set(threshold, ThresholdConfig.MIN_DURATION, 0L);
		config.getThresholds().put(CUSTOM, threshold);

		CountDownLatch announced = new CountDownLatch(3);
		Runnable listener = announced::countDown;
		long before = System.currentTimeMillis();
		start(config);
		try {
			MetricsService.addRecordingListener(listener);
			assertTrue(announced.await(30, TimeUnit.SECONDS));

			List<MetricTimeline> history = _service.query(CUSTOM, null, before, before + 100000);
			assertEquals(1, history.size());
			assertNull("Same value on all nodes.", history.get(0).node());
			assertEquals(42.0, history.get(0).points().get(0).mean());
			for (String metric : List.of("failing", "hanging", "none")) {
				assertEquals(List.of(), _service.query("test.custom." + metric, null, before, before + 100000));
			}
			assertEquals(List.of(_service.getNode()), _service.getNodes(before, before + 100000));

			assertTrue(_service.getMetric(CUSTOM).custom());
			assertEquals("42 km", _service.getMetric(CUSTOM).format(42));
			List<MetricAlert> states = _service.getStates();
			assertEquals(1, states.size());
			assertEquals(MetricState.ERROR, states.get(0).state());
		} finally {
			MetricsService.removeRecordingListener(listener);
			_releaseMetric.countDown();
		}
	}

	public void testFirstNode() {
		assertTrue(MetricsService.isFirstNode(2L, List.of(2L, 3L, 10L)));
		assertFalse(MetricsService.isFirstNode(3L, List.of(10L, 2L, 3L)));
		assertTrue(MetricsService.isFirstNode(3L, List.of(3L)));
	}

	/** All metrics selected by default exist, except for those that depend on an event. */
	public void testDefaultConfiguration() throws Exception {
		MetricsService.Config config = defaultConfig();
		addOutput(config);
		TestingOutput.REGISTRY = new SimpleMeterRegistry();
		assertTrue(config.getRecordings().containsKey(DatabaseMetrics.CONNECTION_USAGE));
		start(config);

		Set<String> names = new HashSet<>();
		TestingOutput.REGISTRY.getMeters().forEach(meter -> names.add(meter.getId().getName()));
		Set<String> missing = new HashSet<>(config.getRecordings().keySet());
		missing.removeAll(names);
		missing.removeAll(Set.of(
			// Registered with the first garbage collection, run of a task, failed login, or commit.
			"jvm.gc.pause", "tl.tasks.run", "tl.tasks.delay", "tl.logins.failed", "tl.db.commit"));
		assertEquals(Set.of(), missing);
	}

	/** The metrics selected by default arrive in the history, split by the configured tags. */
	public void testDefaultHistory() throws Exception {
		MetricsService.Config config = defaultConfig();
		set(config, MetricsService.Config.INTERVAL, 1000L);
		long before = System.currentTimeMillis();
		start(config);
		long timeout = before + 30000;
		while (_service.query("jvm.threads.live", null, before, before + TimeUnit.HOURS.toMillis(1)).isEmpty()) {
			assertTrue("Value not recorded in time.", System.currentTimeMillis() < timeout);
			Thread.sleep(50);
		}

		assertTags(Set.of(Map.of("area", "heap"), Map.of("area", "nonheap")), "jvm.memory.used", before);
		assertTags(Set.of(Map.of()), DatabaseMetrics.CACHE_SIZE, before);
		assertTags(Set.of(Map.of()), "jvm.threads.deadlocked", before);
		assertTags(Set.of(Map.of()), "system.cpu.usage", before);
		assertTrue(total("jvm.memory.used", before) > 0);
	}

	private void assertTags(Set<Map<String, String>> expected, String metric, long from) throws Exception {
		Set<Map<String, String>> actual = new HashSet<>();
		for (MetricTimeline timeline : _service.query(metric, null, from, from + TimeUnit.HOURS.toMillis(1))) {
			assertTrue("Same series twice.", actual.add(timeline.tags()));
		}
		assertEquals(metric, expected, actual);
	}

	/** Connections in use, their share and the waiting time are measured for each pool. */
	public void testConnections() throws Exception {
		Map.Entry<String, ConnectionPool> entry = ConnectionPoolRegistry.getConnectionPools().entrySet().stream()
			.filter(candidate -> candidate.getValue() instanceof AbstractConfiguredConnectionPool)
			.findFirst().get();
		String name = entry.getKey();
		ConnectionPool pool = entry.getValue();

		MetricsService.Config config = defaultConfig();
		addOutput(config);
		TestingOutput.REGISTRY = new SimpleMeterRegistry();
		start(config);
		double active = gauge(DatabaseMetrics.ACTIVE_CONNECTIONS, name);
		double usage = gauge(DatabaseMetrics.CONNECTION_USAGE, name);
		Timer waitTimer = TestingOutput.REGISTRY.get(DatabaseMetrics.CONNECTION_WAIT).tags(writeTags(name)).timer();
		long borrowed = waitTimer.count();

		PooledConnection connection = pool.borrowWriteConnection();
		try {
			assertEquals(active + 1, gauge(DatabaseMetrics.ACTIVE_CONNECTIONS, name));
			assertTrue(gauge(DatabaseMetrics.CONNECTION_USAGE, name) > usage);
			assertTrue(gauge(DatabaseMetrics.CONNECTION_USAGE, name) <= 1);
			assertEquals(borrowed + 1, waitTimer.count());
		} finally {
			pool.releaseWriteConnection(connection);
		}

		assertEquals(active, gauge(DatabaseMetrics.ACTIVE_CONNECTIONS, name));
		assertTrue(gauge(DatabaseMetrics.IDLE_CONNECTIONS, name) >= 1);
		assertTrue(TestingOutput.REGISTRY.get(DatabaseMetrics.CACHE_SIZE).gauge().value() >= 0);
	}

	private static double gauge(String name, String pool) {
		return TestingOutput.REGISTRY.get(name).tags(writeTags(pool)).gauge().value();
	}

	private static Tags writeTags(String pool) {
		return Tags.of(DatabaseMetrics.TYPE_TAG, "write", DatabaseMetrics.POOL_TAG, pool);
	}

	private double total(String metric, long from) throws Exception {
		MetricHistory history = new MetricHistory(ConnectionPoolRegistry.getDefaultConnectionPool(), "reader",
			TimeUnit.DAYS.toMillis(1), TimeUnit.DAYS.toMillis(1));
		return history.load(metric, null, from, from + TimeUnit.HOURS.toMillis(1), from).stream()
			.flatMap(timeline -> timeline.points().stream())
			.mapToDouble(MetricPoint::sum)
			.sum();
	}

	private void start(MetricsService.Config config) {
		_service = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		_service.startUp();
	}

	private void stop() {
		if (_service != null) {
			_service.shutDown();
			_service = null;
		}
	}

	private static Set<Meter.Id> ids(MeterRegistry registry) {
		Set<Meter.Id> result = new HashSet<>();
		for (Meter meter : registry.getMeters()) {
			assertTrue("Registered twice: " + meter.getId(), result.add(meter.getId()));
		}
		return result;
	}

	private static MetricsService.Config defaultConfig() throws Exception {
		return TypedConfiguration.copy(
			(MetricsService.Config) ApplicationConfig.getInstance().getServiceConfiguration(MetricsService.class));
	}

	private static MetricsService.Config config() throws ConfigurationException {
		MetricsService.Config config = TypedConfiguration.newConfigItem(MetricsService.Config.class);
		record(config, COUNTER);
		addBinder(config, ConstantBinder.class);
		addOutput(config);
		return config;
	}

	private static void record(MetricsService.Config config, String name) {
		MetricsService.RecordingConfig recording =
			TypedConfiguration.newConfigItem(MetricsService.RecordingConfig.class);
		set(recording, MetricsService.RecordingConfig.NAME_ATTRIBUTE, name);
		config.getRecordings().put(name, recording);
	}

	private static <C extends CustomMetric.Config<?>> void addMetric(MetricsService.Config config, String name,
			Class<? extends CustomMetric<C>> implementation) throws ConfigurationException {
		CustomMetric.Config<? extends CustomMetric<?>> metric = (CustomMetric.Config<? extends CustomMetric<?>>)
			TypedConfiguration.createConfigItemForImplementationClass(implementation);
		set(metric, CustomMetric.Config.NAME_ATTRIBUTE, name);
		set(metric, CustomMetric.Config.UNIT, "km");
		config.getMetrics().add(metric);
	}

	private static void addBinder(MetricsService.Config config, Class<? extends MeterBinder> binder)
			throws ConfigurationException {
		config.getBinders().add(TypedConfiguration.createConfigItemForImplementationClass(binder));
	}

	private static void addOutput(MetricsService.Config config) throws ConfigurationException {
		PolymorphicConfiguration<TestingOutput> output =
			TypedConfiguration.createConfigItemForImplementationClass(TestingOutput.class);
		config.getOutputs().add(output);
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/** Always has the same value. */
	public static class ConstantMetric extends CustomMetric<CustomMetric.Config<?>> {

		public ConstantMetric(InstantiationContext context, CustomMetric.Config<?> config) {
			super(context, config);
		}

		@Override
		protected Number compute() throws Exception {
			return 42;
		}
	}

	/** Never has a value. */
	public static class NoValueMetric extends ConstantMetric {

		public NoValueMetric(InstantiationContext context, CustomMetric.Config<?> config) {
			super(context, config);
		}

		@Override
		protected Number compute() throws Exception {
			return null;
		}
	}

	/** Cannot be computed. */
	public static class FailingMetric extends ConstantMetric {

		public FailingMetric(InstantiationContext context, CustomMetric.Config<?> config) {
			super(context, config);
		}

		@Override
		protected Number compute() throws Exception {
			throw new IllegalStateException("Expected failure.");
		}
	}

	/** Its computation does not end. */
	public static class HangingMetric extends ConstantMetric {

		public HangingMetric(InstantiationContext context, CustomMetric.Config<?> config) {
			super(context, config);
		}

		@Override
		protected Number compute() throws Exception {
			_releaseMetric.await();
			return 1;
		}
	}

	/** Output keeping the current values in memory. */
	public static class TestingOutput implements MetricsOutput {

		static MeterRegistry REGISTRY = new SimpleMeterRegistry();

		private final MeterRegistry _registry = REGISTRY;

		@Override
		public MeterRegistry getRegistry() {
			return _registry;
		}
	}

	/** Registers a constant value. */
	public static class ConstantBinder implements MeterBinder {
		@Override
		public void bindTo(MeterRegistry registry) {
			Gauge.builder(BOUND, () -> 1).register(registry);
		}
	}

	/** Registers a value that cannot be computed and fails afterwards. */
	public static class FailingBinder implements MeterBinder {

		static final String METRIC = "test.service.failing";

		@Override
		public void bindTo(MeterRegistry registry) {
			Gauge.builder(METRIC, () -> {
				throw new IllegalStateException("Expected failure.");
			}).register(registry);
			throw new IllegalStateException("Expected failure.");
		}
	}

	/** Registers a value, whose computation does not end. */
	public static class HangingBinder implements MeterBinder {

		static final String METRIC = "test.service.hanging";

		@Override
		public void bindTo(MeterRegistry registry) {
			CountDownLatch release = _releaseHanging;
			Gauge.builder(METRIC, () -> {
				while (release.getCount() > 0) {
					try {
						release.await();
					} catch (InterruptedException ex) {
						// Does not react.
					}
				}
				return 1;
			}).register(registry);
		}
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestMetricsService.class, (testCase, suiteName) -> {
			TestSuite suite = new TestSuite(testCase);
			suite.setName(suiteName);
			return ServiceTestSetup.createSetup(suite, com.top_logic.basic.credential.SecretStoreService.Module.INSTANCE);
		});
	}

}
