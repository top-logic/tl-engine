/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.DateUtil;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.FileManagerDelegate;
import com.top_logic.basic.Log;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.Decision;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.db.schema.setup.SchemaSetup;
import com.top_logic.basic.db.schema.setup.config.ApplicationTypes;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.db.schema.setup.config.SchemaContributor;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.schema.config.AttributeConfig;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelCopy;
import com.top_logic.element.model.diff.apply.ApplyModelPatch;
import com.top_logic.element.model.diff.compare.CreateModelPatch;
import com.top_logic.knowledge.event.ChangeSet;
import com.top_logic.knowledge.event.EventWriter;
import com.top_logic.knowledge.event.convert.EventRewriter;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.InitialTableSetup;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationService;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelUtil;

/**
 * Base class of the tests that adapt the tables of a database with history to changed annotations by
 * restarting the application with another model.
 */
@SuppressWarnings("javadoc")
public abstract class AbstractColumnAdaptionTest extends BasicTestCase {

	protected static final String MODEL_FILE = "TestModelColumnAdaption.model.xml";

	protected static final String EMPTY_MODEL =
		"<model xmlns=\"http://www.top-logic.com/ns/dynamic-types/6.0\"/>";

	/** Number of tables, at least one for each test of a class. */
	protected static final int TABLES = 100;

	/** Number of tables without history. */
	protected static final int UNVERSIONED_TABLES = 4;

	protected static final Date DAY = DateUtil.createDate(2026, 0, 15);

	protected static final String ON = "<with-db-columns/>";

	/** Each test of a class uses its own module and its own tables. */
	private static int _nextId = 1;

	protected int _id;

	private FileManager _fileManager;

	/** Replaced contents by file name. */
	protected final Map<String, String> _files = new HashMap<>();

	/** The objects created by the test, the key without revision, and the name of the properties. */
	protected final Map<ObjectId, List<String>> _objects = new LinkedHashMap<>();

	protected long _firstRev;

