/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.core.instrument.step.StepRegistryConfig;

import com.top_logic.base.cluster.ClusterManager;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ModuleRuntimeException;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.OperationsCategory;
import com.top_logic.basic.sched.DaemonThreadFactory;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.util.sched.task.SystemPropertyTaskClusterNodeName;

/**
 * Records metrics of the running application, e.g. memory use, database connections and number of users.
 *
 * <p>
 * The history of the selected metrics is stored in the database, separately for each cluster node.
 * </p>
 *
 * @implNote Code contributes a metric by registering it at {@link Metrics#globalRegistry}. This works
 *           independently of this service: Without the service, a measurement has no effect. The service
 *           attaches its outputs to this registry, which then also receive the metrics registered before. The
 *           metrics of the {@link Config#getBinders() binders} have a registry of their own that passes them
 *           to everything attached to {@link Metrics#globalRegistry}. This way, exactly these metrics are
 *           removed when the service stops.
 */
@ServiceDependencies({
	ThreadContextManager.Module.class,
	ConnectionPoolRegistry.Module.class,
	/* Creates the table for the history. */
	PersistencyLayer.Module.class,
	/* An output can need a secret. */
	SecretStoreService.Module.class,
})
@Label("Metrics")
@ServiceCategory.Of(OperationsCategory.class)
public class MetricsService extends ConfiguredManagedClass<MetricsService.Config> {

	/**
	 * Configuration options for {@link MetricsService}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<MetricsService> {

		/** @see #getInterval() */
		String INTERVAL = "interval";

		/** @see #getMinuteRetention() */
		String MINUTE_RETENTION = "minute-retention";

		/** @see #getHourRetention() */
		String HOUR_RETENTION = "hour-retention";

		/** @see #getRecordings() */
		String RECORDINGS = "recordings";

		/** @see #getBinders() */
		String BINDERS = "binders";

		/** @see #getOutputs() */
		String OUTPUTS = "outputs";

		/** @see #getMetrics() */
		String METRICS = "metrics";

		/** @see #getThresholds() */
		String THRESHOLDS = "thresholds";

		/**
		 * Time between two recordings of all metrics, at most one hour.
		 */
		@Name(INTERVAL)
		@LongDefault(60 * 1000)
		@Format(MillisFormat.class)
		@Label("Recording interval")
		long getInterval();

		/**
		 * How long the values of each minute are kept.
		 *
		 * <p>
		 * Older values are only available for whole hours.
		 * </p>
		 */
		@Name(MINUTE_RETENTION)
		@LongDefault(7 * 24 * 60 * 60 * 1000L)
		@Format(MillisFormat.class)
		@Label("Keep minutes for")
		long getMinuteRetention();

		/**
		 * How long the values of each hour are kept.
		 */
		@Name(HOUR_RETENTION)
		@LongDefault(365 * 24 * 60 * 60 * 1000L)
		@Format(MillisFormat.class)
		@Label("Keep hours for")
		long getHourRetention();

		/**
		 * The metrics, whose history is stored in the database.
		 *
		 * <p>
		 * All other metrics are only available in the additional outputs.
		 * </p>
		 */
		@Name(RECORDINGS)
		@Key(RecordingConfig.NAME_ATTRIBUTE)
		@EntryTag("recording")
		@Label("Recorded metrics")
		Map<String, RecordingConfig> getRecordings();

		/**
		 * The groups of metrics that are measured.
		 *
		 * <p>
		 * A group can be replaced, e.g. the one counting log messages, if the application uses another
		 * logging system.
		 * </p>
		 */
		@Name(BINDERS)
		@Key(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME)
		@EntryTag("binder")
		@Label("Measured groups")
		List<PolymorphicConfiguration<? extends MeterBinder>> getBinders();

		/**
		 * Additional outputs that receive all metrics, e.g. for a monitoring tool.
		 */
		@Name(OUTPUTS)
		@Key(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME)
		@EntryTag("output")
		@Label("Additional outputs")
		List<PolymorphicConfiguration<? extends MetricsOutput>> getOutputs();

		/**
		 * Metrics defined by the application, e.g. the number of orders not yet processed.
		 */
		@Name(METRICS)
		@Key(CustomMetric.Config.NAME_ATTRIBUTE)
		@EntryTag("metric")
		@Label("Own metrics")
		List<CustomMetric.Config<? extends CustomMetric<?>>> getMetrics();

