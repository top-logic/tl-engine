/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.migration.processors;

import java.sql.SQLException;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.SetupKBHelper;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.DBConfiguration;
import com.top_logic.dob.schema.config.DBColumnType;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseConfiguration;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.KnowledgeBaseFactoryConfig;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.db2.migration.AlterColumnProcessor;
import com.top_logic.knowledge.service.migration.MigrationContext;

/**
 * Test of {@link AlterColumnProcessor}.
 *
 * <p>
 * The test works on a separate knowledge base in the database
 * {@link DatabaseTestSetup#MIGRATION_POOL_NAME}.
 * </p>
 */
public class TestAlterColumnProcessor extends AbstractDBKnowledgeBaseTest {

	/** Abstract table declaring {@link #COLUMN}. */
	private static final String ABSTRACT_TABLE = "AbstractUnit";

	/** Concrete sub table of {@link #ABSTRACT_TABLE} inheriting {@link #COLUMN}. */
	private static final String CONCRETE_TABLE = "Unit";

	/** Further concrete sub table of {@link #ABSTRACT_TABLE} inheriting {@link #COLUMN}. */
	private static final String OTHER_CONCRETE_TABLE = "Currency";

	/** String column declared in {@link #ABSTRACT_TABLE}. */
	private static final String COLUMN = "format";

	private static final int NEW_SIZE = 1234;

	private KnowledgeBaseConfiguration _kbConfig;

	private ConnectionPool _pool;

	private SetupKBHelper _setup;

	private DBKnowledgeBase _kb;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_kbConfig = migrationKBConfig();
		_pool = ConnectionPoolRegistry.getConnectionPool(_kbConfig.getConnectionPool());
		_setup = new SetupKBHelper(_kbConfig);
		_kb = _setup.setup();

