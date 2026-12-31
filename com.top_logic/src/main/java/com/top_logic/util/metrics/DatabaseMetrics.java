/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.MeterBinder;

import com.top_logic.basic.sql.AbstractConfiguredConnectionPool;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPool.ConnectionType;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;

/**
 * Metrics of the database access: use of the connections and size of the object cache.
 */
public class DatabaseMetrics implements MeterBinder, AutoCloseable {

	/** Metric with the number of connections in use. */
	public static final String ACTIVE_CONNECTIONS = "tl.db.connections.active";

	/** Metric with the number of open connections that are not in use. */
	public static final String IDLE_CONNECTIONS = "tl.db.connections.idle";

	/**
	 * Metric with the share of the connections in use in the configured maximum number of connections, normally
	 * from 0 to 1.
	 *
	 * <p>
	 * The value is larger, if more connections are in use than configured, see
	 * {@link AbstractConfiguredConnectionPool#getMaxActiveConnections(ConnectionType)}.
	 * </p>
	 */
	public static final String CONNECTION_USAGE = "tl.db.connections.usage";

	/** Metric with the time until a connection is available. */
	public static final String CONNECTION_WAIT = "tl.db.connections.wait";

	/** Metric with the number of objects in the cache of the knowledge base. */
	public static final String CACHE_SIZE = "tl.db.cache.size";

	/** Tag with the name of the connection pool. */
	public static final String POOL_TAG = "pool";

	/** Tag with the type of the connection, <code>read</code> or <code>write</code>. */
	public static final String TYPE_TAG = "type";

	private final List<AbstractConfiguredConnectionPool> _observedPools = new ArrayList<>();

	@Override
	public void bindTo(MeterRegistry registry) {
		for (Map.Entry<String, ConnectionPool> entry : ConnectionPoolRegistry.getConnectionPools().entrySet()) {
			if (entry.getValue() instanceof AbstractConfiguredConnectionPool pool) {
				bindPool(registry, entry.getKey(), pool);
			}
		}

		Gauge.builder(CACHE_SIZE, DatabaseMetrics::cacheSize)
			.description("Number of objects in the cache of the knowledge base.")
			.register(registry);
	}

	private void bindPool(MeterRegistry registry, String name, AbstractConfiguredConnectionPool pool) {
		Map<ConnectionType, Timer> waitTimers = new EnumMap<>(ConnectionType.class);
		for (ConnectionType type : ConnectionType.values()) {
			Tags tags = Tags.of(POOL_TAG, name, TYPE_TAG, type.name().toLowerCase(Locale.ROOT));

			Gauge.builder(ACTIVE_CONNECTIONS, () -> pool.getActiveConnections(type))
				.description("Number of database connections in use.")
				.tags(tags)
				.register(registry);
			Gauge.builder(IDLE_CONNECTIONS, () -> pool.getIdleConnections(type))
				.description("Number of open database connections that are not in use.")
				.tags(tags)
				.register(registry);
			Gauge.builder(CONNECTION_USAGE, () -> usage(pool, type))
				.description("Share of the database connections in use in the maximum number of connections.")
				.tags(tags)
				.register(registry);
			waitTimers.put(type, Timer.builder(CONNECTION_WAIT)
				.description("Time until a database connection is available.")
				.tags(tags)
				.register(registry));
		}

		pool.setWaitObserver((type, nanos) -> waitTimers.get(type).record(nanos, TimeUnit.NANOSECONDS));
		_observedPools.add(pool);
	}

	private static double usage(AbstractConfiguredConnectionPool pool, ConnectionType type) {
		int max = pool.getMaxActiveConnections(type);
		return max <= 0 ? Double.NaN : ((double) pool.getActiveConnections(type)) / max;
	}

	private static double cacheSize() {
		if (!PersistencyLayer.Module.INSTANCE.isActive()) {
			return Double.NaN;
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		return kb instanceof DBKnowledgeBase dbKB ? dbKB.getCacheSize() : Double.NaN;
	}

	@Override
	public void close() {
		_observedPools.forEach(pool -> pool.setWaitObserver(null));
		_observedPools.clear();
	}

}