		/**
		 * Limits for the values of recorded and own metrics.
		 */
		@Name(THRESHOLDS)
		@Key(ThresholdConfig.NAME_ATTRIBUTE)
		@EntryTag("threshold")
		@Label("Limits")
		Map<String, ThresholdConfig> getThresholds();

	}

	/**
	 * Selects a metric, whose history is stored.
	 */
	public interface RecordingConfig extends NamedConfigMandatory {

		/** @see #getTags() */
		String TAGS = "tags";

		/** @see #getDetailTags() */
		String DETAIL_TAGS = "detail-tags";

		/** @see #getLabel() */
		String LABEL = "label";

		/** @see #getDisplay() */
		String DISPLAY = "display";

		/**
		 * The name of the metric, e.g. <code>jvm.memory.used</code>.
		 */
		@Override
		String getName();

		/**
		 * The tags, for whose values a separate history is stored.
		 *
		 * <p>
		 * The values are added up for all other tags. Each combination of tag values needs space in the
		 * database. Therefore, only tags with few different values are suitable.
		 * </p>
		 */
		@Name(TAGS)
		@Format(CommaSeparatedStrings.class)
		@Label("Split by")
		List<String> getTags();

		/**
		 * Further tags, for whose values a separate history is stored only for each hour.
		 *
		 * <p>
		 * This needs much less space than splitting the values of each minute. It is suitable for tags with
		 * more values, e.g. the name of a command.
		 * </p>
		 */
		@Name(DETAIL_TAGS)
		@Format(CommaSeparatedStrings.class)
		@Label("Split hours by")
		List<String> getDetailTags();

		/**
		 * The name of the metric in the user interface.
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * How the values are displayed.
		 */
		@Name(DISPLAY)
		MetricDisplay getDisplay();

	}

	private static final String PUBLISHER_THREAD = "metrics-recorder";

	/** Not part of the instance, since a listener must survive a restart of the service. */
	private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

	private static final long MAX_INTERVAL = TimeUnit.HOURS.toMillis(1);

	/** The metrics of the {@link #_binders}. */
	private final CompositeMeterRegistry _ownMetrics = new CompositeMeterRegistry();

	private final List<MeterBinder> _binders;

	private final List<MetricsOutput> _outputs;

	private final List<CustomMetric<?>> _metrics;

	private final Map<String, MetricInfo> _infos = new LinkedHashMap<>();

	private CustomMetrics _customMetrics;

	private final ThresholdMonitor _thresholds;

	private RecordingRegistry _recorder;

	private MetricHistory _history;

	/** The hour, in which old values were condensed and deleted the last time. */
	private long _maintainedHour = Long.MIN_VALUE;

	private volatile boolean _stopping;

	/** Whether the last access to the database has failed. */
	private boolean _failed;

	/**
	 * Creates a {@link MetricsService} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public MetricsService(InstantiationContext context, Config config) {
		super(context, config);

		checkRange(context, Config.INTERVAL, config.getInterval(), MAX_INTERVAL);
		checkRange(context, Config.MINUTE_RETENTION, config.getMinuteRetention(), Long.MAX_VALUE);
		checkRange(context, Config.HOUR_RETENTION, config.getHourRetention(), Long.MAX_VALUE);

		_outputs = TypedConfiguration.getInstanceList(context, config.getOutputs());
		_metrics = TypedConfiguration.getInstanceList(context, config.getMetrics());
		for (RecordingConfig recording : config.getRecordings().values()) {
			ResKey label = recording.getLabel();
			_infos.put(recording.getName(), new MetricInfo(recording.getName(),
				label == null ? ResKey.text(recording.getName()) : label, recording.getDisplay(), null, false, false));
		}
		for (CustomMetric<?> metric : _metrics) {
			MetricInfo info = metric.getInfo();
			if (_infos.putIfAbsent(info.name(), info) != null) {
				context.error("There is already a metric with the name '" + info.name() + "'.");
			}
		}
		_thresholds = new ThresholdMonitor(context, config.getThresholds().values(), config.getInterval(),
			SystemPropertyTaskClusterNodeName.VALUE, _infos, this::isReporting);
		_binders = new ArrayList<>();
		for (PolymorphicConfiguration<? extends MeterBinder> binderConfig : config.getBinders()) {
			try {
				MeterBinder binder = context.getInstance(binderConfig);
				if (binder != null) {
					_binders.add(binder);
				}
			} catch (LinkageError ex) {
				logBinderFailure(binderConfig.getImplementationClass(), ex);
			}
		}
	}

	private static void checkRange(InstantiationContext context, String property, long value, long max) {
		if (value <= 0 || value > max) {
			context.error("Value of '" + property + "' out of range: " + value + " ms");
		}
	}

	private static void logBinderFailure(Class<?> binder, Throwable ex) {
		Logger.error("Metrics of '" + binder.getName() + "' are not available.", ex, MetricsService.class);
	}

	@Override
	protected void startUp() {
		super.startUp();

		Config config = getConfig();
		try {
			_history = new MetricHistory(ConnectionPoolRegistry.getDefaultConnectionPool(),
				SystemPropertyTaskClusterNodeName.VALUE, config.getMinuteRetention(), config.getHourRetention());
		} catch (SQLException ex) {
			throw new ModuleRuntimeException(ex);
		}

		_recorder = new RecordingRegistry(Clock.SYSTEM, stepConfig(config), selection(), this::record);

		_ownMetrics.add(Metrics.globalRegistry);
		Metrics.addRegistry(_recorder);
		for (MetricsOutput output : _outputs) {
			Metrics.addRegistry(output.getRegistry());
		}
		for (MeterBinder binder : _binders) {
			try {
				binder.bindTo(_ownMetrics);
			} catch (RuntimeException | LinkageError ex) {
				logBinderFailure(binder.getClass(), ex);
			}
		}

		_customMetrics = new CustomMetrics(_metrics);
		_customMetrics.bindTo(_ownMetrics);

		_recorder.start(DaemonThreadFactory.daemonThreadFactory(action -> new Thread(action, PUBLISHER_THREAD)));
	}

	private static StepRegistryConfig stepConfig(Config config) {
		Duration step = Duration.ofMillis(config.getInterval());
		return new StepRegistryConfig() {
			@Override
			public String prefix() {
				return Config.RECORDINGS;
			}

			@Override
			public String get(String key) {
				// Use defaults.
				return null;
			}

			@Override
			public Duration step() {
				return step;
			}
		};
	}

	private Map<String, RecordingRegistry.Selection> selection() {
		Map<String, RecordingRegistry.Selection> result = new TreeMap<>();
		for (RecordingConfig recording : getConfig().getRecordings().values()) {
			result.put(recording.getName(),
				new RecordingRegistry.Selection(recording.getTags(), recording.getDetailTags()));
		}
		for (CustomMetric<?> metric : _metrics) {
			result.put(metric.getInfo().name(), new RecordingRegistry.Selection());
		}
		return result;
	}

	@Override
	protected void shutDown() {
		_stopping = true;
		_customMetrics.close();
		// Stores the values measured since the last recording.
		_recorder.close();
		_thresholds.close();

		for (MeterBinder binder : _binders) {
			if (binder instanceof AutoCloseable closeable) {
				close(closeable);
			}
		}
		_ownMetrics.clear();
		_ownMetrics.remove(Metrics.globalRegistry);

		Metrics.removeRegistry(_recorder);
		for (MetricsOutput output : _outputs) {
			Metrics.removeRegistry(output.getRegistry());
			close(output.getRegistry()::close);
		}

		super.shutDown();
	}

	private static void close(AutoCloseable closeable) {
		try {
			closeable.close();
		} catch (Exception ex) {
			Logger.error("Failed to stop metrics.", ex, MetricsService.class);
		}
	}

	/**
	 * Stores the given values.
	 *
	 * <p>
	 * A failure must not stop the recording. It is logged once, until the database is available again.
	 * </p>
	 */
	private void record(long time, Collection<MetricSample> samples, Collection<MetricSample> details) {
		if (!_stopping) {
			// Does not need the database. The last recording has no complete values.
			_thresholds.check(time, samples);
		}
		store(time, samples, details);
		if (!_stopping) {
			for (Runnable listener : LISTENERS) {
				try {
					listener.run();
				} catch (RuntimeException ex) {
					Logger.error("Failed to announce new metrics.", ex, MetricsService.class);
				}
			}
		}
	}

	private void store(long time, Collection<MetricSample> samples, Collection<MetricSample> details) {
		try {
			ThreadContext.inSystemContext(MetricsService.class, () -> {
				_history.record(time, samples);
				_history.recordDetails(time, details);
				maintainHistory(System.currentTimeMillis());
				return null;
			});
			if (_failed) {
				_failed = false;
				Logger.info("Metrics are stored again.", MetricsService.class);
			}
		} catch (Exception ex) {
			if (!_failed) {
				_failed = true;
				Logger.error("Failed to store metrics. Values are lost until the database is available again.", ex,
					MetricsService.class);
			}
		}
	}

	private void maintainHistory(long now) throws SQLException {
		long hour = MetricResolution.HOUR.floor(now);
		if (hour == _maintainedHour) {
			return;
		}
		_history.condense(now);
		_history.deleteExpired(now);
		_maintainedHour = hour;
	}

	/**
	 * The history of a metric.
	 *
	 * <p>
	 * The result contains values for each minute, if the time range is not longer than a day and the values are
	 * still available, otherwise for each hour.
	 * </p>
	 *
	 * @param metric
	 *        The name of the metric, see {@link Config#getRecordings()}.
	 * @param node
	 *        The name of the cluster node, <code>null</code> for all nodes.
	 * @param from
	 *        The start of the time range in milliseconds since the epoch.
	 * @param to
	 *        The exclusive end of the time range in milliseconds since the epoch.
	 * @return One {@link MetricTimeline} for each cluster node and each combination of tag values. A
	 *         {@link MetricInfo#clusterWide() cluster-wide metric} has only one without a
	 *         {@link MetricTimeline#node() node}.
	 */
	public List<MetricTimeline> query(String metric, String node, long from, long to) throws SQLException {
		long now = System.currentTimeMillis();
		MetricInfo info = _infos.get(metric);
		if (info != null && info.clusterWide()) {
			return MetricHistory.join(_history.load(metric, null, from, to, now));
		}
		return _history.load(metric, node, from, to, now);
	}

	/**
	 * The history of a metric split by its {@link RecordingConfig#getDetailTags() detail tags}.
	 *
	 * <p>
	 * The result contains values for each hour, including the current one.
	 * </p>
	 *
	 * @see #query(String, String, long, long)
	 */
	public List<MetricTimeline> queryDetails(String metric, String node, long from, long to) throws SQLException {
		return _history.loadDetails(metric, node, from, to);
	}

	/**
	 * The names of all cluster nodes that have recorded values in the given time range.
	 */
	public List<String> getNodes(long from, long to) throws SQLException {
		return _history.loadNodes(from, to);
	}

	/**
	 * The name of this cluster node.
	 */
	public String getNode() {
		return SystemPropertyTaskClusterNodeName.VALUE;
	}

	/**
	 * The time between two recordings in milliseconds.
	 */
	public long getInterval() {
		return getConfig().getInterval();
	}

	/**
	 * All recorded metrics.
	 */
	public Collection<MetricInfo> getMetrics() {
		return Collections.unmodifiableCollection(_infos.values());
	}

	/**
	 * The recorded metric with the given name, <code>null</code> if there is none.
	 */
	public MetricInfo getMetric(String name) {
		return _infos.get(name);
	}

	/**
	 * The current states of the metrics with {@link Config#getThresholds() limits} on this cluster node.
	 *
	 * <p>
	 * Needs no access to the database.
	 * </p>
	 */
	public List<MetricAlert> getStates() {
		return _thresholds.getStates();
	}

	/**
	 * The limits of the metric with the given name, <code>null</code> if it has none.
	 */
	public ThresholdConfig getThreshold(String metric) {
		return _thresholds.getThreshold(metric);
	}

	/**
	 * Registers a listener that is called after each recording.
	 *
	 * <p>
	 * It is called by the thread recording the metrics. It must not take long. It stays registered when the
	 * service is restarted, and may be registered while the service is not running.
	 * </p>
	 */
	public static void addRecordingListener(Runnable listener) {
		LISTENERS.add(listener);
	}

	/**
	 * Removes a {@link #addRecordingListener(Runnable) listener}.
	 */
	public static void removeRecordingListener(Runnable listener) {
		LISTENERS.remove(listener);
	}

	/**
	 * Whether this node runs the actions for the metric with the given name.
	 *
	 * <p>
	 * All nodes of a cluster see the same value of a cluster-wide metric, but only one of them must react.
	 * </p>
	 */
	private boolean isReporting(String metric) {
		return !_infos.get(metric).clusterWide() || isFirstNode();
	}

	private static boolean isFirstNode() {
		if (!ClusterManager.Module.INSTANCE.isActive()) {
			return true;
		}
		ClusterManager cluster = ClusterManager.getInstance();
		if (!cluster.isClusterModeActive()) {
			return true;
		}
		try {
			return isFirstNode(cluster.getNodeId(), cluster.getActiveNodes());
		} catch (SQLException ex) {
			Logger.error("Cannot determine the active cluster nodes. Running the actions of metrics on this node.", ex,
				MetricsService.class);
			return true;
		}
	}

	/**
	 * Whether the given node is the active one with the smallest identifier.
	 */
	static boolean isFirstNode(Long node, Collection<Long> activeNodes) {
		return activeNodes.stream().allMatch(other -> node.compareTo(other) <= 0);
	}

	/**
	 * The additional outputs of the metrics.
	 *
	 * @see Config#getOutputs()
	 */
	public List<MetricsOutput> getOutputs() {
		return _outputs;
	}

	/**
	 * The active {@link MetricsService}.
	 */
	public static MetricsService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * {@link TypedRuntimeModule} for {@link MetricsService}.
	 */
	public static final class Module extends TypedRuntimeModule<MetricsService> {

		/**
		 * Singleton {@link Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<MetricsService> getImplementation() {
			return MetricsService.class;
		}

	}

}
