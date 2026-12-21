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
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import javax.sql.DataSource;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;

/**
 * Tests that a lazily initialized {@link ConnectionPool} prepares the database before it hands out
 * its first connection.
 * 
 * @see DBHelper#prepareDatabase(PooledConnection)
 */
@SuppressWarnings("javadoc")
public class TestConnectionPoolInitialization extends BasicTestCase {

	private static final String TABLE = "PREPARED";

	private static final String SQL_STATE = "08001";

	private static final int PARALLEL = 8;

	private static final AtomicInteger DATABASE_COUNTER = new AtomicInteger();

	/** URL of the database of the current test. */
	private static String _url;

	/** Number of attempts to open a connection. */
	private static final AtomicInteger OPENED = new AtomicInteger();

	/** Number of completed preparations. */
	private static final AtomicInteger PREPARED = new AtomicInteger();

	private static volatile boolean _databaseDown;

	private static volatile Preparation _preparation;

	private ConnectionPool _pool;

	/** Action executed while preparing the database. */
	interface Preparation {
		void prepare(DBHelper dialect, PooledConnection connection) throws SQLException;
	}

	/** {@link DataSource} of a database that can be down. */
	public static class TestingDataSource extends DataSourceProxy {

		private final DataSource _impl;

		public TestingDataSource() throws Exception {
			Properties options = new Properties();
			options.setProperty("URL", _url);
			options.setProperty("user", "sa");
			options.setProperty("password", "");
			_impl = new H2DataSourceProxy(options);
		}

		@Override
		protected DataSource impl() {
			return _impl;
		}

		@Override
		public Connection getConnection() throws SQLException {
			OPENED.incrementAndGet();
			if (_databaseDown) {
				throw new SQLException("Database is down.", SQL_STATE);
			}
			return super.getConnection();
		}
	}

	/** {@link H2Helper} that needs a table in the database. */
	public static class TestingDialect extends H2Helper {

