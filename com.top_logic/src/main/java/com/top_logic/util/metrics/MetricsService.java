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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.core.instrument.step.StepRegistryConfig;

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

	}

	/**
	 * Selects a metric, whose history is stored.
	 */
	public interface RecordingConfig extends NamedConfigMandatory {

		/** @see #getTags() */
		String TAGS = "tags";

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

	}

	private static final String PUBLISHER_THREAD = "metrics-recorder";

	private static final long MAX_INTERVAL = TimeUnit.HOURS.toMillis(1);

	/** The metrics of the {@link #_binders}. */
	private final CompositeMeterRegistry _ownMetrics = new CompositeMeterRegistry();

	private final List<MeterBinder> _binders;

	private final List<MetricsOutput> _outputs;

	private RecordingRegistry _recorder;

	private MetricHistory _history;

	/** The hour, in which old values were condensed and deleted the last time. */
	private long _maintainedHour = Long.MIN_VALUE;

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

		_recorder = new RecordingRegistry(Clock.SYSTEM, stepConfig(config), selection(config), this::record);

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

	private static Map<String, List<String>> selection(Config config) {
		Map<String, List<String>> result = new TreeMap<>();
		for (RecordingConfig recording : config.getRecordings().values()) {
			result.put(recording.getName(), recording.getTags());
		}
		return result;
	}

	@Override
	protected void shutDown() {
		// Stores the values measured since the last recording.
		_recorder.close();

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
	private void record(long time, Collection<MetricSample> samples) {
		try {
			ThreadContext.inSystemContext(MetricsService.class, () -> {
				_history.record(time, samples);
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
	 * @return One {@link MetricTimeline} for each cluster node and each combination of tag values.
	 */
	public List<MetricTimeline> query(String metric, String node, long from, long to) throws SQLException {
		return _history.load(metric, node, from, to, System.currentTimeMillis());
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
