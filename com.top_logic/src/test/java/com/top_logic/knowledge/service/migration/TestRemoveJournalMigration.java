/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.TestingConnectionPoolRegistryAccess;
import test.com.top_logic.basic.TestingConnectionPoolRegistryAccess.PoolRef;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.SetupKBHelper;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Log;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.model.DBColumn;
import com.top_logic.basic.db.model.DBForeignKey;
import com.top_logic.basic.db.model.DBPrimary;
import com.top_logic.basic.db.model.DBSchema;
import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dsa.DatabaseAccessException;
import com.top_logic.knowledge.service.InitialTableSetup;
import com.top_logic.knowledge.service.KnowledgeBaseConfiguration;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.KnowledgeBaseFactoryConfig;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;

/**
 * Test of the migration <code>Ticket_9788_remove_journal</code> that drops the tables of the
 * journal of changes and removes its type provider from the stored schema.
 *
 * <p>
 * Each test starts a {@link MigrationService} on a separate knowledge base in the database
 * {@link DatabaseTestSetup#MIGRATION_POOL_NAME}, whose stored version is the one before the
 * migration. The service does not know the migrations that are based on the tested one: the tables of
 * the knowledge base already have the current schema, so that those migrations cannot be applied.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestRemoveJournalMigration extends AbstractDBKnowledgeBaseTest {

	private static final String MODULE = "tl";

	private static final String MIGRATION = "Ticket_9788_remove_journal";

	private static final String PROVIDER = "journalTypes";

	/** The type provider as an application with the journal has stored it, its class does not exist. */
	private static final String PROVIDER_CONFIG = "<provider name=\"" + PROVIDER + "\">"
		+ "<impl class=\"com.top_logic.knowledge.journal.FlexJournalManager$JournalTypes\"/>"
		+ "</provider>";

	private static final String PROVIDERS_END = "</providers>";

	private static final String LINES = "JOURNAL_LINE_STORAGE";

	private static final String ENTRIES = "JOURNAL_ENTRY_STORAGE";

	/** Tables with a foreign key to {@link #ENTRIES}. */
	private static final List<String> ATTRIBUTES =
		List.of("JOURNAL_ATTRIBUTE_PRE", "JOURNAL_ATTRIBUTE_POST", "JOURNAL_ATTRIBUTE_MESSAGE");

	private static final List<String> VALUE_TYPES = List.of("JournalPreValue", "JournalPostValue");

	private static final List<String> BINARY_VALUE_TYPES = List.of("JournalPreBinaryValue", "JournalPostBinaryValue");

	private static final List<String> ALL_TABLES = List.of(LINES, ENTRIES, "JOURNAL_ATTRIBUTE_PRE",
		"JOURNAL_ATTRIBUTE_POST", "JOURNAL_ATTRIBUTE_MESSAGE", "JOURNAL_PRE_VALUE", "JOURNAL_POST_VALUE",
		"JOURNAL_PRE_BINARY_VALUE", "JOURNAL_POST_BINARY_VALUE");

	private static final String COMMIT_ID = "COMMIT_ID";

	private static final String IDENTIFIER = "IDENTIFIER";

	private ConnectionPool _pool;

	private SetupKBHelper _setup;

	private Version _version;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		KnowledgeBaseConfiguration kbConfig = migrationKBConfig();
		_pool = ConnectionPoolRegistry.getConnectionPool(kbConfig.getConnectionPool());
		_setup = new SetupKBHelper(kbConfig);
		_setup.setup();

		BufferingProtocol log = new BufferingProtocol();
		_version = MigrationUtil.newVersion(MODULE, MIGRATION);
		MigrationConfig migration = MigrationUtil.readMigrationConfig(log, _version);
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			KBSchemaUtil.storeSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME,
				new MigrationContext(log, connection).getApplicationSchema());
			MigrationUtil.updateStoredVersions(log, connection,
				MigrationUtil.getMaximalVersions(MigrationUtil.getVersionsByModule(log,
					withoutSuccessors(MigrationUtil.readMigrationScripts(log, MigrationUtil.getMigrationModules())))));
			MigrationUtil.updateStoredVersions(log, connection, List.of(migration.getDependencies().get(MODULE)));
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		assertEquals("Errors: " + log.getErrors(), List.of(), log.getErrors());
	}

	@Override
	protected void tearDown() throws Exception {
		dropJournalTables();
		_setup.tearDown();
		_setup = null;
		_pool = null;
		super.tearDown();
	}

	/** The tables of a database with branches are dropped with their content. */
	public void testMultipleBranches() throws Exception {
		doTestAllTables(true);
	}

	/** The tables of a database without branches are dropped with their content. */
	public void testSingleBranch() throws Exception {
		doTestAllTables(false);
	}

	private void doTestAllTables(boolean multipleBranches) throws Exception {
		DBSchema schema = DBSchemaUtils.newDBSchema();
		addLogTables(schema);
		addValueTables(schema, multipleBranches);
		create(schema);
		insertEntry();
		storeJournalSchema();
		assertEquals(ALL_TABLES, existingTables());

		startMigration();

		assertMigrated();
	}

	/** A database with only a part of the tables is migrated. */
	public void testSomeTables() throws Exception {
		DBSchema schema = DBSchemaUtils.newDBSchema();
		addLogTables(schema);
		schema.getTables().removeIf(table -> table.getName().equals(ATTRIBUTES.get(1)));
		create(schema);
		storeJournalSchema();
		assertEquals(4, existingTables().size());

		startMigration();

		assertMigrated();
	}

	/** Nothing happens to a database without the tables and without the type provider. */
	public void testNoJournal() throws Exception {
		assertEquals(List.of(), existingTables());
		String storedSchema = storedSchemaRaw();

		startMigration();

		assertMigrated();
		assertEquals(storedSchema, storedSchemaRaw());
	}

	/**
	 * The pre-processors remove the tables and the provider from the stored schema.
	 *
	 * <p>
	 * They must not leave this to the end of the migration, which stores the schema of the
	 * application: a replay of the history before copies all additional tables of the stored schema.
	 * The pre-processors can be executed again, e.g. when an interrupted migration is resumed.
	 * </p>
	 */
	public void testStoredSchema() throws Exception {
		DBSchema schema = DBSchemaUtils.newDBSchema();
		addLogTables(schema);
		create(schema);
		List<String> otherTables = additionalTables();
		assertFalse(otherTables.isEmpty());
		storeJournalSchema();

		MigrationConfig migration = MigrationUtil.readMigrationConfig(new BufferingProtocol(), _version);
		for (int n = 0; n < 2; n++) {
			BufferingProtocol log = new BufferingProtocol();
			PooledConnection connection = _pool.borrowWriteConnection();
			try {
				DataMigration.processProcessors(new MigrationContext(log, connection), log, connection,
					migration.getPreProcessors());
				connection.commit();
			} finally {
				_pool.releaseWriteConnection(connection);
			}
			assertEquals("Errors: " + log.getErrors(), List.of(), log.getErrors());
			assertEquals(List.of(), existingTables());
			assertFalse(storedSchemaRaw().contains(PROVIDER));
			assertEquals(otherTables, additionalTables());
		}
	}

	private void assertMigrated() throws Exception {
		assertEquals(List.of(), existingTables());
		assertFalse(storedSchemaRaw().contains(PROVIDER));
		SchemaConfiguration schema = storedSchema();
		assertFalse("Other type providers must be kept.", schema.getProviders().isEmpty());

		PooledConnection connection = _pool.borrowReadConnection();
		try {
			// All migrations of the module are executed.
			Version latest = MigrationUtil.maximalVersions(new BufferingProtocol()).stream()
				.filter(version -> MODULE.equals(version.getModule())).findFirst().get();
			assertEquals(latest, MigrationUtil.readStoredVersions(connection, List.of(MODULE)).get(MODULE));
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Adds the tables and the type provider to the stored schema, which can then no longer be read as
	 * typed configuration.
	 */
	private void storeJournalSchema() throws SQLException {
		SchemaConfiguration schema = storedSchema();
		addLogTables(schema.getAdditionalTables());
		String xml = KBSchemaUtil.serializeSchema(schema);
		assertTrue(xml, xml.contains(PROVIDERS_END));
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			KBSchemaUtil.storeSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME,
				xml.replace(PROVIDERS_END, PROVIDER_CONFIG + PROVIDERS_END));
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		try {
			storedSchema();
			fail("The schema names a class that does not exist.");
		} catch (KnowledgeBaseException ex) {
			// Expected, therefore the provider must be removed before anything reads the schema.
		}
	}

	private static void addLogTables(DBSchema schema) {
		DBTable lines = table(LINES, column(COMMIT_ID, DBType.LONG));
		schema.getTables().add(lines);

		DBTable entries = table(ENTRIES, column(COMMIT_ID, DBType.LONG), column(IDENTIFIER, DBType.LONG));
		addForeignKey(entries, "LINE", LINES, COMMIT_ID);
		schema.getTables().add(entries);

		for (String name : ATTRIBUTES) {
			DBColumn attribute = column("ATTR", DBType.STRING);
			attribute.setSize(100);
			DBTable attributes =
				table(name, column(COMMIT_ID, DBType.LONG), column(IDENTIFIER, DBType.LONG), attribute);
			addForeignKey(attributes, "ENTRY", ENTRIES, COMMIT_ID, IDENTIFIER);
			schema.getTables().add(attributes);
		}
	}

	private static void addValueTables(DBSchema schema, boolean multipleBranches) {
		for (String type : VALUE_TYPES) {
			schema.getTables().add(SchemaSetup.createTable(
				AbstractFlexDataManager.createFlexDataType(type, null, multipleBranches, false)));
		}
		for (String type : BINARY_VALUE_TYPES) {
			schema.getTables().add(SchemaSetup.createTable(
				AbstractFlexDataManager.createFlexBinaryDataType(type, null, multipleBranches, false)));
		}
	}

	private static DBTable table(String name, DBColumn... keyColumns) {
		DBTable result = DBSchemaFactory.createTable(name);
		DBPrimary primaryKey = DBSchemaFactory.createPrimary();
		for (DBColumn column : keyColumns) {
			result.getColumns().add(column);
			primaryKey.getColumnRefs().add(DBSchemaFactory.ref(column.getName()));
		}
		result.setPrimaryKey(primaryKey);
		return result;
	}

	private static DBColumn column(String name, DBType type) {
		DBColumn result = DBSchemaFactory.createColumn(name);
		result.setType(type);
		result.setMandatory(true);
		return result;
	}

	private static void addForeignKey(DBTable table, String name, String target, String... columns) {
		DBForeignKey foreignKey = DBSchemaFactory.createForeignKey(name);
		foreignKey.setTargetTableRef(DBSchemaFactory.tableRef(target));
		for (String column : columns) {
			foreignKey.getSourceColumnRefs().add(DBSchemaFactory.ref(column));
			foreignKey.getTargetColumnRefs().add(DBSchemaFactory.ref(column));
		}
		table.getForeignKeys().add(foreignKey);
	}

	private void create(DBSchema schema) throws SQLException {
		DBSchemaUtils.createTables(_pool, schema);
	}

	private void insertEntry() throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			try (Statement statement = connection.createStatement()) {
				statement.executeUpdate("INSERT INTO " + sqlDialect.tableRef(LINES) + " VALUES (1)");
				statement.executeUpdate("INSERT INTO " + sqlDialect.tableRef(ENTRIES) + " VALUES (1, 2)");
				for (String table : ATTRIBUTES) {
					statement.executeUpdate("INSERT INTO " + sqlDialect.tableRef(table) + " VALUES (1, 2, 'name')");
				}
			}
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private List<String> existingTables() throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			List<String> result = new ArrayList<>();
			for (String table : ALL_TABLES) {
				if (DBSchemaUtils.exists(connection, table)) {
					result.add(table);
				}
			}
			return result;
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/** Drops the tables a failed test has left behind. */
	private void dropJournalTables() throws SQLException {
		List<String> tables = existingTables();
		for (int n = tables.size() - 1; n >= 0; n--) {
			DBSchemaUtils.dropTable(_pool, tables.get(n));
		}
	}

	private SchemaConfiguration storedSchema() {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private List<String> additionalTables() {
		return storedSchema().getAdditionalTables().getTables().stream().map(DBTable::getName).toList();
	}

	private String storedSchemaRaw() {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Starts a {@link MigrationService} on {@link DatabaseTestSetup#MIGRATION_POOL_NAME}.
	 *
	 * <p>
	 * The test setup disables the automatic migration with the system property
	 * {@link InitialTableSetup#NO_DATABASE_TABLE_SETUP}, the property is cleared for the start.
	 * </p>
	 */
	private static void startMigration() throws ConfigurationException {
		String noTableSetup = System.clearProperty(InitialTableSetup.NO_DATABASE_TABLE_SETUP);
		try {
			MigrationService.Config config = (MigrationService.Config) ApplicationConfig.getInstance()
				.getServiceConfiguration(MigrationService.class);

			StartableMigrationService service;
			PoolRef defaultPool =
				TestingConnectionPoolRegistryAccess.setupDefaultPool(DatabaseTestSetup.MIGRATION_POOL_NAME);
			try {
				service =
					new StartableMigrationService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
			} finally {
				TestingConnectionPoolRegistryAccess.restoreDefaultPool(defaultPool);
			}
			service.startUp();
			service.applicationStarted();
		} finally {
			if (noTableSetup != null) {
				System.setProperty(InitialTableSetup.NO_DATABASE_TABLE_SETUP, noTableSetup);
			}
		}
	}

	/**
	 * Removes the migrations of all modules that directly or indirectly depend on {@link #MIGRATION}.
	 */
	static Map<String, Map<Version, MigrationConfig>> withoutSuccessors(
			Map<String, Map<Version, MigrationConfig>> migrations) {
		Set<Version> removed = new HashSet<>();
		Version tested = MigrationUtil.newVersion(MODULE, MIGRATION);
		boolean changed;
		do {
			changed = false;
			for (Map<Version, MigrationConfig> module : migrations.values()) {
				changed |= module.entrySet().removeIf(entry -> entry.getValue().getDependencies().values().stream()
					.anyMatch(dependency -> dependency.equals(tested) || removed.contains(dependency))
					&& removed.add(entry.getKey()));
			}
		} while (changed);
		return migrations;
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
	 * {@link MigrationService} that can be started by the test.
	 */
	private static class StartableMigrationService extends MigrationService {

		StartableMigrationService(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		protected void startUp() {
			super.startUp();
		}

		@Override
		protected Map<String, Map<Version, MigrationConfig>> readMigrationScripts(Log log,
				List<String> migrationModules) throws DatabaseAccessException {
			return withoutSuccessors(super.readMigrationScripts(log, migrationModules));
		}

	}

	/**
	 * Suite of {@link TestRemoveJournalMigration}.
	 */
	public static Test suite() {
		return suiteNeedsBranches(TestRemoveJournalMigration.class);
	}

}
