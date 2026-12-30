/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBIndex;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.KnowledgeBaseFactoryConfig;
import com.top_logic.knowledge.service.PersistencyLayer;

/**
 * Test of {@link KBSchemaUtil#checkTables(Protocol, KnowledgeBase)}, and of the report when a
 * {@link KnowledgeBase} starts.
 */
@SuppressWarnings("javadoc")
public class TestTableDifferences extends BasicTestCase {

	/** A type without objects in this test. */
	private static final String TYPE = "ObjectLabel";

	/** A mandatory column of {@link #TYPE} with a unique index. */
	private static final String COLUMN = "label";

	private KnowledgeBase _kb;

	private DBTable _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kb = PersistencyLayer.getKnowledgeBase();
		_table = KBSchemaUtil.tableDefinitions(_kb).getTable(TYPE);
		recreateTable();
	}

	@Override
	protected void tearDown() throws Exception {
		recreateTable();
		super.tearDown();
	}

	private void recreateTable() throws SQLException {
		DBSchemaUtils.dropTable(pool(), _table.getDBName());
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			DBSchemaUtils.create(connection, _table);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	/** The tables of a new database match their definitions, whatever types the database reports. */
	public void testNewDatabase() throws SQLException {
		int tableCount = KBSchemaUtil.tableDefinitions(_kb).getTables().size();
		assertTrue("Tables of types and additional tables are checked: " + tableCount, tableCount > 20);
		long start = System.nanoTime();
		List<String> differences = differences();
		Logger.info("Compared " + tableCount + " tables in " + (System.nanoTime() - start) / 1000000 + " ms.",
			TestTableDifferences.class);
		assertEquals(List.of(), differences);
	}

	public void testMissingTable() throws SQLException {
		execute("DROP TABLE " + tableRef());
		assertEquals(List.of("Table '" + _table.getDBName() + "' is missing."), differences());
	}

	public void testMissingIndex() throws SQLException {
		dropIndex();
		assertDifference("Unique index '" + indexName() + "'");
	}

	public void testMissingColumn() throws SQLException {
		dropIndex();
		execute("ALTER TABLE " + tableRef() + " DROP COLUMN " + sql().columnRef(column().getDBName()));
		assertDifference("Column '" + column().getDBName() + "' is missing", "Unique index '" + indexName() + "'");
	}

	/** Differences are logged as one warning per table and do not prevent the start. */
	public void testStart() throws Exception {
		assertEquals(List.of(), startWarnings());

		dropIndex();
		execute("ALTER TABLE " + tableRef() + " DROP COLUMN " + sql().columnRef(column().getDBName()));

		List<String> warnings = startWarnings();
		assertEquals(warnings.toString(), 1, warnings.size());
		assertParts(warnings.get(0), "'" + _table.getDBName() + "'",
			"Column '" + column().getDBName() + "' is missing", "Unique index '" + indexName() + "'");
	}

	/** A missing primary key is created when the knowledge base starts. */
	public void testMissingPrimaryKey() throws Exception {
		dropPrimaryKey();
		assertDifference("Primary key has the columns []");

		assertEquals(List.of(), startWarnings());
		assertEquals(List.of(), differences());
	}

	/** The primary key is not created, if the rows violate it. */
	public void testMissingPrimaryKeyWithDuplicates() throws Exception {
		dropPrimaryKey();
		dropIndex();
		for (int n = 0; n < 2; n++) {
			insertRow("label" + n);
		}
		List<String> warnings = startWarnings();
		assertEquals(warnings.toString(), 1, warnings.size());
		assertParts(warnings.get(0), "'" + _table.getDBName() + "'", "Primary key has the columns []");

		execute("DELETE FROM " + tableRef());
		insertRow("label");
		assertEquals(1, startWarnings().size());
		assertDifference("Unique index '" + indexName() + "'");
	}

	/** Inserts a row with the same key each time. */
	private void insertRow(String label) throws SQLException {
		List<String> columns = new ArrayList<>();
		List<String> values = new ArrayList<>();
		for (DBColumn column : _table.getColumns()) {
			columns.add(sql().columnRef(column.getDBName()));
			values.add(column == column() ? "'" + label + "'" : "1");
		}
		execute("INSERT INTO " + tableRef() + " (" + String.join(", ", columns) + ") VALUES ("
			+ String.join(", ", values) + ")");
	}

	private void dropPrimaryKey() throws SQLException {
		String name = DBSchemaUtils.extractTable(pool(), _table.getDBName()).getTables().iterator().next()
			.getPrimaryKey().getName();
		execute(sql().dropPrimaryKey(_table.getDBName(), name));
	}

	/** Starts another knowledge base on the same database. */
	private List<String> startWarnings() throws ConfigurationException {
		KnowledgeBaseFactoryConfig config = (KnowledgeBaseFactoryConfig) ApplicationConfig.getInstance()
			.getServiceConfiguration(KnowledgeBaseFactory.class);
		KnowledgeBaseFactory factory =
			new KnowledgeBaseFactory(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.WARN, Level.ERROR), true);
		try {
			assertNotNull(factory.getKnowledgeBase(_kb.getName(), new AssertProtocol()));
		} finally {
			listener.deactivate();
			factory.destroyKnowledgeBase(_kb.getName());
		}
		return listener.getLogEntries().stream()
			.map(entry -> entry.getMessage())
			.filter(message -> message.contains("Table '"))
			.toList();
	}

	private void assertDifference(String... expected) throws SQLException {
		List<String> differences = differences();
		assertEquals(differences.toString(), 1, differences.size());
		assertParts(differences.get(0), "Table '" + _table.getDBName() + "' ");
		assertParts(differences.get(0), expected);
	}

	private static void assertParts(String message, String... expected) {
		for (String part : expected) {
			assertTrue(message, message.contains(part));
		}
	}

	private List<String> differences() throws SQLException {
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, _kb);
		return log.getErrors();
	}

	private DBColumn column() {
		return _table.getColumns().stream().filter(c -> c.getDBName().equalsIgnoreCase(COLUMN)).findFirst().get();
	}

	private String indexName() throws SQLException {
		DBIndex index = _table.getIndices().stream()
			.filter(i -> i.getColumns().contains(column())).findFirst().get();
		return sql().qualifiedName(_table.getDBName(), index.getDBName());
	}

	private void dropIndex() throws SQLException {
		execute(sql().dropIndex(indexName(), _table.getDBName()));
	}

	private String tableRef() throws SQLException {
		return sql().tableRef(_table.getDBName());
	}

	private DBHelper sql() throws SQLException {
		return pool().getSQLDialect();
	}

	private ConnectionPool pool() {
		return KBUtils.getConnectionPool(_kb);
	}

	private void execute(String statementSource) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			statement.execute(statementSource);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestTableDifferences.class);
	}

}
