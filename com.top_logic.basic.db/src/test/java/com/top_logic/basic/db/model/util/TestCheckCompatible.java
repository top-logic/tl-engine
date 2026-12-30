/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.model.util;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBIndex.Kind;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;

/**
 * Test of {@link DBSchemaUtils#checkCompatible(Protocol, PooledConnection, DBSchema, boolean)}
 * comparing the tables of a database with their definitions.
 */
@SuppressWarnings("javadoc")
public class TestCheckCompatible extends BasicTestCase {

	private static final String TABLE = "TEST_COMPATIBLE";

	/** Name matched by {@link #TABLE}, if its '_' is interpreted as wildcard. */
	private static final String SIMILAR_TABLE = "TESTXCOMPATIBLE";

	private static final String ID = "ID";

	private static final String REV = "REV";

	private static final String NAME = "NAME";

	private static final String AMOUNT = "AMOUNT";

	private static final String INDEX = "NAME_IDX";

	private static final String UNIQUE_INDEX = "AMOUNT_IDX";

	private ConnectionPool _pool;

	private DBSchema _schema;

	private DBTable _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		_schema = DBSchemaFactory.createDBSchema();
		_table = createTable();
		DBSchemaUtils.recreateTables(_pool, _schema);
	}

	@Override
	protected void tearDown() throws Exception {
		DBSchemaUtils.dropTable(_pool, TABLE);
		DBSchemaUtils.dropTable(_pool, SIMILAR_TABLE);
		super.tearDown();
	}

	private DBTable createTable() {
		DBTable table = DBSchemaFactory.createTable(TABLE);
		_schema.getTables().add(table);
		DBColumn id = addColumn(table, ID, DBType.LONG, 0, true);
		DBColumn rev = addColumn(table, REV, DBType.LONG, 0, true);
		DBColumn name = addColumn(table, NAME, DBType.STRING, 100, false);
		DBColumn amount = addColumn(table, AMOUNT, DBType.INT, 0, false);

		DBPrimary primary = DBSchemaFactory.createPrimary();
		primary.getColumnRefs().add(DBSchemaFactory.ref(id));
		primary.getColumnRefs().add(DBSchemaFactory.ref(rev));
		table.setPrimaryKey(primary);

		addIndex(table, INDEX, Kind.DEFAULT, name, id);
		addIndex(table, UNIQUE_INDEX, Kind.UNIQUE, amount, id);
		return table;
	}

	private static DBColumn addColumn(DBTable table, String name, DBType type, int size, boolean mandatory) {
		DBColumn column = DBSchemaFactory.createColumn(name);
		column.setType(type);
		column.setSize(size);
		column.setMandatory(mandatory);
		table.getColumns().add(column);
		return column;
	}

	private static void addIndex(DBTable table, String name, Kind kind, DBColumn... columns) {
		DBIndex index = DBSchemaFactory.createIndex(name);
		index.setKind(kind);
		for (DBColumn column : columns) {
			index.getColumnRefs().add(DBSchemaFactory.ref(column));
		}
		table.getIndices().add(index);
	}

	public void testNoDifference() throws SQLException {
		assertEquals(List.of(), differences());
	}

	/** The columns of a table with a similar name are not columns of the checked table. */
	public void testSimilarTableName() throws SQLException {
		DBSchema similar = DBSchemaFactory.createDBSchema();
		DBTable table = DBSchemaFactory.createTable(SIMILAR_TABLE);
		addColumn(table, "OTHER", DBType.LONG, 0, true);
		similar.getTables().add(table);
		DBSchemaUtils.recreateTables(_pool, similar);

		assertEquals(List.of(), differences());
	}

	/** The names in the definition and in the database may differ in their case. */
	public void testNamesIgnoreCase() throws SQLException {
		DBSchema existing = DBSchemaUtils.extractTable(_pool, TABLE);
		_table.getColumn(NAME).setExplicitDBName(NAME.toLowerCase());
		_table.setExplicitDBName(TABLE.toLowerCase());

		BufferingProtocol log = new BufferingProtocol();
		DBSchemaUtils.checkCompatible(log, _pool.getSQLDialect(), _schema, existing, false);
		assertEquals(List.of(), log.getErrors());
	}

	public void testMissingTable() throws SQLException {
		execute("DROP TABLE " + table());
		assertDifferences("Table '" + TABLE + "' is missing.");
	}

	public void testMissingColumnAndIndexInOneMessage() throws SQLException {
		dropIndex(INDEX);
		execute("ALTER TABLE " + table() + " DROP COLUMN " + column(NAME));
		assertDifferences("Column 'NAME' is missing",
			"Index '" + indexName(INDEX) + "' with the columns [NAME, ID] is missing");
	}

	public void testMissingIndex() throws SQLException {
		dropIndex(INDEX);
		assertDifferences("Index '" + indexName(INDEX) + "' with the columns [NAME, ID] is missing");
	}

	/** An index with other columns or another uniqueness does not replace the defined one. */
	public void testChangedIndex() throws SQLException {
		dropIndex(INDEX);
		dropIndex(UNIQUE_INDEX);
		createIndex("INDEX", INDEX, ID, NAME);
		createIndex("INDEX", UNIQUE_INDEX, AMOUNT, ID);
		assertDifferences("Index '" + indexName(INDEX) + "' with the columns [NAME, ID] is missing",
			"Unique index '" + indexName(UNIQUE_INDEX) + "' with the columns [AMOUNT, ID] is missing");
	}

	/** The name of an index is irrelevant, additional indexes are no difference. */
	public void testRenamedAndAdditionalIndex() throws SQLException {
		dropIndex(INDEX);
		createIndex("INDEX", "RENAMED", NAME, ID);
		createIndex("INDEX", "ADDITIONAL", REV);
		assertEquals(List.of(), differences());
	}

	public void testPrimaryKey() throws SQLException {
		_table.getPrimaryKey().getColumnRefs().remove(1);
		assertDifferences("Primary key has the columns [ID, REV] instead of [ID]");

		_table.setPrimaryKey(null);
		assertDifferences("Primary key has the columns [ID, REV] instead of []");
	}

	public void testAdditionalColumn() throws SQLException {
		DBHelper sql = _pool.getSQLDialect();
		execute("ALTER TABLE " + table() + " ADD " + sql.columnRef("OPTIONAL") + " INT");
		assertEquals(List.of(), differences());

		execute("ALTER TABLE " + table() + " ADD " + sql.columnRef("REQUIRED") + " INT DEFAULT 0 NOT NULL");
		assertDifferences("Additional column 'REQUIRED' is mandatory");
	}

	public void testSmallerColumn() throws SQLException {
		_table.getColumn(NAME).setSize(50);
		assertEquals(List.of(), differences());

		_table.getColumn(NAME).setSize(101);
		assertDifferences("Column 'NAME' has the size 100 instead of 101");
	}

	public void testChangedType() throws SQLException {
		_table.getColumn(AMOUNT).setType(DBType.LONG);
		assertDifferences("Column 'AMOUNT' has the type INT instead of LONG");

		_table.getColumn(AMOUNT).setType(DBType.STRING);
		assertDifferences("Column 'AMOUNT' has the type INT instead of STRING");

		_table.getColumn(AMOUNT).setType(DBType.INT);
		_table.getColumn(NAME).setType(DBType.CLOB);
		assertDifferences("Column 'NAME' has the type STRING instead of CLOB");
	}

	/** A larger number type is a difference in the strict comparison only. */
	public void testLargerType() throws SQLException {
		_table.getColumn(AMOUNT).setType(DBType.SHORT);
		assertEquals(List.of(), differences(false));
		assertEquals(1, differences(true).size());
	}

	public void testMandatoryColumn() throws SQLException {
		_table.getColumn(ID).setMandatory(false);
		assertEquals("A key column is always mandatory.", List.of(), differences());

		addColumn(_table, "REQUIRED", DBType.INT, 0, false);
		execute("ALTER TABLE " + table() + " ADD " + column("REQUIRED") + " INT DEFAULT 0 NOT NULL");
		assertDifferences("Column 'REQUIRED' is mandatory, but defined as optional");
	}

	private void assertDifferences(String... expected) throws SQLException {
		List<String> differences = differences();
		assertEquals(differences.toString(), 1, differences.size());
		String expectedMessage = expected.length == 1 && expected[0].startsWith("Table ") ? expected[0]
			: "Table '" + TABLE + "' differs from its definition: " + String.join(". ", expected) + ".";
		assertEquals(expectedMessage, differences.get(0));
	}

	private List<String> differences() throws SQLException {
		return differences(false);
	}

	private List<String> differences(boolean strict) throws SQLException {
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			DBSchemaUtils.checkCompatible(log, connection, _schema, strict);
		} finally {
			_pool.releaseReadConnection(connection);
		}
		return log.getErrors();
	}

	private String table() throws SQLException {
		return _pool.getSQLDialect().tableRef(TABLE);
	}

	private String column(String name) throws SQLException {
		return _pool.getSQLDialect().columnRef(name);
	}

	private String indexName(String name) throws SQLException {
		return _pool.getSQLDialect().qualifiedName(TABLE, name);
	}

	private void dropIndex(String name) throws SQLException {
		execute(_pool.getSQLDialect().dropIndex(indexName(name), TABLE));
	}

	private void createIndex(String kind, String name, String... columns) throws SQLException {
		StringBuilder columnRefs = new StringBuilder();
		for (String column : columns) {
			columnRefs.append(columnRefs.isEmpty() ? "" : ",").append(column(column));
		}
		execute("CREATE " + kind + " " + column(indexName(name)) + " ON " + table() + "(" + columnRefs + ")");
	}

	private void execute(String sql) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			statement.execute(sql);
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(DatabaseTestSetup.getDBTest(TestCheckCompatible.class));
	}

}
