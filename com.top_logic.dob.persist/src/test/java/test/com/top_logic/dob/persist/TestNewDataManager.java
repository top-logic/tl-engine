/*
 * SPDX-FileCopyrightText: 2000 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.dob.persist;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import junit.extensions.ActiveTestSuite;
import junit.framework.AssertionFailedError;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import org.junit.Assume;

import test.com.top_logic.basic.TestFactory;
import test.com.top_logic.basic.TestUtils;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.basic.sql.CommitContextWrapper;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.DataObject;
import com.top_logic.dob.NamedValues;
import com.top_logic.dob.persist.DataManager;
import com.top_logic.dob.persist.NewDataManager;
import com.top_logic.dob.persist.NewDataManager.Statements;

/** Testcase for the {@link com.top_logic.dob.persist.NewDataManager}.
 *
 * @author    <a href="mailto:mga@top-logic.com">mga</a>
 */
public class TestNewDataManager extends AbstractDataManagerTest {

    private static final TestFactory TEST_FACTORY = new TestFactory() {
		@Override
		public Test createSuite(Class<? extends TestCase> testCase, String suiteName) {
			TestSuite suite = new ActiveTestSuite(suiteName);
	        suite.addTestSuite(TestNewDataManager.class);
	        suite.addTest(TestUtils.tryEnrichTestnames(new TestNewDataManager("testMassStore"), "ActiveTestSuite"));
			return suite;
		}
    };

	/** Table of the {@link com.top_logic.dob.persist.NewDataManager}. */
	private static final String DO_STORAGE_TABLE = "DO_STORAGE";

	/** Column holding the type of the stored object. */
	private static final String TYPE_COLUMN = "TYPE";

	/** Column holding the identifier of the stored object. */
	private static final String IDENTIFIER_COLUMN = "IDENTIFIER";

	/** Column holding the attribute name. */
	private static final String ATTR_COLUMN = "ATTR";

	/** Attribute changed by the tests for concurrent access. */
	private static final String VALUE_ATTRIBUTE = "value";

	/** Time a concurrent transaction holds its lock on the rows of an object. */
	private static final long LOCK_HOLD_MILLIS = 500;

	/** Time in which storing an object must complete while another object is locked. */
	private static final long INDEPENDENT_STORE_TIMEOUT_MILLIS = 2000;

	/**
     * Constructor for TestNewDataManager.
     */
    public TestNewDataManager(String name) {
        super(name);
    }

