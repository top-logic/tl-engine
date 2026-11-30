/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.DatabaseTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.attr.MOAttributeImpl;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.ex.DuplicateAttributeException;
import com.top_logic.dob.meta.MOClassImpl;
import com.top_logic.knowledge.security.SecurityStorage;

/**
 * Test of {@link InvalidateSecurityStorageProcessor}.
 */
public class TestInvalidateSecurityStorageProcessor extends BasicTestCase {

	private static final MOClassImpl SECURITY_STORAGE_TABLE;
	static {
		MOClassImpl type = new MOClassImpl(SecurityStorage.SECURITY_STORAGE_OBJECT_NAME);
		type.setDBName(SecurityStorage.TABLE_NAME);
		try {
			type.addAttribute(column(SecurityStorage.ATTRIBUTE_GROUP, MOPrimitive.LONG, DBType.LONG));
			type.addAttribute(column(SecurityStorage.ATTRIBUTE_BUSINESS_OBJECT, MOPrimitive.LONG, DBType.LONG));
			type.addAttribute(column(SecurityStorage.ATTRIBUTE_ROLE, MOPrimitive.LONG, DBType.LONG));
			type.addAttribute(column(SecurityStorage.ATTRIBUTE_REASON, MOPrimitive.SHORT, DBType.SHORT));
		} catch (DuplicateAttributeException ex) {
			throw new UnreachableAssertion(ex);
		}
		SECURITY_STORAGE_TABLE = type;
	}

	private ConnectionPool _pool;

	private DBSchema _schema;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getDefaultConnectionPool();
		_schema = DBSchemaUtils.newDBSchema();
		_schema.getTables().add(SchemaSetup.createTable(SECURITY_STORAGE_TABLE));
		DBSchemaUtils.recreateTables(_pool, _schema);
	}

	@Override
	protected void tearDown() throws Exception {
		DBSchemaUtils.dropTables(_pool, _schema);
		_pool = null;
		super.tearDown();
	}

	/**
	 * The processor inserts the dirty flag once, a second run adds no further flag.
	 */
	public void testMarksDirtyOnce() throws SQLException {
		assertEquals(0, countDirtyFlags());

		BufferingProtocol log = migrate();
		assertFalse(log.hasErrors());
		assertEquals(1, countDirtyFlags());

		log = migrate();
		assertFalse(log.hasErrors());
		assertEquals("The flag must not be inserted twice.", 1, countDirtyFlags());
	}

	/**
	 * Without a security storage table, the processor does nothing.
	 */
	public void testNoTable() throws SQLException {
		DBSchemaUtils.dropTables(_pool, _schema);

		BufferingProtocol log = migrate();
		assertFalse(log.hasErrors());
		assertFalse(existsTable());

		DBSchemaUtils.recreateTables(_pool, _schema);
	}

	private BufferingProtocol migrate() throws SQLException {
		InvalidateSecurityStorageProcessor processor = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(TypedConfiguration.newConfigItem(InvalidateSecurityStorageProcessor.Config.class));
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			processor.doMigration(null, log, connection);
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		return log;
	}

	private boolean existsTable() throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return DBSchemaUtils.exists(connection, SecurityStorage.TABLE_NAME);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private int countDirtyFlags() throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			String query = "SELECT COUNT(*) FROM " + sql.tableRef(SecurityStorage.TABLE_NAME)
				+ " WHERE " + sql.columnRef(SecurityStorage.ATTRIBUTE_REASON) + "=?";
			try (PreparedStatement statement = connection.prepareStatement(query)) {
				statement.setObject(1, SecurityStorage.REASON_DIRTY);
				try (ResultSet result = statement.executeQuery()) {
					assertTrue(result.next());
					return result.getInt(1);
				}
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private static MOAttributeImpl column(String name, MOPrimitive type, DBType dbType) {
		return new MOAttributeImpl(name, name, type, true, false, dbType, 0, 0);
	}

	/**
	 * Suite running the test on each configured database.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(DatabaseTestSetup.getDBTest(TestInvalidateSecurityStorageProcessor.class));
	}

}
