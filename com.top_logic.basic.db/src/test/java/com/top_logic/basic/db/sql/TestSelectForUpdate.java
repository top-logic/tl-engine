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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Tests that a {@link SQLSelect#forUpdate()} statement locks the selected rows until the end of the
 * transaction.
 */
@SuppressWarnings("javadoc")
public class TestSelectForUpdate extends BasicTestCase {

	private static final String TABLE = "TestSelectForUpdate";

	private static final String ALIAS = "t";

	private static final String ID = "ID";

	private static final String VALUE = "VAL";

	private static final String ID_PARAM = "id";

	private static final String VALUE_PARAM = "value";

	/** Time in milliseconds a statement is observed to find out that it waits. */
	private static final long WAIT_OBSERVATION = 500;

	/** Time in milliseconds after which a statement that must not wait is considered to wait. */
	private static final long TIMEOUT = 10000;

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
			parameters(parameterDef(DBType.LONG, ID_PARAM), parameterDef(DBType.LONG, VALUE_PARAM)),
			insert(table(TABLE), columnNames(ID, VALUE),
				expressions(parameter(DBType.LONG, ID_PARAM), parameter(DBType.LONG, VALUE_PARAM))))
					.toSql(_pool.getSQLDialect());
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			insert.executeUpdate(connection, 1L, 10L);
			insert.executeUpdate(connection, 2L, 20L);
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
	 * A second transaction locking the same row waits for the end of the first one and then sees the
	 * value it has committed.
	 */
	public void testLockWaitsForLock() throws Exception {
		CompiledStatement lock = selectById(true);
		AtomicBoolean started = new AtomicBoolean();
		AtomicReference<List<Long>> seen = new AtomicReference<>();

		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			TestFuture second;
			try (ResultSet rows = lock.executeQuery(connection, 1L)) {
				assertTrue(rows.next());

				second = inParallel(() -> {
					PooledConnection other = _pool.borrowWriteConnection();
					try {
						started.set(true);
						seen.set(values(lock, other, 1L));
					} finally {
						_pool.releaseWriteConnection(other);
					}
				});

				Thread.sleep(WAIT_OBSERVATION);
				assertTrue(started.get());
				assertNull("Second transaction does not wait for the row locked by the first one.", seen.get());

				rows.updateLong(VALUE, 11L);
				rows.updateRow();
			}
			connection.commit();

			second.check("Second transaction failed to lock the row.", TIMEOUT);
			assertEquals(List.of(11L), seen.get());
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Neither a reader of the locked row nor a transaction locking another row waits.
	 */
	public void testOthersDoNotWait() throws Exception {
		CompiledStatement lock = selectById(true);
		CompiledStatement read = selectById(false);

		PooledConnection connection = _pool.borrowWriteConnection();
		try (ResultSet rows = lock.executeQuery(connection, 1L)) {
			assertTrue(rows.next());

			inParallel(() -> {
				PooledConnection other = _pool.borrowReadConnection();
				try {
					assertEquals(List.of(10L), values(read, other, 1L));
				} finally {
					_pool.releaseReadConnection(other);
				}
			}).check("Reader waits for the locked row.", TIMEOUT);

			inParallel(() -> {
				PooledConnection other = _pool.borrowWriteConnection();
				try {
					assertEquals(List.of(20L), values(lock, other, 2L));
				} finally {
					_pool.releaseWriteConnection(other);
				}
			}).check("Locking another row waits.", TIMEOUT);
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * Rows selected from a table without alias in a given order can be updated through the result.
	 */
	public void testUpdateOrderedRows() throws Exception {
		CompiledStatement lockAll = query(
			select(
				columns(columnDef(ID), columnDef(VALUE)),
				table(TABLE),
				inSet(column(ID), List.of(1L, 2L), DBType.LONG),
				orders(orderDescending(column(ID)))).forUpdate()).toSql(_pool.getSQLDialect());
		lockAll.setResultSetConfiguration(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE);

		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			List<Long> ids = new ArrayList<>();
			try (ResultSet rows = lockAll.executeQuery(connection)) {
				while (rows.next()) {
					ids.add(rows.getLong(1));
					rows.updateLong(2, rows.getLong(2) + 1);
					rows.updateRow();
				}
			}
			connection.commit();

			assertEquals(List.of(2L, 1L), ids);
			assertEquals(List.of(11L), values(selectById(false), connection, 1L));
			assertEquals(List.of(21L), values(selectById(false), connection, 2L));
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private CompiledStatement selectById(boolean forUpdate) throws SQLException {
		SQLSelect select = select(
			columns(columnDef(column(ALIAS, ID)), columnDef(column(ALIAS, VALUE))),
			table(TABLE, ALIAS),
			eqSQL(column(ALIAS, ID), parameter(DBType.LONG, ID_PARAM)));
		select.setForUpdate(forUpdate);
		CompiledStatement result =
			query(parameters(parameterDef(DBType.LONG, ID_PARAM)), select).toSql(_pool.getSQLDialect());
		if (forUpdate) {
			result.setResultSetConfiguration(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE);
		}
		return result;
	}

	private static List<Long> values(CompiledStatement select, PooledConnection connection, long id)
			throws SQLException {
		List<Long> result = new ArrayList<>();
		try (ResultSet rows = select.executeQuery(connection, id)) {
			while (rows.next()) {
				result.add(rows.getLong(2));
			}
		}
		return result;
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(DatabaseTestSetup.getDBTest(TestSelectForUpdate.class));
	}

}
