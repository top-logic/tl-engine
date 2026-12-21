/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.migration.processors;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.OracleHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.processors.AddIndexOverflowProcessor;

/**
 * Test of {@link AddIndexOverflowProcessor}.
 *
 * <p>
 * The test works in the database {@link DatabaseTestSetup#MIGRATION_POOL_NAME}.
 * </p>
 */
public class TestAddIndexOverflowProcessor extends AbstractDBKnowledgeBaseTest {

	/** Index-organized table created without overflow segment. */
	private static final String TABLE = "TEST_IOT_NO_OVERFLOW";

	private ConnectionPool _pool;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_pool = ConnectionPoolRegistry.getConnectionPool(DatabaseTestSetup.MIGRATION_POOL_NAME);
	}

	@Override
	protected void tearDown() throws Exception {
		if (isOracle()) {
			dropTable();
		}
		_pool = null;
		super.tearDown();
	}

	/**
	 * Adds the overflow segment to an index-organized table created without one, so that wide
	 * columns can be added afterwards.
	 */
	public void testAddOverflow() throws Exception {
		if (!isOracle()) {
			List<String> infos = migrate().getInfos();
			assertTrue("Missing info: " + infos,
				infos.stream().anyMatch(info -> info.contains("no overflow segment to add")));
			return;
		}

		dropTable();
		execute("CREATE TABLE " + TABLE + " (K1 NUMBER(20) NOT NULL, K2 NUMBER(20) NOT NULL,"
			+ " V VARCHAR2(100 CHAR), PRIMARY KEY (K1, K2)) ORGANIZATION INDEX COMPRESS 1");
		execute("INSERT INTO " + TABLE + " (K1, K2, V) VALUES (1, 2, 'value')");
		assertTrue(tablesWithoutOverflow().contains(TABLE));

		List<String> infos = migrate().getInfos();
		assertTrue("Missing info: " + infos,
			infos.contains("Added an overflow segment to table '" + TABLE + "'."));
		assertFalse(tablesWithoutOverflow().contains(TABLE));

		// Fails with ORA-01429 without overflow segment.
		execute("ALTER TABLE " + TABLE
			+ " ADD (W1 VARCHAR2(2000 CHAR), W2 VARCHAR2(2000 CHAR), W3 NVARCHAR2(1024))");

		List<String> secondRun = migrate().getInfos();
		assertTrue("Unexpected second run: " + secondRun,
			secondRun.stream().noneMatch(info -> info.contains("'" + TABLE + "'")));
	}

	private boolean isOracle() throws SQLException {
		return _pool.getSQLDialect() instanceof OracleHelper;
	}

	private List<String> tablesWithoutOverflow() throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return AddIndexOverflowProcessor.tablesWithoutOverflow(connection);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private void dropTable() {
		try {
			execute("DROP TABLE " + TABLE + " PURGE");
		} catch (SQLException ex) {
			// Ignore: Table may not exist.
		}
	}

	private void execute(String sql) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			try (Statement statement = connection.createStatement()) {
				statement.execute(sql);
			}
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private BufferingProtocol migrate() throws SQLException {
		AddIndexOverflowProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AddIndexOverflowProcessor.Config.class);
		AddIndexOverflowProcessor processor = TypedConfigUtil.createInstance(config);
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection);
			processor.doMigration(context, log, connection);
			if (log.hasErrors()) {
				connection.rollback();
			} else {
				connection.commit();
			}
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		assertEquals("Errors: " + log.getErrors(), 0, log.getErrors().size());
		return log;
	}

	/**
	 * Suite of {@link TestAddIndexOverflowProcessor}.
	 */
	public static Test suite() {
		return suite(TestAddIndexOverflowProcessor.class);
	}

}
