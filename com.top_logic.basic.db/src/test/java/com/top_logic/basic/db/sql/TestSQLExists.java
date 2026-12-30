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
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Tests executing statements with {@link SQLExists}.
 */
@SuppressWarnings("javadoc")
public class TestSQLExists extends BasicTestCase {

	private static final String OBJECTS = "TestSQLExistsObj";

	private static final String LINKS = "TestSQLExistsLink";

	private static final String ID = "ID";

	private static final String SOURCE = "SRC";

	private static final String ATTR = "ATTR";

	private static final String PARAM = "attr";

	private ConnectionPool _pool;

	private DBSchema _schema;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();

		_schema = createDBSchema();
		DBTable objects = createTable(OBJECTS);
		addColumn(objects, ID, true);
		_schema.getTables().add(objects);
		DBTable links = createTable(LINKS);
		addColumn(links, SOURCE, false);
		addColumn(links, ATTR, true);
		_schema.getTables().add(links);
		DBSchemaUtils.recreateTables(_pool, _schema);

		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			for (long id = 1; id <= 4; id++) {
				insert(connection, OBJECTS, id, ID);
			}
			// The object 1 has no link, 2 only with attribute 10, 3 only with 20, 4 with both.
			insertLink(connection, 2L, 10);
			insertLink(connection, 2L, 10);
			insertLink(connection, 3L, 20);
			insertLink(connection, 4L, 10);
			insertLink(connection, 4L, 20);
			insertLink(connection, null, 10);
			insertLink(connection, null, 20);
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private static void addColumn(DBTable table, String name, boolean mandatory) {
		DBColumn column = createColumn(name);
		column.setType(DBType.LONG);
		column.setMandatory(mandatory);
		table.getColumns().add(column);
	}

	private void insert(PooledConnection connection, String table, long value, String column) throws SQLException {
		query(SQLFactory.insert(table(table), columnNames(column), expressions(literalLong(value))))
			.toSql(_pool.getSQLDialect()).executeUpdate(connection);
	}

	private void insertLink(PooledConnection connection, Long source, long attr) throws SQLException {
		query(SQLFactory.insert(table(LINKS), columnNames(SOURCE, ATTR),
			expressions(literal(DBType.LONG, source), literalLong(attr))))
				.toSql(_pool.getSQLDialect()).executeUpdate(connection);
	}

	@Override
	protected void tearDown() throws Exception {
		DBSchemaUtils.dropTables(_pool, _schema);
		_schema = null;
		_pool = null;
		super.tearDown();
	}

	public void testExists() throws SQLException {
		SQLExpression byParam = eqSQL(column("l", ATTR), parameter(DBType.LONG, PARAM));

		assertEquals(set(2L, 4L), search(exists(links(byParam)), parameterDef(DBType.LONG, PARAM), 10L));
		assertEquals(set(1L, 3L), search(not(exists(links(byParam))), parameterDef(DBType.LONG, PARAM), 10L));
		assertEquals(set(1L, 2L), search(not(exists(links(byParam))), parameterDef(DBType.LONG, PARAM), 20L));
		assertEquals(set(1L, 2L, 3L, 4L),
			search(not(exists(links(byParam))), parameterDef(DBType.LONG, PARAM), 30L));
	}

	public void testSetParameter() throws SQLException {
		SQLExpression bySetParam = inSet(column("l", ATTR), setParameter(PARAM, DBType.LONG));

		assertEquals(set(1L),
			search(not(exists(links(bySetParam))), setParameterDef(PARAM, DBType.LONG), Arrays.asList(10L, 20L)));
		assertEquals(set(1L, 2L),
			search(not(exists(links(bySetParam))), setParameterDef(PARAM, DBType.LONG), Arrays.asList(20L, 30L)));
	}

	private static SQLSelect links(SQLExpression filter) {
		return select(
			columns(columnDef(column("l", SOURCE))),
			table(LINKS, "l"),
			and(eqSQL(column("l", SOURCE), column("o", ID)), filter));
	}

	private Set<Long> search(SQLExpression where, SQLQuery.Parameter parameter, Object argument)
			throws SQLException {
		CompiledStatement statement =
			query(parameters(parameter), select(columns(columnDef(column("o", ID))), table(OBJECTS, "o"), where))
				.toSql(_pool.getSQLDialect());

		Set<Long> result = new HashSet<>();
		PooledConnection connection = _pool.borrowReadConnection();
		try (ResultSet resultSet = statement.executeQuery(connection, argument)) {
			while (resultSet.next()) {
				assertTrue(result.add(resultSet.getLong(1)));
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
		return result;
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(DatabaseTestSetup.getDBTest(TestSQLExists.class));
	}

}