	/**
	 * Tests that storing a change of an object whose rows are locked by another transaction waits
	 * for the lock and does not drop the change.
	 */
	public void testNoLostUpdateWhileLocked() throws Exception {
		DataManager storage = getDataManager();
		DataObject original = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "initial" });
		String type = original.tTable().getName();
		TLID id = original.getIdentifier();
		store(storage, original);
		try {
			DataObject changed = loadNotNull(type, id);
			changed.setAttributeValue(VALUE_ATTRIBUTE, "changed");

			ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
			PooledConnection lockConnection = pool.borrowWriteConnection();
			try {
				int lockedRows = lockRows(lockConnection, type, id);
				assertTrue("No rows locked.", lockedRows > 0);

				TestFuture concurrentStore = inParallel(() -> store(storage, changed));
				try {
					concurrentStore.check(LOCK_HOLD_MILLIS);
				} catch (AssertionFailedError ex) {
					// The store waits for the lock, its result is checked below.
				}
				lockConnection.commit();

				concurrentStore.check();
			} finally {
				lockConnection.rollback();
				pool.releaseWriteConnection(lockConnection);
			}

			assertEquals("Change lost while the rows of the object were locked.", "changed",
				loadNotNull(type, id).getAttributeValue(VALUE_ATTRIBUTE));
		} finally {
			storage.delete(original);
		}
	}

	/**
	 * Tests that storing an object does not wait for an open transaction that stored another
	 * object.
	 */
	public void testIndependentObjectsDoNotBlock() throws Exception {
		DataManager storage = getDataManager();
		DataObject locked = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "locked" });
		DataObject independent = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "independent" });

		ConnectionPool pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		PooledConnection lockConnection = pool.borrowWriteConnection();
		try {
			assertTrue(storage.store(locked, new CommitContextWrapper(lockConnection)));

			TestFuture concurrentStore = inParallel(() -> store(storage, independent));
			try {
				concurrentStore.check("Storing an object waits for the open transaction that stored another object.",
					INDEPENDENT_STORE_TIMEOUT_MILLIS);
			} finally {
				lockConnection.rollback();
				concurrentStore.check();
			}
		} finally {
			lockConnection.rollback();
			pool.releaseWriteConnection(lockConnection);
			storage.delete(independent);
		}
	}

	/**
	 * Tests that {@link DataManager#store(DataObject)} runs again after a failure the SQL dialect
	 * reports as retryable.
	 */
	public void testStoreRetriesRetryableFailure() throws Exception {
		FailingDataManager storage = createFailingDataManager();
		DataObject object = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "stored" });
		try {
			storage.failWith(retryableFailure(storage.sqlDialect()));
			assertTrue(storage.store(object));
			assertEquals(2, storage.attempts());

			DataObject loaded = storage.load(object.tTable().getName(), object.getIdentifier());
			assertNotNull("Object not stored by the second attempt.", loaded);
			assertEquals("stored", loaded.getAttributeValue(VALUE_ATTRIBUTE));
		} finally {
			storage.delete(object);
		}
	}

	/**
	 * Tests that {@link DataManager#store(DataObject)} throws a failure the SQL dialect does not
	 * report as retryable without a further attempt.
	 */
	public void testStoreFailsAtOnceOnNonRetryableFailure() throws Exception {
		FailingDataManager storage = createFailingDataManager();
		DataObject object = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "stored" });
		SQLException failure = nonRetryableFailure(storage.sqlDialect());
		storage.failWith(failure);
		try {
			storage.store(object);
			fail("Expected the failure of the store.");
		} catch (SQLException ex) {
			assertSame(failure, ex);
		}
		assertEquals(1, storage.attempts());
		assertNull(storage.load(object.tTable().getName(), object.getIdentifier()));
	}

	/**
	 * Tests that {@link DataManager#delete(DataObject)} runs again after a failure the SQL dialect
	 * reports as retryable.
	 */
	public void testDeleteRetriesRetryableFailure() throws Exception {
		FailingDataManager storage = createFailingDataManager();
		DataObject object = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "stored" });
		store(storage, object);
		try {
			storage.failWith(retryableFailure(storage.sqlDialect()));
			assertTrue(storage.delete(object));
			assertEquals(2, storage.attempts());
			assertNull(storage.load(object.tTable().getName(), object.getIdentifier()));
		} finally {
			storage.delete(object);
		}
	}

	/**
	 * Tests that {@link DataManager#delete(DataObject)} throws a failure the SQL dialect does not
	 * report as retryable without a further attempt.
	 */
	public void testDeleteFailsAtOnceOnNonRetryableFailure() throws Exception {
		FailingDataManager storage = createFailingDataManager();
		DataObject object = new TestDataObject(new String[] { VALUE_ATTRIBUTE }, new Object[] { "stored" });
		store(storage, object);
		try {
			SQLException failure = nonRetryableFailure(storage.sqlDialect());
			storage.failWith(failure);
			try {
				storage.delete(object);
				fail("Expected the failure of the delete.");
			} catch (SQLException ex) {
				assertSame(failure, ex);
			}
			assertEquals(1, storage.attempts());
			assertNotNull(storage.load(object.tTable().getName(), object.getIdentifier()));
		} finally {
			storage.delete(object);
		}
	}

	private static FailingDataManager createFailingDataManager() {
		return (FailingDataManager) DataManagerFactory.createDataManager(FailingDataManager.class);
	}

	/**
	 * A deadlock as reported by the database of the given SQL dialect.
	 */
	private static SQLException retryableFailure(DBHelper sqlDialect) {
		List<SQLException> deadlocks = List.of(
			// MS SQL Server
			new SQLException("Simulated deadlock.", "40001", 1205),
			// H2
			new SQLException("Simulated deadlock.", "40001", 40001));
		for (SQLException deadlock : deadlocks) {
			if (sqlDialect.canRetry(deadlock)) {
				return deadlock;
			}
		}
		Assume.assumeTrue("No retryable failure known for " + sqlDialect.getClass().getName(), false);
		return null;
	}

	/**
	 * A failure the given SQL dialect does not report as retryable.
	 */
	private static SQLException nonRetryableFailure(DBHelper sqlDialect) {
		SQLException failure = new SQLException("Simulated syntax error.", "42000", 1);
		assertFalse(sqlDialect.canRetry(failure));
		return failure;
	}

	/**
	 * {@link NewDataManager} that fails its next attempts to store or delete with given
	 * exceptions and counts the attempts.
	 */
	public static class FailingDataManager extends NewDataManager {

		private final Deque<SQLException> _failures = new ArrayDeque<>();

		private int _attempts;

		/**
		 * Creates a {@link FailingDataManager}.
		 */
		public FailingDataManager(InstantiationContext context, Config config) throws SQLException {
			super(context, config);
		}

		/**
		 * Lets the next attempts fail with the given exceptions and resets the number of
		 * {@link #attempts()}.
		 */
		public synchronized void failWith(SQLException... failures) {
			_failures.clear();
			_failures.addAll(List.of(failures));
			_attempts = 0;
		}

		/**
		 * The number of attempts to store or delete since the last {@link #failWith(SQLException...)}.
		 */
		public synchronized int attempts() {
			return _attempts;
		}

		/**
		 * The SQL dialect of the database.
		 */
		public DBHelper sqlDialect() {
			return dbHelper;
		}

		private synchronized void attempt() throws SQLException {
			_attempts++;
			SQLException failure = _failures.poll();
			if (failure != null) {
				throw failure;
			}
		}

		@Override
		protected boolean internalStore(CommitContext context, String type, TLID id, NamedValues values)
				throws SQLException {
			attempt();
			return super.internalStore(context, type, id, values);
		}

		@Override
		protected boolean deleteChildren(CommitContext context, NamedValues anObject) throws SQLException {
			attempt();
			return super.deleteChildren(context, anObject);
		}
	}

	/**
	 * Locks the rows of the given object in the transaction of the given connection.
	 * 
	 * @return The number of locked rows.
	 */
	private static int lockRows(PooledConnection connection, String type, TLID id) throws SQLException {
		DBHelper sqlDialect = connection.getSQLDialect();
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT ");
		sql.append(sqlDialect.columnRef(ATTR_COLUMN));
		sql.append(" FROM ");
		sql.append(sqlDialect.tableRef(DO_STORAGE_TABLE));
		sql.append(sqlDialect.forUpdate1());
		sql.append(" WHERE ");
		sql.append(sqlDialect.columnRef(TYPE_COLUMN));
		sql.append("=");
		sqlDialect.appendCastExpression(sql, "?", DBType.STRING, Statements.TYPE_COLUMN_SIZE, 0, true);
		sql.append(" AND ");
		sql.append(sqlDialect.columnRef(IDENTIFIER_COLUMN));
		sql.append("=?");
		sql.append(sqlDialect.forUpdate2());

		try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
			statement.setString(1, type);
			IdentifierUtil.setId(statement, 2, id);
			int rows = 0;
			try (ResultSet result = statement.executeQuery()) {
				while (result.next()) {
					rows++;
				}
			}
			return rows;
		}
	}

    /**
     * the suite of tests to perform
     */
    public static Test suite() {
        return suite(TestNewDataManager.class, DataManagerFactory.NEW_DATA_MANAGER_DEFAULT_INSTANCE, TEST_FACTORY);
    }

    /**
     * main function for direct Testing.
     */
    public static void main (String[] args) {
        SHOW_TIME = true;
        Logger.configureStdout();
        
        junit.textui.TestRunner.run (suite ());
    }

}