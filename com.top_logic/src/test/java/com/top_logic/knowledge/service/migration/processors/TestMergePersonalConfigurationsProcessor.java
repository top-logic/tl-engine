/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.migration.processors;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.DatabaseTestSetup;
import test.com.top_logic.basic.module.TestModuleUtil;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;
import test.com.top_logic.knowledge.service.db2.SetupKBHelper;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.encryption.DummyEncryptionService;
import com.top_logic.basic.encryption.EncryptionService;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.FlexDataManagerFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseConfiguration;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.KnowledgeBaseFactoryConfig;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.FlexData;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.db2.SerializingTransformer;
import com.top_logic.knowledge.service.encryption.data.EncryptedFlexDataManagerFactory;
import com.top_logic.knowledge.service.encryption.data.EncryptedValuesTable;
import com.top_logic.knowledge.service.migration.DataMigration;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonalConfigurationWrapper;

/**
 * Test of the migration <code>Ticket_31098_unique_personal_configuration</code> with the
 * {@link MergePersonalConfigurationsProcessor}.
 *
 * <p>
 * Each test works on a separate knowledge base in the database
 * {@link DatabaseTestSetup#MIGRATION_POOL_NAME}, whose table
 * {@link PersonalConfigurationWrapper#HAS_CONFIGURATION} has no unique index before the migration.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestMergePersonalConfigurationsProcessor extends AbstractDBKnowledgeBaseTest {

	private static final String LINK = PersonalConfigurationWrapper.HAS_CONFIGURATION;

	private static final String CONFIGURATION = PersonalConfigurationWrapper.OBJECT_NAME;

	private static final String NAME = "name";

	private static final String ENCRYPTION_KEY = "b8eb777bb2b74f111aa1d65f881a8c1d";

	private static final String OTHER_ENCRYPTION_KEY = "00112233445566778899aabbccddeeff";

	private KnowledgeBaseConfiguration _kbConfig;

	private ConnectionPool _pool;

	private SetupKBHelper _setup;

	private DBKnowledgeBase _kb;

	private EncryptionService _formerEncryption;

	private boolean _encrypted;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kbConfig = migrationKBConfig();
		_pool = ConnectionPoolRegistry.getConnectionPool(_kbConfig.getConnectionPool());
	}

	/** Creates the knowledge base with the indexes before the migration. */
	private void setUpKnowledgeBase() throws Exception {
		SetupKBHelper setup = new SetupKBHelper(_kbConfig);
		_kb = setup.setup();
		_setup = setup;
		storeSchema(schema(true));
		assertEquals(List.of(), alignIndexes(schema(false)).getErrors());
		storeSchema(schema(false));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_setup != null) {
			_setup.tearDown();
			// The tables are not created again for the next test.
			assertEquals(List.of(), alignIndexes(schema(true)).getErrors());
		}
		if (_encrypted) {
			TestModuleUtil.installNewInstance(EncryptionService.Module.INSTANCE, _formerEncryption);
		}
		_setup = null;
		_kb = null;
		_pool = null;
		_kbConfig = null;
		super.tearDown();
	}

	/** Starts the encryption of the application. */
	private void setUpEncryption() {
		_formerEncryption =
			TestModuleUtil.installNewInstance(EncryptionService.Module.INSTANCE, encryption(ENCRYPTION_KEY));
		_encrypted = true;
	}

	private static EncryptionService encryption(String key) {
		DummyEncryptionService.Config config = TypedConfiguration.newConfigItem(DummyEncryptionService.Config.class);
		set(config, "algorithm", "AES");
		set(config, "key", key);
		set(config, "signature-digest-algorithm", "SHA1");
		return new DummyEncryptionService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private static void set(DummyEncryptionService.Config config, String property, String value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	/**
	 * The configuration created last remains and takes over the settings it lacks from the others,
	 * the youngest first. Persons with one or without configuration are not changed.
	 */
	public void testMerge() throws Exception {
		setUpKnowledgeBase();
		doTestMerge(this::plain);
		assertEquals("Values of deleted configurations.", 7, count(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
		assertEquals(0, count(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME));
	}

	/** The same with plain values in an application with encryption. */
	public void testMergePlainWithEncryption() throws Exception {
		setUpEncryption();
		testMerge();
	}

	/** The same with encrypted values. */
	public void testMergeEncrypted() throws Exception {
		setUpEncryption();
		setUpKnowledgeBase();
		doTestMerge(this::encrypted);
		assertEquals("Values stored without encryption.", 0, count(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
		assertEquals("Values of deleted configurations.", 2, count(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME));
	}

	/** Creates a configuration with settings. */
	private interface Creator {
		KnowledgeObject configuration(KnowledgeObject person, Map<String, Object> settings) throws SQLException;
	}

	private void doTestMerge(Creator creator) throws Exception {
		KnowledgeObject several = person("several");
		KnowledgeObject single = person("single");
		person("none");

		creator.configuration(several, Map.of("all", "1", "older", "1", "first", 42));
		KnowledgeObject singleConfiguration = creator.configuration(single, Map.of("all", "s", "flag", true));
		creator.configuration(several, Map.of("all", "2", "older", "2", "second", "2"));
		KnowledgeObject last = creator.configuration(several, Map.of("all", "3", "third", "3"));

		BufferingProtocol log = migrate();
		assertEquals(List.of(), log.getErrors());
		assertInfo(log, "Merged the personal configurations of 1 persons.");
		assertInfo(log, "into configuration " + last.getObjectName().toStorageValue() + ", settings taken over: [older, second].");
		assertInfo(log, "into configuration " + last.getObjectName().toStorageValue() + ", settings taken over: [first].");

		Map<String, Map<String, Object>> expected = Map.of(
			"several " + last.getObjectName(),
			Map.of("all", "3", "third", "3", "older", "2", "second", "2", "first", 42),
			"single " + singleConfiguration.getObjectName(),
			Map.of("all", "s", "flag", true));
		assertEquals(expected, readConfigurations());
		assertEquals(2, count(tableName(CONFIGURATION)));

		// The index rejects a second configuration.
		try {
			creator.configuration(single, Map.of("all", "x"));
			fail("Second configuration accepted.");
		} catch (KnowledgeBaseException ex) {
			// Expected.
		}

		// Another run finds nothing to do.
		storeSchema(schema(true));
		log = migrate();
		assertEquals(List.of(), log.getErrors());
		assertInfo(log, "Merged the personal configurations of 0 persons.");
		assertInfo(log, "Aligned the indexes of 0 of 1 tables.");
		assertEquals(expected, readConfigurations());
	}

	/** Without the key of the encrypted values, nothing is changed. */
	public void testUnreadableValues() throws Exception {
		setUpEncryption();
		setUpKnowledgeBase();
		KnowledgeObject several = person("several");
		encrypted(several, Map.of("a", "1"));
		encrypted(several, Map.of("b", "2"));

		TestModuleUtil.installNewInstance(EncryptionService.Module.INSTANCE, encryption(OTHER_ENCRYPTION_KEY));
		BufferingProtocol log = migrate();
		TestModuleUtil.installNewInstance(EncryptionService.Module.INSTANCE, encryption(ENCRYPTION_KEY));

		assertFalse(log.getInfos().toString(), log.getErrors().isEmpty());
		assertContains("Failed to merge personal configurations: The encrypted settings of personal configuration ",
			log.getErrors().get(0));
		assertEquals(2, count(tableName(CONFIGURATION)));
		assertEquals(2, count(tableName(LINK)));
		assertEquals(2, count(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME));
	}

	/**
	 * The configurations of a person may have plain values, encrypted values and both. No setting is
	 * lost and none is stored in both forms, whichever form the remaining configuration has.
	 */
	public void testMixedValues() throws Exception {
		setUpEncryption();
		setUpKnowledgeBase();

		KnowledgeObject person1 = person("p1");
		plain(person1, Map.of("all", "1", "a", "1"));
		encrypted(person1, Map.of("all", "2", "b", "2", "both", "2"));
		KnowledgeObject plain = plain(person1, Map.of("all", "3", "both", "3"));

		KnowledgeObject person2 = person("p2");
		encrypted(person2, Map.of("all", "1", "a", "1"));
		plain(person2, Map.of("all", "2", "b", "2", "both", "2"));
		KnowledgeObject encrypted = encrypted(person2, Map.of("all", "3", "both", "3"));

		KnowledgeObject person3 = person("p3");
		plain(person3, Map.of("all", "1", "a", "1", "b", "1", "c", "1"));
		// The same setting in both forms: The plain value is taken over.
		KnowledgeObject obsolete = plain(person3, Map.of("all", "2", "b", "2", "same", "plain"));
		insertEncrypted(obsolete, Map.of("c", "2", "d", "2", "same", "encrypted"));
		KnowledgeObject mixed = plain(person3, Map.of("all", "3"));
		insertEncrypted(mixed, Map.of("e", "3"));

		BufferingProtocol log = migrate();
		assertEquals(List.of(), log.getErrors());
		assertInfo(log, "Merged the personal configurations of 3 persons.");

		assertEquals(Map.of(
			"p1 " + plain.getObjectName(), Map.of("all", "3", "both", "3", "a", "1", "b", "2"),
			"p2 " + encrypted.getObjectName(), Map.of("all", "3", "both", "3", "a", "1", "b", "2"),
			"p3 " + mixed.getObjectName(),
			Map.of("all", "3", "e", "3", "a", "1", "b", "2", "c", "2", "d", "2", "same", "plain")),
			readConfigurations());
		assertEquals(3, count(tableName(CONFIGURATION)));

		// Of p1: all, both, a. Of p2: b. Of p3: all, a, b, same.
		assertEquals("Plain values.", 8, count(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
		// One row for each configuration with encrypted settings.
		assertEquals(3, count(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME));
		assertEquals(Map.of(
			"p1 " + plain.getObjectName(), Set.of("b"),
			"p2 " + encrypted.getObjectName(), Set.of("all", "both", "a"),
			"p3 " + mixed.getObjectName(), Set.of("c", "d", "e")), encryptedSettings(Map.of(
				"p1", plain, "p2", encrypted, "p3", mixed)));
	}

	/**
	 * A link to a missing configuration is removed in favor of an existing configuration, and two
	 * links to the same configuration are reduced to one.
	 */
	public void testBrokenLinks() throws Exception {
		setUpKnowledgeBase();
		KnowledgeObject missing = person("missing");
		KnowledgeObject existing = plain(missing, Map.of("a", "1"));
		KnowledgeObject deleted = plain(missing, Map.of());
		KnowledgeObject twice = person("twice");
		KnowledgeObject configuration = plain(twice, Map.of("b", "2"));
		try (Transaction tx = _kb.beginTransaction()) {
			_kb.createAssociation(twice, configuration, LINK);
			tx.commit();
		}
		deleteRow(tableName(CONFIGURATION), deleted);

		assertEquals(List.of(), migrate().getErrors());

		assertEquals(Map.of(
			"missing " + existing.getObjectName(), Map.of("a", "1"),
			"twice " + configuration.getObjectName(), Map.of("b", "2")), readConfigurations());
		assertEquals(2, count(tableName(LINK)));
	}

	private KnowledgeObject person(String name) {
		try (Transaction tx = _kb.beginTransaction()) {
			KnowledgeObject result = _kb.createKnowledgeObject(Person.OBJECT_NAME);
			result.setAttributeValue(NAME, name);
			tx.commit();
			return result;
		}
	}

	/** Creates a configuration whose settings are stored without encryption. */
	private KnowledgeObject plain(KnowledgeObject person, Map<String, Object> settings) {
		try (Transaction tx = _kb.beginTransaction()) {
			KnowledgeObject result = _kb.createKnowledgeObject(CONFIGURATION);
			_kb.createAssociation(person, result, LINK);
			settings.forEach(result::setAttributeValue);
			tx.commit();
			return result;
		}
	}

	/** Creates a configuration whose settings are stored encrypted. */
	private KnowledgeObject encrypted(KnowledgeObject person, Map<String, Object> settings) throws SQLException {
		KnowledgeObject result = plain(person, Map.of());
		insertEncrypted(result, settings);
		return result;
	}

	private void insertEncrypted(KnowledgeObject configuration, Map<String, Object> settings) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			encryptedValues(connection).insert(CONFIGURATION, configuration.getBranchContext(), id(configuration),
				configuration.getCreateCommitNumber(), Revision.CURRENT_REV, settings);
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	private static EncryptedValuesTable encryptedValues(PooledConnection connection) throws SQLException {
		MigrationContext context = new MigrationContext(new AssertProtocol(), connection);
		return new EncryptedValuesTable(connection, context.getPersistentRepository(),
			context.getSQLUtils().branchColumnOrNull());
	}

	private static long id(KnowledgeObject object) {
		return ((Number) object.getObjectName().toStorageValue()).longValue();
	}

	/** The names of the settings that are stored encrypted. */
	private Map<String, Set<String>> encryptedSettings(Map<String, KnowledgeObject> configurationByPerson)
			throws Exception {
		Map<String, Set<String>> result = new TreeMap<>();
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			EncryptedValuesTable values = encryptedValues(connection);
			String columns = String.join(", ", values.getContentColumns().stream().map(sql::columnRef).toList());
			for (Map.Entry<String, KnowledgeObject> entry : configurationByPerson.entrySet()) {
				try (PreparedStatement statement = connection.prepareStatement("SELECT " + columns + " FROM "
					+ sql.tableRef(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " WHERE "
					+ sql.columnRef(AbstractFlexDataManager.IDENTIFIER_DBNAME) + " = ?")) {
					statement.setLong(1, id(entry.getValue()));
					try (ResultSet rows = statement.executeQuery()) {
						assertTrue(rows.next());
						result.put(entry.getKey() + " " + entry.getValue().getObjectName(),
							values.read(rows, 1).keySet());
						assertFalse(rows.next());
					}
				}
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
		return result;
	}

	/**
	 * The settings by the name of the person and the identifier of the configuration, read by a
	 * knowledge base without cached values.
	 */
	private Map<String, Map<String, Object>> readConfigurations() throws Exception {
		FlexDataManagerFactory formerFactory = FlexDataManagerFactory.getInstance();
		if (_encrypted) {
			TestModuleUtil.installNewInstance(FlexDataManagerFactory.Module.INSTANCE, encryptedFactory());
		}
		DBKnowledgeBase kb = openKnowledgeBase();
		try {
			Map<String, Map<String, Object>> result = new TreeMap<>();
			for (KnowledgeItem item : kb.getAllKnowledgeAssociations(LINK)) {
				KnowledgeAssociation link = (KnowledgeAssociation) item;
				KnowledgeObject configuration = link.getDestinationObject();
				Map<String, Object> settings = new TreeMap<>();
				FlexData values = configuration.getFlexDataManager().load(kb, configuration.tId(), false);
				for (String attribute : values.getAttributes()) {
					settings.put(attribute, values.getAttributeValue(attribute));
				}
				Object former = result.put(
					link.getSourceObject().getAttributeValue(NAME) + " " + configuration.getObjectName(), settings);
				assertNull(former);
			}
			return result;
		} finally {
			kb.shutDown();
			TestModuleUtil.installNewInstance(FlexDataManagerFactory.Module.INSTANCE, formerFactory);
		}
	}

	private static FlexDataManagerFactory encryptedFactory() {
		EncryptedFlexDataManagerFactory.Config config =
			TypedConfiguration.newConfigItem(EncryptedFlexDataManagerFactory.Config.class);
		config.update(config.descriptor().getProperty("transformer"),
			TypedConfiguration.newConfigItem(SerializingTransformer.Config.class));
		return new EncryptedFlexDataManagerFactory(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private DBKnowledgeBase openKnowledgeBase() throws Exception {
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		SchemaSetup schema = context.getInstance(KBUtils.getSchemaConfig(_kbConfig).getConfig()).resolve(context);
		DBKnowledgeBase result = new DBKnowledgeBase(schema) {
			// Access to the constructor.
		};
		result.initialize(new AssertProtocol(), _kbConfig);
		result.startup(new AssertProtocol());
		return result;
	}

	/**
	 * Runs the processors of the migration.
	 */
	private BufferingProtocol migrate() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigrationConfig(log,
			MigrationUtil.newVersion("tl", "Ticket_31098_unique_personal_configuration"));
		return process(log, schema(true), migration);
	}

	private BufferingProtocol alignIndexes(SchemaConfiguration target) throws Exception {
		MigrationConfig migration = TypedConfiguration.newConfigItem(MigrationConfig.class);
		AlignIndexesProcessor.Config align = TypedConfiguration.newConfigItem(AlignIndexesProcessor.Config.class);
		align.setTables(List.of(LINK));
		migration.getProcessors().add(align);
		return process(new BufferingProtocol(), target, migration);
	}

	private BufferingProtocol process(BufferingProtocol log, SchemaConfiguration target, MigrationConfig migration)
			throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection) {
				@Override
				public SchemaConfiguration getApplicationSchema() {
					return target;
				}
			};
			DataMigration.processProcessors(context, log, connection, migration.getProcessors());
			if (log.hasErrors()) {
				connection.rollback();
			} else {
				context.revalidateXRef(log, connection);
				connection.commit();
			}
		} finally {
			_pool.releaseWriteConnection(connection);
		}
		return log;
	}

	/**
	 * The schema of the application.
	 *
	 * @param unique
	 *        Whether the table of the links has its unique index, or the index inherited by all links.
	 */
	private SchemaConfiguration schema(boolean unique) throws ConfigurationException, SQLException {
		SchemaConfiguration schema = TypedConfiguration.copy(KBUtils.getSchemaConfig(_kbConfig).getConfig());
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		SchemaConfiguration resolved = context.getInstance(schema).resolve(context).getConfig();
		SchemaConfiguration result =
			TypedConfiguration.copy(SchemaSetup.withExplicitLayout(resolved, _pool.getSQLDialect()));
		if (!unique) {
			((MetaObjectConfig) result.getMetaObjects().getTypes().get(LINK)).getIndex().clear();
		}
		return result;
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

	private String tableName(String type) {
		return _kb.lookupType(type).getDBMapping().getDBName();
	}

	private void deleteRow(String table, KnowledgeObject object) throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + sql.tableRef(table)
				+ " WHERE " + sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?")) {
				statement.setObject(1, object.getObjectName().toStorageValue());
				assertEquals(1, statement.executeUpdate());
			}
			connection.commit();
		} finally {
			_pool.releaseWriteConnection(connection);
		}
	}

	/** The number of rows, in a table of dynamic values only those of personal configurations. */
	private int count(String table) throws SQLException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			DBHelper sql = connection.getSQLDialect();
			List<String> arguments = new ArrayList<>();
			String query = "SELECT COUNT(*) FROM " + sql.tableRef(table);
			if (table.equals(AbstractFlexDataManager.FLEX_DATA_DB_NAME)
				|| table.equals(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
				query += " WHERE " + sql.columnRef(AbstractFlexDataManager.TYPE_DBNAME) + " = ?";
				arguments.add(CONFIGURATION);
			}
			try (PreparedStatement statement = connection.prepareStatement(query)) {
				for (int n = 0; n < arguments.size(); n++) {
					statement.setString(n + 1, arguments.get(n));
				}
				try (ResultSet rows = statement.executeQuery()) {
					assertTrue(rows.next());
					return rows.getInt(1);
				}
			}
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	private static void assertInfo(BufferingProtocol log, String expected) {
		assertTrue("Missing '" + expected + "' in: " + log.getInfos(),
			log.getInfos().stream().anyMatch(info -> info.contains(expected)));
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
	 * Suite of {@link TestMergePersonalConfigurationsProcessor}.
	 */
	public static Test suite() {
		return suite(TestMergePersonalConfigurationsProcessor.class);
	}

}