		@CalledByReflection
		public TestingDialect(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public void prepareDatabase(PooledConnection connection) throws SQLException {
			_preparation.prepare(this, connection);
			try (Statement statement = connection.createStatement()) {
				statement.execute("CREATE TABLE IF NOT EXISTS " + TABLE + " (ID INT)");
			}
			PREPARED.incrementAndGet();
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_url = "jdbc:h2:mem:" + TestConnectionPoolInitialization.class.getSimpleName()
			+ DATABASE_COUNTER.incrementAndGet() + ";DB_CLOSE_DELAY=-1";
		OPENED.set(0);
		PREPARED.set(0);
		_databaseDown = false;
		_preparation = (dialect, connection) -> {
			// Nothing special.
		};
		_pool = CommonConfiguredConnectionPool.createConfiguredPool(config());
		assertEquals("Pool must be initialized lazily.", 0, OPENED.get());
	}

	@Override
	protected void tearDown() throws Exception {
		_databaseDown = false;
		try (Connection connection = new TestingDataSource().getConnection();
				Statement statement = connection.createStatement()) {
			statement.execute("SHUTDOWN");
		}
		_pool.close();
		_pool = null;
		super.tearDown();
	}

	public void testPreparedBeforeFirstRead() throws SQLException {
		_preparation = (dialect, connection) -> assertOnlyConnection(connection);

		PooledConnection connection = _pool.borrowReadConnection();
		assertEquals(1, PREPARED.get());
		assertPrepared(connection);
		_pool.releaseReadConnection(connection);

		assertEquals("Initialized only once.", 1, PREPARED.get());
	}

	public void testPreparedBeforeFirstWrite() throws SQLException {
		_preparation = (dialect, connection) -> assertOnlyConnection(connection);

		useWriteConnection();
		useWriteConnection();

		assertEquals("Initialized only once.", 1, PREPARED.get());
	}

	/**
	 * The preparation may access the pool, even if the pool offers only a single connection.
	 */
	public void testNestedBorrow() throws SQLException {
		_preparation = (dialect, connection) -> {
			assertSame(dialect, connection.getSQLDialect());
			assertSame(dialect, _pool.getSQLDialect());

			PooledConnection write = _pool.borrowWriteConnection();
			try {
				assertSame(dialect, write.getSQLDialect());
				PooledConnection read = _pool.borrowReadConnection();
				try (Statement statement = read.createStatement()) {
					statement.execute("SELECT 1");
				} finally {
					_pool.releaseReadConnection(read);
				}
			} finally {
				_pool.releaseWriteConnection(write);
			}
		};

		useWriteConnection();

		assertEquals(1, PREPARED.get());
	}

	public void testConcurrentFirstBorrow() throws Exception {
		_preparation = (dialect, connection) -> awaitWaiting(PARALLEL - 1);

		parallelTest(PARALLEL, id -> this::useWriteConnection);

		assertEquals("Exactly one thread initializes.", 1, PREPARED.get());
	}

	/**
	 * Threads waiting for an initialization that fails do not try on their own.
	 */
	public void testConcurrentFailure() throws Exception {
		_preparation = (dialect, connection) -> {
			awaitWaiting(PARALLEL - 1);
			throw new SQLException("Expected failure.");
		};
		// All failed connections are held at the same time.
		_pool = CommonConfiguredConnectionPool.createConfiguredPool(config(PARALLEL));
		CountDownLatch borrowed = new CountDownLatch(PARALLEL);

		parallelTest(PARALLEL, id -> () -> {
			PooledConnection connection = _pool.borrowReadConnection();
			borrowed.countDown();
			borrowed.await();
			assertUseFails(connection, "Expected failure.");
			_pool.releaseReadConnection(connection);
		});

		assertEquals("Only a single initialization connects to the database.", 1, OPENED.get());
	}

	public void testDatabaseDownAtFirstBorrow() throws SQLException {
		_databaseDown = true;

		PooledConnection connection = _pool.borrowWriteConnection();
		int attempts = OPENED.get();
		try {
			SQLException failure = assertUseFails(connection, "Database is down.");
			assertEquals(SQL_STATE, failure.getSQLState());
			assertEquals("The failure is reported without connecting again.", attempts, OPENED.get());
			assertFailure("Database is down.", () -> connection.getSQLDialect());

			_databaseDown = false;
			assertUseFails(connection, "Database is down.");

			// The next borrow initializes the pool, even if it is nested.
			PooledConnection nested = _pool.borrowReadConnection();
			assertEquals(1, PREPARED.get());
			assertPrepared(nested);
			_pool.releaseReadConnection(nested);

			assertPrepared(connection);
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		useWriteConnection();
		assertEquals(1, PREPARED.get());
	}

	/**
	 * A database that is not prepared is not used.
	 */
	public void testFailingPreparation() throws SQLException {
		_preparation = (dialect, connection) -> {
			throw new SQLException("Expected failure.");
		};
		PooledConnection connection = _pool.borrowReadConnection();
		assertUseFails(connection, "Expected failure.");
		_pool.releaseReadConnection(connection);
		assertFailure("Expected failure.", () -> _pool.getSQLDialect());

		_preparation = (dialect, preparing) -> {
			// Succeeds.
		};
		useWriteConnection();
		assertEquals(1, PREPARED.get());
	}

	/**
	 * Testing a borrowed connection does not hide the failure of the initialization.
	 */
	public void testConnectionTest() throws SQLException {
		CommonConfiguredConnectionPool.Config config = config();
		config.getReadPool().setTestOnBorrow(true);
		_pool = CommonConfiguredConnectionPool.createConfiguredPool(config);
		_databaseDown = true;

		PooledConnection connection = _pool.borrowReadConnection();
		int attempts = OPENED.get();
		assertUseFails(connection, "Database is down.");
		assertEquals(attempts, OPENED.get());
		_pool.releaseReadConnection(connection);

		_databaseDown = false;
		useWriteConnection();
		assertEquals(1, PREPARED.get());
	}

	public void testGivenDialect() throws Exception {
		DBHelper dialect = dialect();
		ConnectionPool pool = new CommonConfiguredConnectionPool(new TestingDataSource(), dialect, config());

		PooledConnection connection = pool.borrowWriteConnection();
		assertSame(dialect, connection.getSQLDialect());
		pool.releaseWriteConnection(connection);

		assertEquals(0, PREPARED.get());
		assertEquals(0, OPENED.get());
	}

	public void testDirectConnectionPool() throws Exception {
		ConnectionPool pool =
			new DirectConnectionPool(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config());

		PooledConnection connection = pool.borrowWriteConnection();
		assertEquals("Borrowing does not initialize the pool.", 0, OPENED.get());
		assertTrue(connection.getSQLDialect() instanceof TestingDialect);
		pool.releaseWriteConnection(connection);

		assertEquals(1, PREPARED.get());
	}

	private void useWriteConnection() throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			assertEquals(1, PREPARED.get());
			assertPrepared(connection);
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Waits until the given number of threads wait for the initialization of the pool.
	 */
	private void awaitWaiting(int threads) {
		ReentrantLock lock = (ReentrantLock) getValueByReflection(_pool, "_initLock");
		while (lock.getQueueLength() < threads) {
			Thread.onSpinWait();
		}
	}

	private static void assertPrepared(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM " + TABLE)) {
			assertTrue(result.next());
		}
	}

	private static void assertOnlyConnection(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.SESSIONS")) {
			assertTrue(result.next());
			assertEquals("No other connection must be open.", 1, result.getInt(1));
		}
	}

	private static SQLException assertUseFails(Connection connection, String message) {
		return assertFailure(message, () -> connection.createStatement());
	}

	private static SQLException assertFailure(String message, SQLAccess access) {
		try {
			access.run();
		} catch (SQLException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(message));
			return ex;
		}
		fail("Failure expected: " + message);
		return null;
	}

	private interface SQLAccess {
		void run() throws SQLException;
	}

	private static CommonConfiguredConnectionPool.Config config() {
		return config(1);
	}

	private static CommonConfiguredConnectionPool.Config config(int size) {
		CommonConfiguredConnectionPool.Config config =
			TypedConfiguration.newConfigItem(CommonConfiguredConnectionPool.Config.class);
		config.setName(TestConnectionPoolInitialization.class.getSimpleName());
		config.getDataSource().setDriverClassName(TestingDataSource.class.getName());
		config.getReadPool().setMaxActive(size);
		config.setSQLDialect(dialect().getConfig());
		return config;
	}

	private static DBHelper dialect() {
		return DBHelper.createDefaultInstance(TestingDialect.class);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(TestConnectionPoolInitialization.class);
	}

}