	protected record ObjectId(String name, String table, long branch, TLID id) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_testClass != getClass()) {
			// Each test class has its own database, in which no migration was executed.
			_testClass = getClass();
			_migrations = null;
			_nextId = 1;
		}
		_id = _nextId++;
		assertTrue("Not enough tables for the tests of the class.", _id <= TABLES);
		_files.put(MODEL_FILE, EMPTY_MODEL);
		_fileManager = FileManager.getInstance();
		FileManager.setInstance(new FileManagerDelegate(_fileManager) {
			@Override
			public BinaryData getDataOrNull(String name) {
				for (Map.Entry<String, String> file : _files.entrySet()) {
					if (name.endsWith(file.getKey())) {
						return BinaryDataFactory.createBinaryData(file.getValue().getBytes(StandardCharsets.UTF_8),
							"text/xml", file.getKey());
					}
				}
				return super.getDataOrNull(name);
			}

			@Override
			public InputStream getStreamOrNull(String name) throws IOException {
				BinaryData data = getDataOrNull(name);
				return data == null ? null : data.getStream();
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			for (ObjectId id : _objects.keySet()) {
				TLObject object = object(id, Revision.CURRENT_REV);
				if (object != null) {
					inTransaction(object::tDelete);
				}
			}
			_declaredColumns.clear();
			_singleBranch = false;
			start(EMPTY_MODEL);
		} finally {
			FileManager.setInstance(_fileManager);
		}
		super.tearDown();
	}

	/** Declared columns by the table. */
	protected static final Map<String, List<AttributeConfig>> _declaredColumns = new HashMap<>();

	/** Whether the application is configured without branches other than the trunk. */
	protected static boolean _singleBranch;

	/**
	 * The declared tables.
	 */
	public static class Tables implements SchemaContributor {
		@Override
		public void contribute(Log log, SchemaConfiguration schema) {
			if (_singleBranch) {
				DBColumnDerivation.set(schema, SchemaConfiguration.MULTIPLE_BRANCHES_ATTRIBUTE, Boolean.FALSE);
			}
			for (int n = 1; n <= TABLES; n++) {
				add(schema, table(n), "TLObject");
				add(schema, subTable(n), table(n));
				add(schema, otherTable(n), "TLObject");
			}
			for (int n = 1; n <= UNVERSIONED_TABLES; n++) {
				DBColumnDerivation.set(add(schema, unversionedTable(n), "TLObject"),
					MetaObjectConfig.VERSIONED_PROPERTY, Decision.FALSE);
			}
		}

		private static MetaObjectConfig add(SchemaConfiguration schema, String name, String superType) {
			MetaObjectConfig table = TypedConfiguration.newConfigItem(MetaObjectConfig.class);
			DBColumnDerivation.set(table, MetaObjectName.OBJECT_NAME_ATTRIBUTE, name);
			DBColumnDerivation.set(table, MetaObjectConfig.SUPERCLASS_PROPERTY, superType);
			for (AttributeConfig column : _declaredColumns.getOrDefault(name, List.of())) {
				table.getAttributes().add(TypedConfiguration.copy(column));
			}
			schema.getMetaObjects().getTypes().put(name, table);
			return table;
		}
	}

	protected static String table(int id) {
		return "TestAdaption" + id;
	}

	protected static String subTable(int id) {
		return "TestAdaptionSub" + id;
	}

	/** A table without relation to the {@link #table(int)}. */
	protected static String otherTable(int id) {
		return "TestAdaptionOther" + id;
	}

	/** A table without history, <code>1 <= id <= {@link #UNVERSIONED_TABLES}</code>. */
	protected static String unversionedTable(int id) {
		return "TestAdaptionUnversioned" + id;
	}

	protected String module() {
		return "TestModelColumnAdaption" + _id;
	}

	protected String type(String localName) {
		return module() + ":" + localName;
	}

	protected String model(String... types) {
		return "<model xmlns=\"http://www.top-logic.com/ns/dynamic-types/6.0\"><modules><module name=\"" + module()
			+ "\"><types>" + String.join("", types) + "</types></module></modules></model>";
	}

	protected String item(String annotations, String... properties) {
		return type("Item", table(_id), annotations, "", properties);
	}

	protected static String type(String name, String table, String annotations, String generalizations,
			String... properties) {
		return "<class name=\"" + name + "\"><annotations><table name=\"" + table + "\"/>" + annotations
			+ "</annotations>" + generalizations + "<attributes>" + String.join("", properties)
			+ "</attributes></class>";
	}

	protected static String reference(String name, String type, String attributes, String... annotations) {
		return "<reference name=\"" + name + "\" type=\"" + type + "\" " + attributes + "><annotations>"
			+ String.join("", annotations) + "</annotations></reference>";
	}

	protected static String property(String name, String type, String... annotations) {
		return "<property name=\"" + name + "\" type=\"tl.core:" + type + "\"><annotations>"
			+ String.join("", annotations) + "</annotations></property>";
	}

	protected static String column(String name) {
		return "<with-db-columns name=\"" + name + "\"/>";
	}

	protected static String size(int size) {
		return "<size-constraint upper-bound=\"" + size + "\"/>";
	}

	protected static String[] properties(String... annotations) {
		return new String[] {
			property("text", "String", annotations),
			property("number", "Integer"),
			property("flag", "Boolean"),
			property("day", "Day"),
			property("ratio", "Double"),
			"<property name=\"values\" type=\"tl.core:Long\" multiple=\"true\" ordered=\"true\" bag=\"true\"/>" };
	}

	/** The migration service as started by an application. */
	protected static class StartableMigrationService extends MigrationService {

		private final Map<String, Map<Version, MigrationConfig>> _scripts;

		StartableMigrationService(InstantiationContext context, Config config,
				Map<String, Map<Version, MigrationConfig>> scripts) {
			super(context, config);
			_scripts = scripts;
		}

		@Override
		protected Map<String, Map<Version, MigrationConfig>> readMigrationScripts(Log log, List<String> modules) {
			Map<String, Map<Version, MigrationConfig>> result =
				new HashMap<>(super.readMigrationScripts(log, modules));
			result.putAll(_scripts);
			return result;
		}

		void start() {
			startUp();
			applicationStarted();
		}
	}

	protected void start(String model) throws Exception {
		start(model, null);
	}

	/**
	 * Restarts the application.
	 *
	 * @param processors
	 *        The processors of a pending migration, <code>null</code> for a start without migration.
	 */
	protected void start(String model, String processors) throws Exception {
		Throwable problem = tryStart(model, processors);
		if (problem != null) {
			throw new AssertionError("Start failed.", problem);
		}
	}

	/** The processors proposed for the change of the running application to the given model. */
	protected String proposedMigration(String model) {
		String oldModel = _files.put(MODEL_FILE, model);
		TLModel right;
		try {
			right = ModelSchemaContributor.loadModel(ModelSchemaContributor.modelService(new BufferingProtocol()));
		} finally {
			_files.put(MODEL_FILE, oldModel);
		}
		TLModel left = ModelCopy.copy(DynamicModelService.getApplicationModel());
		CreateModelPatch patch = new CreateModelPatch();
		patch.addPatch(left, right);
		List<PolymorphicConfiguration<? extends MigrationProcessor>> processors = new ArrayList<>();
		ApplyModelPatch.applyPatch(new AssertProtocol(), left, TransientObjectFactory.INSTANCE, patch.getPatch(),
			processors);
		MigrationConfig migration = TypedConfiguration.newConfigItem(MigrationConfig.class);
		migration.setProcessors(processors);
		String xml = migration.toString();
		String start = "<processors>";
		return xml.substring(xml.indexOf(start) + start.length(), xml.indexOf("</processors>"));
	}

	/** Restarts the application, with the former model if the adaption stops the start. */
	protected Throwable tryStart(String model, String processors) throws Exception {
		Throwable[] problem = { null };
		ModuleUtil.INSTANCE.restart(KnowledgeBaseFactory.Module.INSTANCE, () -> {
			String oldModel = _files.put(MODEL_FILE, model);
			resetContributors();
			String noTableSetup = System.clearProperty(InitialTableSetup.NO_DATABASE_TABLE_SETUP);
			try {
				MigrationService.Config config =
					TypedConfiguration.copy((MigrationService.Config) ApplicationConfig.getInstance()
						.getServiceConfiguration(MigrationService.class));
				new StartableMigrationService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config,
					scripts(processors)).start();
			} catch (Exception ex) {
				problem[0] = ex;
				_failedMigration = processors == null ? null : lastMigration();
				_files.put(MODEL_FILE, oldModel);
				resetContributors();
			} finally {
				if (noTableSetup != null) {
					System.setProperty(InitialTableSetup.NO_DATABASE_TABLE_SETUP, noTableSetup);
				}
			}
		});
		return problem[0];
	}

	/** In place of processors: the whole history is written again. */
	protected static final String REPLAY = "<migration><type-mapping/><steps><step name=\"replay\"><rewriter class=\""
		+ IdentityRewriter.class.getName() + "\"/></step></steps></migration>";

	/** {@link EventRewriter} without changes. */
	public static class IdentityRewriter implements EventRewriter {
		@Override
		public void rewrite(ChangeSet cs, EventWriter out) {
			out.write(cs);
		}
	}

	private static int _nextVersion = 1;

	private static Class<?> _testClass;

	/** All migrations of the test class, since the stored version must be known. */
	private static Map<Version, MigrationConfig> _migrations;

	/** The migration of the last start, if this start failed. */
	private static Version _failedMigration;

	private static Version lastMigration() {
		Version result = null;
		for (Version version : _migrations.keySet()) {
			result = version;
		}
		return result;
	}

	protected static final String MIGRATION_MODULE = "tl-element";

	/** The derived columns are computed once per configuration. */
	protected static void resetContributors() {
		SchemaSetup setup =
			ApplicationConfig.getInstance().getConfig(ApplicationTypes.class).getTypeSystem("Default");
		for (Object contributor : (List<?>) ReflectionUtils.getValue(setup, "_contributors")) {
			if (contributor instanceof ModelSchemaContributor) {
				ReflectionUtils.setValue(contributor, "_derived", null);
			}
		}
	}

	protected static Map<String, Map<Version, MigrationConfig>> scripts(String processors) throws Exception {
		if (_migrations == null) {
			_migrations = new LinkedHashMap<>(MigrationUtil
				.readMigrationScripts(new BufferingProtocol(), List.of(MIGRATION_MODULE)).get(MIGRATION_MODULE));
		}
		if (processors == null) {
			return Map.of(MIGRATION_MODULE, _migrations);
		}
		StringBuilder dependencies = new StringBuilder();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			for (Version version : MigrationUtil.readStoredVersions(connection, List.of("tl", MIGRATION_MODULE))
				.values()) {
				dependencies.append("<dependency name=\"" + version.getName() + "\" module=\"" + version.getModule()
					+ "\"/>");
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		String xml = "<migration><version name=\"TestModelColumnAdaption" + _nextVersion++ + "\" module=\""
			+ MIGRATION_MODULE + "\"/><dependencies>" + dependencies + "</dependencies>" + (processors.equals(REPLAY)
				? processors : "<processors>" + processors + "</processors>") + "</migration>";
		InstantiationContext context = new DefaultInstantiationContext(AbstractColumnAdaptionTest.class);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(MigrationConfig.class);
		MigrationConfig migration =
			(MigrationConfig) new ConfigurationReader(context, Collections.singletonMap(MigrationUtil.ROOT_TAG_NAME, descriptor))
				.setSource(CharacterContents.newContent(xml)).read();
		context.checkErrors();
		_migrations.put(migration.getVersion(), migration);
		return Map.of(MIGRATION_MODULE, _migrations);
	}

	protected static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	protected static ConnectionPool pool() {
		return ConnectionPoolRegistry.getDefaultConnectionPool();
	}

	protected ObjectId create(String name, String typeName, Map<String, Object> values, String... properties) {
		TLObject[] result = { null };
		inTransaction(() -> {
			TLClass type = (TLClass) TLModelUtil.findType(type(typeName));
			result[0] = DynamicModelService.getInstance().createObject(type);
			values.forEach(result[0]::tUpdateByName);
		});
		if (_objects.isEmpty()) {
			_firstRev = HistoryUtils.getLastRevision().getCommitNumber();
		}
		ObjectId id = new ObjectId(name, result[0].tTable().getName(), result[0].tHandle().getBranchContext(),
			result[0].tIdLocal());
		_objects.put(id, properties.length == 0 ? new ArrayList<>(values.keySet()) : List.of(properties));
		return id;
	}

	protected static TLObject object(ObjectId id, long revision) {
		ObjectKey key = new DefaultObjectKey(id.branch(), revision, kb().getMORepository().getTypeOrNull(id.table()),
			id.id());
		KnowledgeItem item = kb().resolveObjectKey(key);
		return item == null || !item.isAlive() ? null : item.getWrapper();
	}

	protected static void set(ObjectId id, String property, Object value) {
		inTransaction(() -> object(id, Revision.CURRENT_REV).tUpdateByName(property, value));
	}

	protected static long lastRevision() {
		return HistoryUtils.getLastRevision().getCommitNumber();
	}

	/** The values of all objects in all revisions. */
	protected Map<String, Object> state(long lastRev) {
		return state(lastRev, Map.of());
	}

	protected Map<String, Object> state(long lastRev, Map<String, String> renamed) {
		return state(lastRev, id -> renamed);
	}

	protected Map<String, Object> state(long lastRev, Function<ObjectId, Map<String, String>> renamedOf) {
		return state(_firstRev, lastRev, renamedOf);
	}

	/** The current values of all objects. */
	protected Map<String, Object> currentState() {
		long lastRev = lastRevision();
		return state(lastRev + 1, lastRev, id -> Map.of());
	}

	private Map<String, Object> state(long firstRev, long lastRev,
			Function<ObjectId, Map<String, String>> renamedOf) {
		Map<String, Object> result = new TreeMap<>();
		_objects.forEach((id, properties) -> {
			Map<String, String> renamed = renamedOf.apply(id);
			for (long rev = firstRev; rev <= lastRev + 1; rev++) {
				TLObject object = object(id, rev > lastRev ? Revision.CURRENT_REV : rev);
				for (String property : properties) {
					result.put(id.name() + "@" + (rev > lastRev ? "current" : Long.toString(rev)) + "." + property,
						object == null ? "deleted" : value(object, renamed.getOrDefault(property, property)));
				}
			}
		});
		return result;
	}

	/** In place of a property: the container of the object and the reference containing it. */
	protected static final String CONTAINER = "#container";

	private static Object value(TLObject object, String property) {
		if (property.equals(CONTAINER)) {
			TLObject container = object.tContainer();
			return container == null ? null
				: identity(container) + "#" + object.tContainerReference().getName();
		}
		return comparable(object.tValueByName(property));
	}

	/** Objects are represented by their identity, since a restart creates others. */
	private static Object comparable(Object value) {
		if (value instanceof TLObject object) {
			return identity(object);
		}
		if (value instanceof List<?> list) {
			return list.stream().map(AbstractColumnAdaptionTest::comparable).toList();
		}
		if (value instanceof Collection<?> collection) {
			return collection.stream().map(AbstractColumnAdaptionTest::comparable)
				.sorted(Comparator.comparing(String::valueOf)).toList();
		}
		return value;
	}

	private static String identity(TLObject object) {
		ObjectKey key = object.tId();
		return key.getObjectType().getName() + ":" + key.getObjectName() + "/" + key.getBranchContext() + "@"
			+ (key.getHistoryContext() == Revision.CURRENT_REV ? "current" : key.getHistoryContext());
	}

	/** Reports only the entries that differ. */
	protected static void assertState(Map<String, Object> expected, Map<String, Object> actual) {
		Map<String, String> differences = new TreeMap<>();
		for (String key : expected.keySet()) {
			if (!Objects.equals(expected.get(key), actual.get(key))) {
				differences.put(key, "expected " + expected.get(key) + ", but was " + actual.get(key));
			}
		}
		assertEquals(Map.of(), differences);
		assertEquals(expected.keySet(), actual.keySet());
	}

	protected List<List<Object>> sql(String statement) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement sql = connection.createStatement()) {
			List<List<Object>> result = new ArrayList<>();
			if (sql.execute(statement)) {
				try (ResultSet rows = sql.getResultSet()) {
					while (rows.next()) {
						List<Object> row = new ArrayList<>();
						for (int n = 1; n <= rows.getMetaData().getColumnCount(); n++) {
							Object value = rows.getObject(n);
							row.add(value instanceof Clob ? rows.getString(n) : value);
						}
						result.add(row);
					}
				}
			}
			connection.commit();
			return result;
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	protected static String column(String table, String attribute) {
		return ref(((MOClass) kb().getMORepository().getTypeOrNull(table)).getAttribute(attribute).getDbMapping()[0]
			.getDBName());
	}

	protected static String ref(String name) {
		try {
			DBHelper sql = pool().getSQLDialect();
			return sql.columnRef(name);
		} catch (SQLException ex) {
			throw new RuntimeException(ex);
		}
	}

	protected static String dbTable(String table) {
		return ref(((MOClass) kb().getMORepository().getTypeOrNull(table)).getDBMapping().getDBName());
	}

	protected String otherTable() {
		return otherTable(_id);
	}

	protected String table() {
		return table(_id);
	}

	protected boolean hasColumn(String table, String attribute) {
		return ((MOClass) kb().getMORepository().getTypeOrNull(table)).getAttributeOrNull(attribute) != null;
	}

	/** The names of the attributes in the flex table. */
	protected List<Object> flexAttributes() throws SQLException {
		return sql("SELECT DISTINCT " + ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " FROM "
			+ ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE "
			+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " IN ('" + table() + "', '" + subTable(_id) + "') ORDER BY 1")
				.stream().map(row -> row.get(0)).toList();
	}

	protected static void assertTables() throws SQLException {
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, kb());
		assertEquals(List.of(), log.getErrors());
	}

	protected static String storedSchema() throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	protected static void storeSchema(String schema) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			KBSchemaUtil.storeSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, schema);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	protected List<List<Object>> dump(String table) throws SQLException {
		return sql("SELECT * FROM " + ref(table) + " ORDER BY " + ref(BasicTypes.IDENTIFIER_DB_NAME) + ", "
			+ ref(BasicTypes.REV_MAX_DB_NAME)
			+ (table.equals(AbstractFlexDataManager.FLEX_DATA_DB_NAME)
				? ", " + ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) : ""));
	}

	protected static boolean isPending() throws Exception {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			BufferingProtocol log = new BufferingProtocol();
			return new ModelColumnAdaption(null, null).isPending(new MigrationContext(log, connection), log,
				connection);
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	/** Asserts that a further start does not find anything to do. */
	protected void assertComplete() throws Exception {
		assertTables();
		assertFalse(isPending());
		String schema = storedSchema();
		List<List<Object>> rows = dump(dbName(table()));
		start(_files.get(MODEL_FILE));
		assertEquals(schema, storedSchema());
		assertEquals(rows, dump(dbName(table())));
	}

	protected static String dbName(String table) {
		return ((MOClass) kb().getMORepository().getTypeOrNull(table)).getDBMapping().getDBName();
	}

	/** Neither a failed migration nor its progress must influence the next start. */
	protected void resetMigration() throws SQLException {
		if (_failedMigration != null) {
			_migrations.remove(_failedMigration);
			_failedMigration = null;
		}
		sql("DELETE FROM TL_PROPERTIES WHERE \"propKey\" LIKE 'migration%'");
	}

	protected static void assertContains(Throwable problem, String expected) {
		StringBuilder messages = new StringBuilder();
		for (Throwable ex = problem; ex != null; ex = ex.getCause()) {
			messages.append(ex.getMessage()).append('\n');
		}
		assertTrue("Missing '" + expected + "' in: " + messages, messages.toString().contains(expected));
	}

	/** The setup for a test class of this kind. */
	protected static Test suite(Class<? extends Test> testClass) {
		return TLTestSetup.createTLTestSetup(TestUtils.doNotMerge(
			new CustomPropertiesSetup(KBSetup.getSingleKBTest(testClass), CustomPropertiesDecorator.createFileName(
				AbstractColumnAdaptionTest.class, "TestModelColumnAdaption" + FileUtilities.XML_FILE_ENDING), true)));
	}

}
