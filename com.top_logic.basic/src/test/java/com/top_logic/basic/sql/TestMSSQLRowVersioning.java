/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sql;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.basic.DatabaseTestSetup;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;

/**
 * Tests that {@link MSSQLHelper#prepareDatabase(PooledConnection)} switches on the row versioning of
 * the database.
 * 
 * @see MSSQLHelper.Config#getEnableRowVersioning()
 */
@SuppressWarnings("javadoc")
public class TestMSSQLRowVersioning extends BasicTestCase {

	private static final String TABLE = "TestMSSQLRowVersioning";

	private static final String RESTRICTED_USER = "TestMSSQLRowVersioningUser";

	private ConnectionPool _testPool;

	private CollectingLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_testPool = ConnectionPoolRegistry.getDefaultConnectionPool();
		setRowVersioning(false);
		assertFalse(isRowVersioningEnabled());
		_log = new CollectingLogListener(Set.of(Level.WARN, Level.ERROR, Level.FATAL), true);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		_log = null;
		setRowVersioning(true);
		_testPool = null;
		super.tearDown();
	}

	public void testEnabledByPoolInitialization() throws SQLException {
		withNewPool(true, pool -> {
			pool.getSQLDialect();

			assertTrue(isRowVersioningEnabled());
			assertEquals(List.of(), _log.getLogEntries());
		});
	}

	/**
	 * With the option being on, the database preparation does not even end the transaction of the
	 * given connection.
	 */
	public void testRepeatedPreparation() throws SQLException {
		setRowVersioning(true);

		withWriteConnection(connection -> {
			execute(connection, "CREATE TABLE " + TABLE + " (ID INT)");
			dialect(true).prepareDatabase(connection);
			assertFalse(connection.getAutoCommit());
			connection.rollback();

			assertEquals("Transaction must not be committed.", 0,
				queryInt(connection, "SELECT COUNT(*) FROM sys.tables WHERE name = '" + TABLE + "'"));
		});

		assertTrue(isRowVersioningEnabled());
		assertEquals(List.of(), _log.getLogEntries());
	}

	public void testAutoCommitRestoredAfterEnabling() throws SQLException {
		withWriteConnection(connection -> {
			dialect(true).prepareDatabase(connection);
			assertFalse(connection.getAutoCommit());
		});

		assertTrue(isRowVersioningEnabled());
		assertEquals(List.of(), _log.getLogEntries());
	}

	/**
	 * The option is also switched on, if the first access to the pool borrows a connection.
	 */
	public void testEnabledByFirstBorrow() throws SQLException {
		withNewPool(true, pool -> {
			PooledConnection connection = pool.borrowWriteConnection();
			try {
				assertTrue(isRowVersioningEnabled());
			} finally {
				pool.releaseWriteConnection(connection);
			}
			assertEquals(List.of(), _log.getLogEntries());
		});
	}

	public void testSwitchedOffByConfiguration() throws SQLException {
		withNewPool(false, pool -> {
			pool.getSQLDialect();

			assertFalse(isRowVersioningEnabled());
			assertCommandLogged(Level.WARN);
		});
	}

	/**
	 * The transaction of another connection prevents switching on the option.
	 */
	public void testOpenTransaction() throws SQLException {
		withWriteConnection(connection -> {
			try (Connection other = _testPool.getDataSource().getConnection()) {
				other.setAutoCommit(false);
				execute(other, "CREATE TABLE " + TABLE + " (ID INT)");

				dialect(true).prepareDatabase(connection);
				assertFalse(connection.getAutoCommit());

				other.rollback();
			}
		});

		assertFalse(isRowVersioningEnabled());
		assertNotNull("Cause must be logged.", assertCommandLogged(Level.ERROR).getException().getElse(null));
	}

	public void testMissingPermission() throws SQLException {
		withWriteConnection(connection -> {
			execute(connection, "CREATE USER " + RESTRICTED_USER + " WITHOUT LOGIN");
			execute(connection, "ALTER ROLE db_ddladmin ADD MEMBER " + RESTRICTED_USER);
			connection.commit();
			try {
				execute(connection, "EXECUTE AS USER = '" + RESTRICTED_USER + "'");
				try {
					dialect(true).prepareDatabase(connection);
					assertFalse(connection.getAutoCommit());
				} finally {
					execute(connection, "REVERT");
				}
			} finally {
				execute(connection, "DROP USER " + RESTRICTED_USER);
				connection.commit();
			}
		});

		assertFalse(isRowVersioningEnabled());
		assertNotNull("Cause must be logged.", assertCommandLogged(Level.ERROR).getException().getElse(null));
	}

	private LogEntry assertCommandLogged(Level level) throws SQLException {
		String database;
		try (Connection connection = _testPool.getDataSource().getConnection()) {
			database = connection.getCatalog();
		}
		List<LogEntry> entries = _log.getLogEntries();
		assertEquals(entries.toString(), 1, entries.size());
		LogEntry entry = entries.get(0);
		assertEquals(level, entry.getPriority());
		String command =
			"ALTER DATABASE [" + database.replace("]", "]]") + "] SET READ_COMMITTED_SNAPSHOT ON;";
		assertTrue(entry.getMessage(), entry.getMessage().contains(command));
		return entry;
	}

	private void withNewPool(boolean enableRowVersioning, SQLConsumer<ConnectionPool> test) throws SQLException {
		CommonConfiguredConnectionPool.Config config =
			TypedConfiguration.copy((CommonConfiguredConnectionPool.Config) ((AbstractConnectionPool) _testPool).getConfig());
		config.setSQLDialect(dialectConfig(enableRowVersioning));
		ConnectionPool pool = CommonConfiguredConnectionPool.createConfiguredPool(config);
		try {
			test.accept(pool);
		} finally {
			pool.close();
		}
	}

	/**
	 * Calls the given test with the only connection to the database.
	 */
	private void withWriteConnection(SQLConsumer<PooledConnection> test) throws SQLException {
		PooledConnectionImpl connection =
			new PooledConnectionImpl(_testPool, Connection.TRANSACTION_READ_COMMITTED, false);
		connection.activate();
		try {
			test.accept(connection);
		} finally {
			connection.closeConnection(null);
		}
	}

	private static MSSQLHelper dialect(boolean enableRowVersioning) {
		return (MSSQLHelper) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(dialectConfig(enableRowVersioning));
	}

	private static MSSQLHelper.Config dialectConfig(boolean enableRowVersioning) {
		MSSQLHelper.Config config = TypedConfiguration.newConfigItem(MSSQLHelper.Config.class);
		config.setImplementationClass(MSSQLHelper.class);
		config.update(config.descriptor().getProperty(MSSQLHelper.Config.ENABLE_ROW_VERSIONING), enableRowVersioning);
		return config;
	}

	private void setRowVersioning(boolean enabled) throws SQLException {
		// The option can only be changed, if there is no other connection to the database.
		_testPool.clear();
		try (Connection connection = _testPool.getDataSource().getConnection()) {
			execute(connection, "ALTER DATABASE CURRENT SET READ_COMMITTED_SNAPSHOT " + (enabled ? "ON" : "OFF")
				+ " WITH NO_WAIT");
		}
	}

	private boolean isRowVersioningEnabled() throws SQLException {
		try (Connection connection = _testPool.getDataSource().getConnection()) {
			return queryInt(connection,
				"SELECT is_read_committed_snapshot_on FROM sys.databases WHERE database_id = DB_ID()") == 1;
		}
	}

	private static void execute(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute(sql);
		}
	}

	private static int queryInt(Connection connection, String sql) throws SQLException {
		try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
			assertTrue(result.next());
			return result.getInt(1);
		}
	}

	private interface SQLConsumer<T> {
		void accept(T value) throws SQLException;
	}

	public static Test suite() {
		if (DatabaseTestSetup.useOnlyDefaultDB()
			&& DatabaseTestSetup.DEFAULT_DB != DatabaseTestSetup.DBType.MSSQL_DB) {
			// The MS SQL Server is not part of the test run.
			return new TestSuite(TestMSSQLRowVersioning.class.getName());
		}
		return BasicTestSetup.createBasicTestSetup(
			DatabaseTestSetup.getDBTest(TestMSSQLRowVersioning.class, DatabaseTestSetup.DBType.MSSQL_DB));
	}

}
