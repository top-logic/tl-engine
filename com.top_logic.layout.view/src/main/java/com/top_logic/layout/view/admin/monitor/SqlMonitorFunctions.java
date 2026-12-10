/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.monitor;

import java.sql.SQLException;
import java.util.List;
import java.util.Map.Entry;

import javax.sql.DataSource;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.AggregatingAnalyzer;
import com.top_logic.basic.sql.LoggingDataSourceProxy.Statistics;
import com.top_logic.basic.sql.LoggingDataSourceProxy.StatementAnalyzer;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions recording the SQL statements the application runs on its default connection
 * pool: the SQL monitor of the administration.
 *
 * <p>
 * {@link #start()} starts the recording, {@link #stop()} ends it, {@link #running()} tells whether
 * a recording is running and {@link #statistics()} reads what it has collected so far. The
 * statistics hold one entry per normalized statement (literals replaced by placeholders) with the
 * number of calls, the time they took and the number of rows they processed, as shown by a
 * {@link SqlStatisticsTable}.
 * </p>
 *
 * <p>
 * The recording is a {@link AggregatingAnalyzer} installed on the {@link LoggingDataSourceProxy} of
 * the pool. It belongs to the application, not to a session: every administrator sees and controls
 * the same recording, and it keeps running after the administrator who started it logs out.
 * Recording is only possible if the pool's data source is a {@link LoggingDataSourceProxy}.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #start()} is called <code>sqlMonitorStart</code>. The functions read and change
 *           the state of the whole application, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(SqlMonitorFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class SqlMonitorFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "sqlMonitor";

	/**
	 * The quote character of SQL strings, if the database does not tell its own.
	 */
	private static final char DEFAULT_STRING_QUOTE_CHAR = '\'';

	/**
	 * Whether a recording of SQL statements is running.
	 *
	 * @return Whether a recording has been {@link #start() started} and not yet {@link #stop()
	 *         stopped}, <code>false</code> if the data source of the application cannot record
	 *         statements.
	 */
	@SideEffectFree
	@Label("Whether the SQL monitor is recording")
	public static boolean running() {
		LoggingDataSourceProxy proxy = proxy(defaultPool());
		return proxy != null && analyzer(proxy) != null;
	}

	/**
	 * The statistics of the SQL statements recorded so far.
	 *
	 * @return One entry per normalized statement, empty if no recording is running or the data
	 *         source of the application cannot record statements. The recording goes on.
	 */
	@SideEffectFree
	@Label("Statistics of the SQL monitor")
	public static List<Entry<String, Statistics>> statistics() {
		LoggingDataSourceProxy proxy = proxy(defaultPool());
		if (proxy == null) {
			return List.of();
		}
		AggregatingAnalyzer analyzer = analyzer(proxy);
		return analyzer == null ? List.of() : analyzer.snapshot();
	}

	/**
	 * Starts recording the SQL statements of the application.
	 *
	 * <p>
	 * If a recording is already running, it goes on unchanged and keeps what it has collected.
	 * Otherwise, a new recording starts empty. The connections of the pool are closed then, since
	 * only a connection opened during a recording reports its statements.
	 * </p>
	 *
	 * @return The statistics recorded so far, see {@link #statistics()}.
	 *
	 * @throws TopLogicException
	 *         If the data source of the application cannot record statements.
	 */
	@Label("Start the SQL monitor")
	public static List<Entry<String, Statistics>> start() {
		ConnectionPool pool = defaultPool();
		LoggingDataSourceProxy proxy = proxy(pool);
		if (proxy == null) {
			throw new TopLogicException(I18NConstants.SQL_MONITORING_UNAVAILABLE);
		}
		synchronized (proxy) {
			AggregatingAnalyzer analyzer = analyzer(proxy);
			if (analyzer != null) {
				return analyzer.snapshot();
			}
			proxy.setAnalyzer(new AggregatingAnalyzer(true, stringQuoteChar(pool)));
		}
		pool.clear();
		return List.of();
	}

	/**
	 * Stops recording the SQL statements of the application.
	 *
	 * @return The statistics of the recording that ends, empty if no recording was running or the
	 *         data source of the application cannot record statements.
	 */
	@Label("Stop the SQL monitor")
	public static List<Entry<String, Statistics>> stop() {
		LoggingDataSourceProxy proxy = proxy(defaultPool());
		if (proxy == null) {
			return List.of();
		}
		synchronized (proxy) {
			AggregatingAnalyzer analyzer = analyzer(proxy);
			if (analyzer == null) {
				return List.of();
			}
			proxy.setAnalyzer(null);
			return analyzer.take();
		}
	}

	private static ConnectionPool defaultPool() {
		return ConnectionPoolRegistry.getDefaultConnectionPool();
	}

	/**
	 * The {@link LoggingDataSourceProxy} of the given pool, <code>null</code> if its data source
	 * cannot record statements.
	 */
	private static LoggingDataSourceProxy proxy(ConnectionPool pool) {
		DataSource dataSource = pool.getDataSource();
		return dataSource instanceof LoggingDataSourceProxy proxy ? proxy : null;
	}

	/**
	 * The {@link AggregatingAnalyzer} recording statements, <code>null</code> if no recording is
	 * running.
	 */
	private static AggregatingAnalyzer analyzer(LoggingDataSourceProxy proxy) {
		StatementAnalyzer analyzer = proxy.getAnalyzer();
		return analyzer instanceof AggregatingAnalyzer aggregating ? aggregating : null;
	}

	/**
	 * The quote character of SQL strings in the database of the given pool.
	 */
	private static char stringQuoteChar(ConnectionPool pool) {
		try {
			return pool.getSQLDialect().stringQuoteChar();
		} catch (SQLException ex) {
			return DEFAULT_STRING_QUOTE_CHAR;
		}
	}

}