		storeSchema(configuredSchema());
		try {
			assertColumnConfigured(CONCRETE_TABLE);
			assertColumnConfigured(OTHER_CONCRETE_TABLE);
		} catch (AssertionError | SQLException ex) {
			// JUnit does not call tearDown() after a failed setUp().
			tearDown();
			throw ex;
		}
	}

	/**
	 * Asserts that {@link #COLUMN} has its configured size and mandatory mode in the table of the
	 * given type.
	 *
	 * <p>
	 * The tables of the test database are only cleared but not recreated before each test, so that
	 * a change of the column a previous test did not undo would falsify the following tests.
	 * </p>
	 */
	private void assertColumnConfigured(String typeName) throws SQLException {
		DBAttribute configured = configuredColumn();
		DBColumn column = dbColumn(typeName);
		String context = "Column '" + COLUMN + "' of '" + typeName + "' changed by a previous test: ";
		assertEquals(context + "size", configured.getSQLSize(), column.getSize());
		assertEquals(context + "mandatory", configured.isSQLNotNull(), column.isMandatory());
	}

	private MOAttribute configuredAttribute() {
		return ((MOClass) _kb.getMORepository().getTypeOrNull(ABSTRACT_TABLE)).getAttribute(COLUMN);
	}

	private DBAttribute configuredColumn() {
		return configuredAttribute().getDbMapping()[0];
	}

	@Override
	protected void tearDown() throws Exception {
		_setup.tearDown();
		_setup = null;
		_kb = null;
		_pool = null;
		_kbConfig = null;
		super.tearDown();
	}

	/**
	 * Alters a column declared in an abstract table that is only inherited by the concrete sub
	 * tables, and checks that the tables with the changed column type are analyzed afterwards.
	 */
	public void testAlterColumnOfAbstractTable() throws Exception {
		assertTrue(((MOClass) _kb.getMORepository().getTypeOrNull(ABSTRACT_TABLE)).isAbstract());
		assertFalse(((MOClass) _kb.getMORepository().getTypeOrNull(CONCRETE_TABLE)).hasDeclaredAttribute(COLUMN));
		assertFalse(Integer.valueOf(NEW_SIZE).equals(storedColumn().getDBSize()));

		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(COLUMN);
		config.setDBSize(NEW_SIZE);

		BufferingProtocol log = migrate(TypedConfigUtil.createInstance(config));
		try {
			assertTrue("Stored schema not updated: " + log.getInfos(), log.getInfos().stream().anyMatch(
				info -> info.contains("Updating persistent schema of column '" + COLUMN + "' in table '"
					+ ABSTRACT_TABLE + "'.")));

			assertEquals(Integer.valueOf(NEW_SIZE), storedColumn().getDBSize());
			assertEquals(NEW_SIZE, dbColumn(CONCRETE_TABLE).getSize());
			assertEquals(NEW_SIZE, dbColumn(OTHER_CONCRETE_TABLE).getSize());
			assertTrue("Type change dropped mandatory.", dbColumn(CONCRETE_TABLE).isMandatory());
			assertTrue("Type change dropped mandatory.", dbColumn(OTHER_CONCRETE_TABLE).isMandatory());

			List<String> infos = log.getInfos();
			DBHelper sqlDialect = _pool.getSQLDialect();
			for (String typeName : new String[] { CONCRETE_TABLE, OTHER_CONCRETE_TABLE }) {
				String analyzed = "Analyzed table '" + dbTableName(typeName) + "'.";
				if (sqlDialect.supportsAnalyzeTable()) {
					assertEquals("Table not analyzed exactly once: " + infos, 1,
						infos.stream().filter(analyzed::equals).count());
				} else {
					assertFalse("Analyze without dialect support: " + infos, infos.contains(analyzed));
				}
			}
		} finally {
			migrate(restoreColumn(COLUMN));
		}
	}

	/**
	 * Only renames a column (and back), which does not change the column type, so that no table is
	 * analyzed.
	 */
	public void testNoAnalyzeWithoutTypeChange() throws Exception {
		String renamed = COLUMN + "Renamed";
		List<String> infos = migrate(renameColumn(COLUMN, renamed)).getInfos();
		try {
			assertNotAnalyzed(infos);
		} finally {
			infos = migrate(restoreColumn(renamed)).getInfos();
		}
		assertNotAnalyzed(infos);
	}

	private static void assertNotAnalyzed(List<String> infos) {
		assertTrue("Column not renamed: " + infos, infos.stream().anyMatch(info -> info.contains(": Rename to ")));
		assertFalse("Analyze without type change: " + infos,
			infos.stream().anyMatch(info -> info.startsWith("Analyzed table ")));
	}

	private String dbTableName(String typeName) {
		return ((MOClass) _kb.getMORepository().getTypeOrNull(typeName)).getDBMapping().getDBName();
	}

	/**
	 * Changes only the mandatory mode of a column (and back), which must keep the size of the
	 * column.
	 */
	public void testChangeMandatory() throws Exception {
		assertTrue(dbColumn(CONCRETE_TABLE).isMandatory());
		long size = dbColumn(CONCRETE_TABLE).getSize();

		migrate(changeMandatory(COLUMN, false));
		try {
			assertFalse(dbColumn(CONCRETE_TABLE).isMandatory());
			assertEquals(size, dbColumn(CONCRETE_TABLE).getSize());
		} finally {
			migrate(restoreColumn(COLUMN));
		}
		assertTrue(dbColumn(CONCRETE_TABLE).isMandatory());
		assertEquals(size, dbColumn(CONCRETE_TABLE).getSize());
	}

	/**
	 * Renames a column and changes its size and mandatory mode in one step, so that the type and
	 * mandatory changes must address the renamed column.
	 */
	public void testRenameAndChangeType() throws Exception {
		String renamed = COLUMN + "Renamed";
		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(COLUMN);
		config.setNewName(renamed);
		config.setNewMandatory(Boolean.FALSE);
		config.setDBSize(NEW_SIZE);
		List<String> infos = migrate(TypedConfigUtil.createInstance(config)).getInfos();
		try {
			String renameInfo = ": Rename to ";
			String dbName = infos.stream().filter(info -> info.contains(renameInfo)).findFirst()
				.map(info -> info.substring(info.indexOf(renameInfo) + renameInfo.length()).replaceAll("\\.$", ""))
				.orElseThrow(() -> new AssertionError("Column not renamed: " + infos));
			DBColumn column = dbColumn(CONCRETE_TABLE, dbName);
			assertEquals(NEW_SIZE, column.getSize());
			assertFalse(column.isMandatory());
		} finally {
			migrate(restoreColumn(renamed));
		}
	}

	/**
	 * The explicit database name of a column is part of the stored schema, until the column is
	 * renamed without such a name.
	 */
	public void testExplicitDatabaseName() throws Exception {
		assertNull(((DBConfiguration) storedColumn()).getDBName());
		String renamed = COLUMN + "Renamed";
		String dbName = "EXPLICIT_NAME";
		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(COLUMN);
		config.setNewName(renamed);
		config.setNewDbName(dbName);
		migrate(TypedConfigUtil.createInstance(config));
		try {
			assertEquals(dbName, ((DBConfiguration) storedColumn(renamed)).getDBName());
			assertNotNull(dbColumn(CONCRETE_TABLE, dbName));
		} finally {
			migrate(restoreColumn(renamed));
		}
		assertNull(((DBConfiguration) storedColumn()).getDBName());
		assertNotNull(dbColumn(CONCRETE_TABLE));
	}

	/**
	 * Restores the name, size and mandatory mode of the configured {@link #COLUMN}.
	 *
	 * <p>
	 * Each test that alters the column restores it, since the tables of the test database are only
	 * cleared but not recreated before the next test.
	 * </p>
	 *
	 * @param currentName
	 *        The current name of the column.
	 */
	private AlterColumnProcessor restoreColumn(String currentName) {
		MOAttribute configured = configuredAttribute();
		DBAttribute dbColumn = configuredColumn();
		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(currentName);
		if (!currentName.equals(COLUMN)) {
			config.setNewName(COLUMN);
		}
		config.setNewMandatory(Boolean.valueOf(configured.isMandatory()));
		config.setDBSize(Integer.valueOf(dbColumn.getSQLSize()));
		return TypedConfigUtil.createInstance(config);
	}

	private static AlterColumnProcessor changeMandatory(String column, boolean mandatory) {
		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(column);
		config.setNewMandatory(Boolean.valueOf(mandatory));
		return TypedConfigUtil.createInstance(config);
	}

	private static AlterColumnProcessor renameColumn(String column, String newName) {
		AlterColumnProcessor.Config<?> config =
			TypedConfiguration.newConfigItem(AlterColumnProcessor.Config.class);
		config.setTable(ABSTRACT_TABLE);
		config.setColumn(column);
		config.setNewName(newName);
		return TypedConfigUtil.createInstance(config);
	}

	private BufferingProtocol migrate(AlterColumnProcessor processor) throws SQLException {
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
	 * The definition of {@link #COLUMN} in {@link #ABSTRACT_TABLE} in the stored schema.
	 */
	private DBColumnType storedColumn() {
		return storedColumn(COLUMN);
	}

	private DBColumnType storedColumn(String name) {
		SchemaConfiguration stored;
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			stored = KBSchemaUtil.loadSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		} finally {
			_pool.releaseReadConnection(connection);
		}
		MetaObjectConfig table = (MetaObjectConfig) stored.getMetaObjects().getTypes().get(ABSTRACT_TABLE);
		assertNotNull("No table '" + ABSTRACT_TABLE + "' in stored schema.", table);
		for (AttributeConfig attribute : table.getAttributes()) {
			if (attribute.getAttributeName().equals(name)) {
				return (DBColumnType) attribute;
			}
		}
		fail("No column '" + name + "' in table '" + ABSTRACT_TABLE + "' of the stored schema.");
		return null;
	}

	private DBColumn dbColumn(String typeName) throws SQLException {
		MOClass type = (MOClass) _kb.getMORepository().getTypeOrNull(typeName);
		MOAttribute attribute = type.getAttribute(COLUMN);
		return dbColumn(typeName, attribute.getDbMapping()[0].getDBName());
	}

	private DBColumn dbColumn(String typeName, String columnName) throws SQLException {
		MOClass type = (MOClass) _kb.getMORepository().getTypeOrNull(typeName);
		String tableName = type.getDBMapping().getDBName();
		DBTable table = DBSchemaUtils.extractTable(_pool, DBSchemaFactory.createDBSchema(), tableName);
		assertNotNull("No table '" + tableName + "'.", table);
		for (DBColumn column : table.getColumns()) {
			if (column.getDBName().equalsIgnoreCase(columnName)) {
				return column;
			}
		}
		fail("No column '" + columnName + "' in table '" + tableName + "'.");
		return null;
	}

	private void storeSchema(SchemaConfiguration schema) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			KBSchemaUtil.storeSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, schema);
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/**
	 * The resolved schema of the configuration.
	 */
	private SchemaConfiguration configuredSchema() throws ConfigurationException, SQLException {
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		SchemaConfiguration resolved =
			context.getInstance(KBUtils.getSchemaConfig(_kbConfig).getConfig()).resolve(context).getConfig();
		return SchemaSetup.withExplicitLayout(resolved, _pool.getSQLDialect());
	}

	private static KnowledgeBaseConfiguration migrationKBConfig() throws ConfigurationException {
		KnowledgeBaseFactoryConfig factoryConfig = (KnowledgeBaseFactoryConfig) ApplicationConfig.getInstance()
			.getServiceConfiguration(KnowledgeBaseFactory.class);
		KnowledgeBaseConfiguration result = TypedConfiguration.copy(
			factoryConfig.getKnowledgeBases().get(PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME));
		result.update(result.descriptor().getProperty(KnowledgeBaseConfiguration.CONNECTION_POOL_PROPERTY),
			DatabaseTestSetup.MIGRATION_POOL_NAME);
		return result;
	}

	/**
	 * Suite of {@link TestAlterColumnProcessor}.
	 */
	public static Test suite() {
		return suite(TestAlterColumnProcessor.class);
	}

}
