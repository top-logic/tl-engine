/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import static com.top_logic.basic.db.model.DBSchemaFactory.*;
import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * Tests that a running query is stopped by the {@link CancelScope}s of its thread, see
 * {@link QueryCancellation}.
 */
@SuppressWarnings("javadoc")
public class TestQueryCancellation extends BasicTestCase {

	private static final String TABLE = "TestQueryCancellation";

	private static final String ID = "ID";

	private static final String VALUE = "VAL";

	/** Rows of the table; the slow query joins the table four times with itself. */
	private static final int ROWS = 100;

	/** Time in milliseconds the slow query runs before it is cancelled. */
	private static final long RUNNING = 300;

	/**
	 * Time in milliseconds after which a cancelled query must have stopped. Far below the time the
	 * slow query takes when it runs to its end.
	 */
	private static final long STOPPED = 5000;

	private static final String REASON = "Stopped by the test.";

	private ConnectionPool _pool;

	private DBSchema _schema;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();

		DBTable table = createTable(TABLE);
		DBColumn id = addColumn(table, ID);
		addColumn(table, VALUE);
		DBPrimary primaryKey = createPrimary();
		primaryKey.getColumnRefs().add(ref(id));
		table.setPrimaryKey(primaryKey);
		_schema = createDBSchema();
		_schema.getTables().add(table);
		DBSchemaUtils.recreateTables(_pool, _schema);

		CompiledStatement insert = query(
			parameters(parameterDef(DBType.LONG, ID), parameterDef(DBType.LONG, VALUE)),
			insert(table(TABLE), columnNames(ID, VALUE),
				expressions(parameter(DBType.LONG, ID), parameter(DBType.LONG, VALUE))))
					.toSql(_pool.getSQLDialect());
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			for (long n = 0; n < ROWS; n++) {
				insert.executeUpdate(connection, n, n);
			}
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private static DBColumn addColumn(DBTable table, String name) {
		DBColumn column = createColumn(name);
		column.setType(DBType.LONG);
		column.setMandatory(true);
		table.getColumns().add(column);
		return column;
	}

	@Override
	protected void tearDown() throws Exception {
		DBSchemaUtils.dropTables(_pool, _schema);
		_schema = null;
		_pool = null;
		super.tearDown();
	}

	/**
	 * Cancelling the general scope of the thread stops a running query with the cancellation of the
	 * scope, and the connection can be used afterwards.
	 */
	public void testCancelGeneralScope() throws Exception {
		CancelScope scope = new CancelScope();
		assertStoppedByCancel(scope, () -> CancelScope.bind(scope));
	}

	/**
	 * Cancelling the scope of the TL-Script evaluation stops a running query, too.
	 */
	public void testCancelEvalScope() throws Exception {
		CancelScope scope = new CancelScope();
		assertStoppedByCancel(scope, () -> EvalCancelScope.bind(scope));
	}

	private void assertStoppedByCancel(CancelScope scope, Binder binder) throws Exception {
		AtomicReference<Throwable> failure = new AtomicReference<>();
		AtomicLong ended = new AtomicLong();
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			TestFuture worker = inParallel(() -> {
				try (ThreadLocalBinding<CancelScope>.Handle binding = binder.bind()) {
					runSlowQuery(connection);
				} catch (Throwable ex) {
					failure.set(ex);
				} finally {
					ended.set(System.currentTimeMillis());
				}
			});
			Thread.sleep(RUNNING);
			long cancelled = System.currentTimeMillis();
			scope.cancel(REASON);
			worker.check("The query was not stopped.", STOPPED);

			assertTrue("Query stopped too late.", ended.get() - cancelled < STOPPED);
			Throwable ex = failure.get();
			assertNotNull("The query was not stopped.", ex);
			assertInstanceof(ex, AbortExecutionException.class);
			assertEquals(REASON, ex.getMessage());
			assertInstanceof(ex.getCause(), SQLException.class);

			assertEquals("The connection cannot be used after the cancel.", ROWS, count(connection));
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * The deadline of a scope stops a query as its timeout, even if nobody cancels the scope. Since
	 * the scope is not cancelled, the failure is the query's own.
	 */
	public void testDeadlineAsTimeout() throws Exception {
		CancelScope scope = new CancelScope();
		scope.setDeadline(System.currentTimeMillis() + 1000);
		PooledConnection connection = _pool.borrowReadConnection();
		try (ThreadLocalBinding<CancelScope>.Handle binding = EvalCancelScope.bind(scope)) {
			long start = System.currentTimeMillis();
			try {
				runSlowQuery(connection);
				fail("The query ran to its end despite the deadline.");
			} catch (SQLException ex) {
				// Expected: the query timeout of the driver.
			}
			assertTrue("The query stopped too late.", System.currentTimeMillis() - start < STOPPED);
		} finally {
			_pool.releaseReadConnection(connection);
		}
		assertFalse(scope.isCancelled());
	}

	/**
	 * A query in a scope that is cancelled already is not executed.
	 */
	public void testCancelledBeforeStart() throws Exception {
		CancelScope scope = new CancelScope();
		scope.cancel(REASON);
		PooledConnection connection = _pool.borrowReadConnection();
		try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(scope)) {
			try {
				count(connection);
				fail("A query was executed in a cancelled scope.");
			} catch (AbortExecutionException ex) {
				assertEquals(REASON, ex.getMessage());
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * While the cancellation is suppressed, a query runs in a cancelled scope, and a query that
	 * ran in a scope without being cancelled does not fail when the scope is cancelled later.
	 */
	public void testSuppressed() throws Exception {
		CancelScope scope = new CancelScope();
		PooledConnection connection = _pool.borrowReadConnection();
		try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(scope)) {
			assertEquals(ROWS, count(connection));

			scope.cancel(REASON);
			try (ThreadLocalBinding<Boolean>.Handle suppressed = QueryCancellation.suppress()) {
				assertEquals(ROWS, count(connection));
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private void runSlowQuery(PooledConnection connection) throws SQLException {
		DBHelper sql = _pool.getSQLDialect();
		String table = sql.tableRef(TABLE);
		String value = sql.columnRef(VALUE);
		CompiledStatement slow = new SimpleCompiledStatement(sql,
			"SELECT SUM(a." + value + " + b." + value + " + c." + value + " + d." + value + ") FROM "
				+ table + " a, " + table + " b, " + table + " c, " + table + " d");
		try (ResultSet result = slow.executeQuery(connection)) {
			while (result.next()) {
				// Read all.
			}
		}
	}

	private int count(PooledConnection connection) throws SQLException {
		DBHelper sql = _pool.getSQLDialect();
		CompiledStatement count =
			new SimpleCompiledStatement(sql, "SELECT COUNT(*) FROM " + sql.tableRef(TABLE));
		try (ResultSet result = count.executeQuery(connection)) {
			assertTrue(result.next());
			return result.getInt(1);
		}
	}

	/** Binds a scope to the current thread. */
	private interface Binder {
		ThreadLocalBinding<CancelScope>.Handle bind();
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(DatabaseTestSetup.getDBTest(TestQueryCancellation.class));
	}

}
