/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.monitor;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;

import junit.framework.Test;

import org.junit.Assume;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.Statistics;
import com.top_logic.basic.sql.LoggingDataSourceProxy.StatementAnalyzer;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.sql.DBTableMetaObject;
import com.top_logic.knowledge.service.PersistencyLayer;

/**
 * Test of {@link SqlMonitorFunctions}.
 */
@SuppressWarnings("javadoc")
public class TestSqlMonitorFunctions extends BasicTestCase {

	private ConnectionPool _pool;

	private LoggingDataSourceProxy _proxy;

	private StatementAnalyzer _analyzerBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		Assume.assumeTrue("The data source of the test database cannot record statements.",
			_pool.getDataSource() instanceof LoggingDataSourceProxy);
		_proxy = (LoggingDataSourceProxy) _pool.getDataSource();
		_analyzerBefore = _proxy.getAnalyzer();
		_proxy.setAnalyzer(null);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_proxy != null) {
			_proxy.setAnalyzer(_analyzerBefore);
			_pool.clear();
		}
		super.tearDown();
	}

	public void testNotRunning() {
		assertFalse(SqlMonitorFunctions.running());
		assertEquals(List.of(), SqlMonitorFunctions.statistics());
		assertEquals(List.of(), SqlMonitorFunctions.stop());
	}

	public void testRecording() throws SQLException {
		assertEquals(List.of(), SqlMonitorFunctions.start());
		assertTrue(SqlMonitorFunctions.running());

		runStatement();
		assertRecorded(SqlMonitorFunctions.statistics());

		// The recording goes on after reading the statistics.
		assertTrue(SqlMonitorFunctions.running());
		assertRecorded(SqlMonitorFunctions.statistics());

		assertRecorded(SqlMonitorFunctions.stop());
		assertFalse(SqlMonitorFunctions.running());
		assertEquals(List.of(), SqlMonitorFunctions.statistics());
	}

	public void testStartKeepsRunningRecording() throws SQLException {
		SqlMonitorFunctions.start();
		StatementAnalyzer analyzer = _proxy.getAnalyzer();
		runStatement();

		// A second start, e.g. from a view showing an outdated state, keeps the recording.
		assertRecorded(SqlMonitorFunctions.start());
		assertSame(analyzer, _proxy.getAnalyzer());
		assertTrue(SqlMonitorFunctions.running());
		assertRecorded(SqlMonitorFunctions.statistics());

		assertRecorded(SqlMonitorFunctions.stop());
	}

	public void testRestartAfterStop() throws SQLException {
		SqlMonitorFunctions.start();
		StatementAnalyzer stopped = _proxy.getAnalyzer();
		runStatement();
		SqlMonitorFunctions.stop();

		// A recording started after a stop begins empty.
		assertEquals(List.of(), SqlMonitorFunctions.start());
		assertNotSame(stopped, _proxy.getAnalyzer());
		assertTrue(SqlMonitorFunctions.running());
		SqlMonitorFunctions.stop();
	}

	private void runStatement() throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			try (ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + revisionTable())) {
				assertTrue(result.next());
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private static void assertRecorded(List<Entry<String, Statistics>> statistics) {
		String table = revisionTable().toLowerCase(Locale.ROOT);
		for (Entry<String, Statistics> entry : statistics) {
			if (entry.getKey().toLowerCase(Locale.ROOT).contains(table)) {
				assertTrue(entry.getValue().getCnt() > 0);
				return;
			}
		}
		fail("Statement on table '" + table + "' not recorded: " + statistics);
	}

	private static String revisionTable() {
		try {
			return ((DBTableMetaObject) PersistencyLayer.getKnowledgeBase().getMORepository()
				.getMetaObject(BasicTypes.REVISION_TYPE_NAME)).getDBName();
		} catch (UnknownTypeException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestSqlMonitorFunctions.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE));
	}
}
