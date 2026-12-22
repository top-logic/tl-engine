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
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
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
import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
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
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.schema.config.MetaObjectConfig;
import com.top_logic.dob.schema.config.MetaObjectName;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.element.meta.form.constraint.ColumnSizeCheck;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.InitialTableSetup;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.event.ChangeSet;
import com.top_logic.knowledge.event.EventWriter;
import com.top_logic.knowledge.event.convert.EventRewriter;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationService;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.service.migration.Version;
import com.top_logic.model.TLClass;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of adapting the tables of a database with history to {@link ModelColumnAdaption changed
 * annotations} by restarting the application with another model.
 */
@SuppressWarnings("javadoc")
public class TestModelColumnAdaption extends BasicTestCase {

	private static final Class<TestModelColumnAdaption> THIS_CLASS = TestModelColumnAdaption.class;

	private static final String MODEL_FILE = "TestModelColumnAdaption.model.xml";

	private static final String EMPTY_MODEL =
		"<model xmlns=\"http://www.top-logic.com/ns/dynamic-types/6.0\"/>";

	/** Number of tables, at least one for each test. */
	private static final int TABLES = 40;

	private static final Date DAY = DateUtil.createDate(2026, 0, 15);

	private static final String ON = "<with-db-columns/>";

	/** Each test uses its own module and its own tables. */
	private static int _nextId = 1;

	private int _id;

	private FileManager _fileManager;

	/** Replaced contents by file name. */
	private final Map<String, String> _files = new HashMap<>();

	/** The objects created by the test, the key without revision, and the name of the properties. */
	private final Map<ObjectId, List<String>> _objects = new LinkedHashMap<>();

	private long _firstRev;

	private record ObjectId(String name, String table, long branch, TLID id) {
		// Pure data.
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_id = _nextId++;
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
			start(EMPTY_MODEL);
		} finally {
			FileManager.setInstance(_fileManager);
		}
		super.tearDown();
	}

	/** Names of declared text columns by the table. */
	private static final Map<String, String> _declaredColumns = new HashMap<>();

	/**
	 * The declared tables.
	 */
	public static class Tables implements SchemaContributor {
		@Override
		public void contribute(Log log, SchemaConfiguration schema) {
			for (int n = 1; n <= TABLES; n++) {
				add(schema, table(n), "TLObject");
				add(schema, subTable(n), table(n));
			}
		}

		private static void add(SchemaConfiguration schema, String name, String superType) {
			MetaObjectConfig table = TypedConfiguration.newConfigItem(MetaObjectConfig.class);
			DBColumnDerivation.set(table, MetaObjectName.OBJECT_NAME_ATTRIBUTE, name);
			DBColumnDerivation.set(table, MetaObjectConfig.SUPERCLASS_PROPERTY, superType);
			String column = _declaredColumns.get(name);
			if (column != null) {
				PrimitiveAttributeConfig attribute = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
				attribute.setAttributeName(column);
				attribute.setValueType(MOPrimitive.STRING);
				attribute.setDBSize(100);
				table.getAttributes().add(attribute);
			}
			schema.getMetaObjects().getTypes().put(name, table);
		}
	}

	private static String table(int id) {
		return "TestAdaption" + id;
	}

	private static String subTable(int id) {
		return "TestAdaptionSub" + id;
	}

	private String module() {
		return "TestModelColumnAdaption" + _id;
	}

	private String type(String localName) {
		return module() + ":" + localName;
	}

	private String model(String... types) {
		return "<model xmlns=\"http://www.top-logic.com/ns/dynamic-types/6.0\"><modules><module name=\"" + module()
			+ "\"><types>" + String.join("", types) + "</types></module></modules></model>";
	}

	private String item(String annotations, String... properties) {
		return type("Item", table(_id), annotations, "", properties);
	}

	private static String type(String name, String table, String annotations, String generalizations,
			String... properties) {
		return "<class name=\"" + name + "\"><annotations><table name=\"" + table + "\"/>" + annotations
			+ "</annotations>" + generalizations + "<attributes>" + String.join("", properties)
			+ "</attributes></class>";
	}

	private static String property(String name, String type, String... annotations) {
		return "<property name=\"" + name + "\" type=\"tl.core:" + type + "\"><annotations>"
			+ String.join("", annotations) + "</annotations></property>";
	}

	private static String column(String name) {
		return "<with-db-columns name=\"" + name + "\"/>";
	}

	private static String size(int size) {
		return "<size-constraint upper-bound=\"" + size + "\"/>";
	}

	private static String[] properties(String... annotations) {
		return new String[] {
			property("text", "String", annotations),
			property("number", "Integer"),
			property("flag", "Boolean"),
			property("day", "Day"),
			property("ratio", "Double"),
			"<property name=\"values\" type=\"tl.core:Long\" multiple=\"true\" ordered=\"true\" bag=\"true\"/>" };
	}

	/** The migration service as started by an application. */
	private static class StartableMigrationService extends MigrationService {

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

	private void start(String model) throws Exception {
		start(model, null);
	}

	/**
	 * Restarts the application.
	 *
	 * @param processors
	 *        The processors of a pending migration, <code>null</code> for a start without migration.
	 */
	private void start(String model, String processors) throws Exception {
		Throwable problem = tryStart(model, processors);
		if (problem != null) {
			throw new AssertionError("Start failed.", problem);
		}
	}

	/** Restarts the application, with the former model if the adaption stops the start. */
	private Throwable tryStart(String model, String processors) throws Exception {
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
	private static final String REPLAY = "<migration><type-mapping/><steps><step name=\"replay\"><rewriter class=\""
		+ IdentityRewriter.class.getName() + "\"/></step></steps></migration>";

	/** {@link EventRewriter} without changes. */
	public static class IdentityRewriter implements EventRewriter {
		@Override
		public void rewrite(ChangeSet cs, EventWriter out) {
			out.write(cs);
		}
	}

	private static int _nextVersion = 1;

	/** All migrations of the tests, since the stored version must be known. */
	private static Map<Version, MigrationConfig> _migrations;

	private static final String MIGRATION_MODULE = "tl-element";

	/** The derived columns are computed once per configuration. */
	private static void resetContributors() {
		SchemaSetup setup =
			ApplicationConfig.getInstance().getConfig(ApplicationTypes.class).getTypeSystem("Default");
		for (Object contributor : (List<?>) ReflectionUtils.getValue(setup, "_contributors")) {
			if (contributor instanceof ModelSchemaContributor) {
				ReflectionUtils.setValue(contributor, "_derived", null);
			}
		}
	}

	private static Map<String, Map<Version, MigrationConfig>> scripts(String processors) throws Exception {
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
		InstantiationContext context = new DefaultInstantiationContext(THIS_CLASS);
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(MigrationConfig.class);
		MigrationConfig migration =
			(MigrationConfig) new ConfigurationReader(context, Collections.singletonMap(MigrationUtil.ROOT_TAG_NAME, descriptor))
				.setSource(CharacterContents.newContent(xml)).read();
		context.checkErrors();
		_migrations.put(migration.getVersion(), migration);
		return Map.of(MIGRATION_MODULE, _migrations);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static ConnectionPool pool() {
		return ConnectionPoolRegistry.getDefaultConnectionPool();
	}

	private ObjectId create(String name, String typeName, Map<String, Object> values, String... properties) {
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

	private static TLObject object(ObjectId id, long revision) {
		ObjectKey key = new DefaultObjectKey(id.branch(), revision, kb().getMORepository().getTypeOrNull(id.table()),
			id.id());
		KnowledgeItem item = kb().resolveObjectKey(key);
		return item == null || !item.isAlive() ? null : item.getWrapper();
	}

	private static void set(ObjectId id, String property, Object value) {
		inTransaction(() -> object(id, Revision.CURRENT_REV).tUpdateByName(property, value));
	}

	private static long lastRevision() {
		return HistoryUtils.getLastRevision().getCommitNumber();
	}

	/** The values of all objects in all revisions. */
	private Map<String, Object> state(long lastRev) {
		return state(lastRev, Map.of());
	}

	private Map<String, Object> state(long lastRev, Map<String, String> renamed) {
		return state(lastRev, id -> renamed);
	}

	private Map<String, Object> state(long lastRev, Function<ObjectId, Map<String, String>> renamedOf) {
		Map<String, Object> result = new TreeMap<>();
		_objects.forEach((id, properties) -> {
			Map<String, String> renamed = renamedOf.apply(id);
			for (long rev = _firstRev; rev <= lastRev + 1; rev++) {
				TLObject object = object(id, rev > lastRev ? Revision.CURRENT_REV : rev);
				for (String property : properties) {
					result.put(id.name() + "@" + (rev > lastRev ? "current" : Long.toString(rev)) + "." + property,
						object == null ? "deleted" : object.tValueByName(renamed.getOrDefault(property, property)));
				}
			}
		});
		return result;
	}

	private List<List<Object>> sql(String statement) throws SQLException {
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

	private static String column(String table, String attribute) {
		return ref(((MOClass) kb().getMORepository().getTypeOrNull(table)).getAttribute(attribute).getDbMapping()[0]
			.getDBName());
	}

	private static String ref(String name) {
		try {
			DBHelper sql = pool().getSQLDialect();
			return sql.columnRef(name);
		} catch (SQLException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static String dbTable(String table) {
		return ref(((MOClass) kb().getMORepository().getTypeOrNull(table)).getDBMapping().getDBName());
	}

	private String table() {
		return table(_id);
	}

	private boolean hasColumn(String table, String attribute) {
		return ((MOClass) kb().getMORepository().getTypeOrNull(table)).getAttributeOrNull(attribute) != null;
	}

	/** The names of the attributes in the flex table. */
	private List<Object> flexAttributes() throws SQLException {
		return sql("SELECT DISTINCT " + ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " FROM "
			+ ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE "
			+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " IN ('" + table() + "', '" + subTable(_id) + "') ORDER BY 1")
				.stream().map(row -> row.get(0)).toList();
	}

	private static void assertTables() throws SQLException {
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, kb());
		assertEquals(List.of(), log.getErrors());
	}

	private static String storedSchema() throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	private static void storeSchema(String schema) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			KBSchemaUtil.storeSchemaRaw(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME, schema);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private List<List<Object>> dump(String table) throws SQLException {
		return sql("SELECT * FROM " + ref(table) + " ORDER BY " + ref(BasicTypes.IDENTIFIER_DB_NAME) + ", "
			+ ref(BasicTypes.REV_MAX_DB_NAME)
			+ (table.equals(AbstractFlexDataManager.FLEX_DATA_DB_NAME)
				? ", " + ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) : ""));
	}

	private static boolean isPending() throws Exception {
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
	private void assertComplete() throws Exception {
		assertTables();
		assertFalse(isPending());
		String schema = storedSchema();
		List<List<Object>> rows = dump(dbName(table()));
		start(_files.get(MODEL_FILE));
		assertEquals(schema, storedSchema());
		assertEquals(rows, dump(dbName(table())));
	}

	private static String dbName(String table) {
		return ((MOClass) kb().getMORepository().getTypeOrNull(table)).getDBMapping().getDBName();
	}

	/** Creates objects with a history that contains all kinds of changes. */
	private void createHistory() {
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1, "flag", true, "day", DAY,
			"ratio", 0.5, "values", List.of(1L, 2L)));
		ObjectId empty = create("empty", "Item", Map.of(), "text", "number");
		ObjectId sub = create("sub", "Special", Map.of("text", "special", "number", 3));
		ObjectId deleted = create("deleted", "Item", Map.of("text", "gone", "number", 4));
		// A revision in which only this value changes.
		set(first, "text", "two");
		set(first, "number", 17);
		set(first, "text", null);
		set(first, "flag", false);
		set(empty, "text", "late");
		set(sub, "text", "special two");
		set(first, "text", "three");
		inTransaction(() -> object(deleted, Revision.CURRENT_REV).tDelete());
	}

	private String[] plainModel() {
		return new String[] { item("", properties()), special("") };
	}

	private String special(String... properties) {
		return type("Special", subTable(_id), "",
			"<generalizations><generalization type=\"Item\"/></generalizations>", properties);
	}

	private String[] annotatedModel() {
		return new String[] { item(ON, properties()), special("") };
	}

	public void testAdded() throws Exception {
		doTestAdded(null);
	}

	/** Another migration is pending. */
	public void testAddedWithMigration() throws Exception {
		doTestAdded("");
	}

	/** The pending migration replays the history. */
	public void testAddedWithReplay() throws Exception {
		doTestAdded(REPLAY);
	}

	private void doTestAdded(String processors) throws Exception {
		start(model(plainModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(List.of("day", "flag", "number", "ratio", "text", "values"), flexAttributes());

		start(model(annotatedModel()), processors);
		assertTrue(hasColumn(table(), "text"));
		assertTrue(hasColumn(subTable(_id), "text"));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
		assertEquals(before, state(rev));
	}

	public void testBranch() throws Exception {
		start(model(plainModel()));
		createHistory();
		ObjectId first = _objects.keySet().iterator().next();
		var branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision());
		ObjectId copy = new ObjectId("copy", first.table(), branch.getBranchId(), first.id());
		for (ObjectId id : List.copyOf(_objects.keySet())) {
			_objects.put(new ObjectId(id == first ? "copy" : "copy of " + id.name(), id.table(), branch.getBranchId(),
				id.id()), _objects.get(id));
		}
		set(copy, "text", "on branch");
		set(first, "text", "on trunk");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals("on branch", before.get("copy@current.text"));
		assertEquals("on trunk", before.get("first@current.text"));

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The row of the object does not start a new version when a value changes. */
	public void testSplit() throws Exception {
		start(model(plainModel()));
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1));
		set(first, "text", "two");
		set(first, "text", null);
		set(first, "number", 2);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String condition = " WHERE " + ref(BasicTypes.IDENTIFIER_DB_NAME) + "="
			+ ((LongID) first.id()).longValue();
		String table = dbTable(table());
		sql("DELETE FROM " + table + condition + " AND " + ref(BasicTypes.REV_MAX_DB_NAME) + "<>"
			+ Revision.CURRENT_REV);
		sql("UPDATE " + table + " SET " + ref(BasicTypes.REV_MIN_DB_NAME) + "=" + _firstRev + condition);
		sql("DELETE FROM " + ref("REVISION_XREF") + " WHERE " + ref("REV") + ">" + _firstRev + " AND "
			+ ref("TYPE") + "='" + table() + "'");

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertEquals(List.of(_firstRev, _firstRev + 1, _firstRev + 2, _firstRev + 3),
			sql("SELECT " + ref("REV") + " FROM " + ref("REVISION_XREF") + " WHERE " + ref("TYPE") + "='" + table()
				+ "' AND " + ref("REV") + "<=" + rev + " ORDER BY 1").stream().map(row -> row.get(0)).toList());
		assertComplete();
	}

	/** A former value is too long. */
	public void testTooLong() throws Exception {
		start(model(item("", property("text", "String"), property("other", "String"))));
		ObjectId first = create("first", "Item", Map.of("text", "x".repeat(30), "other", "y".repeat(12)));
		set(first, "text", "short");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		List<List<Object>> rows = dump(dbName(table()));
		List<List<Object>> flex = dump(AbstractFlexDataManager.FLEX_DATA_DB_NAME);

		String annotated = model(item(ON, property("text", "String", size(20)), property("other", "String", size(10))));
		for (String processors : new String[] { null, "" }) {
			Throwable problem = tryStart(annotated, processors);
			assertNotNull(problem);
			assertContains(problem, type("Item") + "#text");
			assertContains(problem, type("Item") + "#other");
			assertContains(problem, "30");
			assertEquals(schema, storedSchema());
			assertEquals(rows, dump(dbName(table())));
			assertEquals(flex, dump(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
			assertEquals(before, state(rev));
			resetMigration();
		}
	}

	/** The progress of a failed migration must not influence the next start. */
	private void resetMigration() throws SQLException {
		sql("DELETE FROM TL_PROPERTIES WHERE \"propKey\" LIKE 'migration%'");
	}

	private static void assertContains(Throwable problem, String expected) {
		StringBuilder messages = new StringBuilder();
		for (Throwable ex = problem; ex != null; ex = ex.getCause()) {
			messages.append(ex.getMessage()).append('\n');
		}
		assertTrue("Missing '" + expected + "' in: " + messages, messages.toString().contains(expected));
	}

	/** The data type changes together with the annotation. */
	public void testIncompatibleValue() throws Exception {
		start(model(item("", property("value", "String"))));
		create("first", "Item", Map.of("value", "text"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Throwable problem = tryStart(model(item(ON, property("value", "Integer"))), null);
		assertNotNull(problem);
		assertContains(problem, type("Item") + "#value");
		assertEquals(before, state(rev));
	}

	/** Tables are changed, a part of the values is moved, but the schema is not stored. */
	public void testInterrupted() throws Exception {
		start(model(plainModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		String flexTable = ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME);
		sql("CREATE TABLE FLEX_COPY AS SELECT * FROM " + flexTable + " WHERE "
			+ ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " IN ('text', 'number') AND "
			+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " IN ('" + table() + "', '" + subTable(_id) + "')");
		try {
			start(model(annotatedModel()));
			sql("INSERT INTO " + flexTable + " SELECT * FROM FLEX_COPY WHERE "
				+ ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + "='text'");
			sql("UPDATE " + dbTable(table()) + " SET " + column(table(), "text") + "=NULL");
			sql("ALTER TABLE " + dbTable(table()) + " DROP COLUMN " + column(table(), "ratio"));
			sql("ALTER TABLE " + dbTable(subTable(_id)) + " DROP COLUMN " + column(table(), "text"));
		} finally {
			sql("DROP TABLE FLEX_COPY");
		}
		before.keySet().removeIf(key -> key.endsWith(".ratio"));
		_objects.replaceAll((id, properties) -> properties.stream().filter(name -> !name.equals("ratio")).toList());
		storeSchema(schema);

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	public void testSizes() throws Exception {
		start(model(item(ON, property("text", "String", size(20)))));
		ObjectId first = create("first", "Item", Map.of("text", "x".repeat(20)));
		assertEquals(20, columnSize("text"));

		start(model(item(ON, property("text", "String", size(50)))));
		assertEquals(50, columnSize("text"));
		set(first, "text", "x".repeat(50));
		assertComplete();

		start(model(item(ON, property("text", "String", size(10)))));
		assertEquals(50, columnSize("text"));
		assertEquals("x".repeat(50), object(first, Revision.CURRENT_REV).tValueByName("text"));
		assertComplete();

		// Also without the annotation.
		start(model(item("", property("text", "String", size(80)))));
		assertEquals(80, columnSize("text"));
		TLClass type = (TLClass) TLModelUtil.findType(type("Item"));
		assertEquals(80, ColumnSizeCheck.getMaxLength(type, type.getPart("text")));
		set(first, "text", "x".repeat(80));
		assertComplete();
	}

	private int columnSize(String attribute) {
		return (int) ((MOClass) kb().getMORepository().getTypeOrNull(table())).getAttribute(attribute)
			.getDbMapping()[0].getSQLSize();
	}

	public void testAnnotationRemoved() throws Exception {
		doTestRemoved(null);
	}

	public void testAnnotationRemovedWithMigration() throws Exception {
		doTestRemoved("");
	}

	private void doTestRemoved(String processors) throws Exception {
		start(model(annotatedModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(plainModel()), processors);
		assertTrue(hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		set(_objects.keySet().iterator().next(), "text", "written");
		assertEquals("written", object(_objects.keySet().iterator().next(), Revision.CURRENT_REV).tValueByName("text"));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The name of the column is added, changed, and removed. */
	public void testName() throws Exception {
		start(model(annotatedModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String[] annotations = { column("TEXT_COLUMN"), column("other"), column("text"), "", column("again"), null };
		String[] columns = { "TEXT_COLUMN", "other", "text", "text", "again", "text" };
		for (int n = 0; n < columns.length; n++) {
			start(annotations[n] == null ? model(plainModel())
				: model(item(ON, properties(annotations[n])), special("")), n % 2 == 0 ? null : "");
			assertTrue(hasColumn(table(), columns[n]));
			assertTrue(hasColumn(subTable(_id), columns[n]));
			assertEquals("text".equals(columns[n]), hasColumn(table(), "text"));
			assertEquals(before, state(rev));
			assertEquals(List.of(), flexAttributes());
			assertComplete();
		}
	}

	/** The column is used by the properties of two types. */
	public void testNameOfSharedColumn() throws Exception {
		String second = type("Second", table(), ON, "", property("text", "String"));
		start(model(item(ON, property("text", "String")), second));
		create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("text", "two"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		Throwable problem = tryStart(model(item(ON, property("text", "String", column("other"))), second), null);
		assertNotNull(problem);
		assertContains(problem, type("Item") + "#text");
		assertContains(problem, type("Second") + "#text");
		assertEquals(before, state(rev));

		// Renaming both is possible.
		start(model(item(ON, property("text", "String", column("other"))),
			type("Second", table(), ON, "", property("text", "String", column("other")))));
		assertEquals(before, state(rev));
		assertComplete();
	}

	/** Values are assigned to a column that exists already. */
	public void testNameOfExistingColumn() throws Exception {
		String second = type("Second", table(), "", "", property("title", "String", column("other")));
		start(model(item("", property("text", "String")), second));
		create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("title", "two"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(List.of("text"), flexAttributes());

		start(model(item("", property("text", "String", column("other"))), second));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	public void testTypeChange() throws Exception {
		start(model(item(ON, property("value", "Integer"))));
		create("first", "Item", Map.of("value", 1));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		for (String annotation : new String[] { ON, "" }) {
			Throwable problem = tryStart(model(item(annotation, property("value", "String"))), null);
			assertNotNull(problem);
			assertContains(problem, type("Item") + "#value");
			assertContains(problem, "migration is required");
			assertEquals(before, state(rev));
		}
	}

	/** Properties of the same name have different columns in the same table. */
	public void testSameName() throws Exception {
		start(model(item("", property("value", "String")),
			type("Second", table(), "", "", property("value", "Integer")),
			type("Third", table(), "", "", property("value", "String"))));
		ObjectId first = create("first", "Item", Map.of("value", "one"));
		ObjectId second = create("second", "Second", Map.of("value", 2));
		create("third", "Third", Map.of("value", "three"));
		set(first, "value", "changed");
		set(second, "value", 3);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item("", property("value", "String", column("stringValue"))),
			type("Second", table(), "", "", property("value", "Integer", column("intValue"))),
			type("Third", table(), "", "", property("value", "String"))));
		assertEquals(before, state(rev));
		assertEquals(List.of("value"), flexAttributes());
		assertTrue(hasColumn(table(), "stringValue"));
		assertTrue(hasColumn(table(), "intValue"));
		assertFalse(hasColumn(table(), "value"));
		assertComplete();
	}

	/** Objects of a type that exists only in the database. */
	public void testTypeInDatabase() throws Exception {
		start(model(item("", property("text", "String"))));
		inTransaction(() -> {
			TLClass item = (TLClass) TLModelUtil.findType(type("Item"));
			TLClass local = TLModelUtil.addClass(item.getModule(), "Local");
			local.getGeneralizations().add(item);
		});
		create("local", "Local", Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		start(model(item("", property("text", "String", column("other")))));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
	}

	/** A property is renamed by a migration. */
	public void testRenamedProperty() throws Exception {
		for (String annotation : new String[] { ON, "" }) {
			String suffix = annotation.isEmpty() ? "Flex" : "Column";
			String unrelated = type("Second", table(), "", "", property("other" + suffix, "String"));
			start(model(item(annotation, property("text" + suffix, "String")), special(""), unrelated));
			ObjectId first = create("first" + suffix, "Item", Map.of("text" + suffix, "one"));
			ObjectId sub = create("sub" + suffix, "Special", Map.of("text" + suffix, "sub"));
			set(first, "text" + suffix, "two");
			long rev = lastRevision();
			Map<ObjectId, List<String>> objects = new LinkedHashMap<>(_objects);
			_objects.keySet().retainAll(List.of(first, sub));
			Map<String, Object> before = state(rev);

			String name = type("Item") + "#";
			start(model(item(annotation, property("renamed" + suffix, "String")), special(""), unrelated),
				"<update-property name=\"" + name + "text" + suffix + "\" new-name=\"" + name + "renamed" + suffix
					+ "\"/>");
			assertEquals(before, state(rev, Map.of("text" + suffix, "renamed" + suffix)));
			assertEquals(!annotation.isEmpty(), hasColumn(table(), "renamed" + suffix));
			assertFalse(hasColumn(table(), "text" + suffix));
			assertEquals(annotation.isEmpty() ? List.of("renamed" + suffix) : List.of(), flexAttributes());
			assertComplete();
			_objects.clear();
			_objects.putAll(objects);
		}
	}

	/** Dynamic values of unrelated types keep the name of their property. */
	public void testRenamedPropertyOfOneType() throws Exception {
		String second = type("Second", table(), "", "", property("text", "String"));
		start(model(item("", property("text", "String")), second));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		ObjectId other = create("second", "Second", Map.of("text", "two"));
		start(model(item("", property("renamed", "String")), second), rename("text", "renamed"));
		assertEquals("one", object(first, Revision.CURRENT_REV).tValueByName("renamed"));
		assertEquals("two", object(other, Revision.CURRENT_REV).tValueByName("text"));
	}

	/** Only one of two properties that share a column is renamed. */
	public void testRenamedPropertyWithSharedColumn() throws Exception {
		String second = type("Second", table(), ON, "", property("text", "String"));
		start(model(item(ON, property("text", "String")), second));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("text", "two"));
		set(first, "text", "three");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(ON, property("renamed", "String")), second), rename("text", "renamed"));
		Map<String, Object> after = state(rev, id -> id.equals(first) ? Map.of("text", "renamed") : Map.of());
		assertEquals(before, after);
		assertTrue(hasColumn(table(), "text"));
		assertTrue(hasColumn(table(), "renamed"));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The name of the column changes with the annotations of a migration. */
	public void testAnnotationsOfMigration() throws Exception {
		start(model(item(ON, property("text", "String", column("first")))));
		ObjectId item = create("first", "Item", Map.of("text", "one"));
		set(item, "text", "two");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String name = "name=\"" + type("Item") + "#text\"";
		String[] processors = {
			"<add-annotations " + name + "><annotations>" + column("second") + "</annotations></add-annotations>",
			"<update-annotations " + name + "><annotations>" + column("third") + "</annotations></update-annotations>",
			"<remove-annotations " + name + "><annotations><annotation class=\"" + WithDBColumns.class.getName()
				+ "\"/></annotations></remove-annotations>" };
		String[] columns = { "second", "third", "text" };
		for (int n = 0; n < columns.length; n++) {
			start(model(item(ON, n == 2 ? property("text", "String") : property("text", "String", column(columns[n])))),
				processors[n]);
			assertTrue(hasColumn(table(), columns[n]));
			assertFalse(hasColumn(table(), n == 0 ? "first" : columns[n - 1]));
			assertEquals(before, state(rev));
			assertComplete();
		}
	}

	/** A property is replaced by another one of the same type. */
	public void testUndeclaredRename() throws Exception {
		start(model(item("", property("text", "String"), property("number", "Integer"))));
		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			start(model(item("", property("renamed", "String"), property("number", "Integer"))));
		} finally {
			listener.deactivate();
		}
		List<String> hints = listener.getLogEntries().stream().map(LogEntry::getMessage)
			.filter(message -> message.contains("<update-property")).toList();
		assertEquals(hints.toString(), 1, hints.size());
		assertTrue(hints.get(0), hints.get(0).contains(type("Item") + "#text"));
		assertTrue(hints.get(0), hints.get(0).contains("new-name=\"" + type("Item") + "#renamed\""));
	}

	private String rename(String oldName, String newName) {
		return "<update-property name=\"" + type("Item") + "#" + oldName + "\" new-name=\"" + type("Item") + "#"
			+ newName + "\"/>";
	}

	/** A table whose primary key was lost gets it back at the next start. */
	public void testMissingPrimaryKey() throws Exception {
		String table = dbName(SecurityStorage.SECURITY_STORAGE_OBJECT_NAME);
		sql("ALTER TABLE " + ref(table) + " DROP PRIMARY KEY");
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, kb());
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());

		start(EMPTY_MODEL);
		assertTables();
	}

	/** The declaration of a column is not a request of the model. */
	public void testDeclaredColumn() throws Exception {
		start(model(item("", property("text", "String"))));
		create("first", "Item", Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		_declaredColumns.put(table(), "text");
		start(model(item("", property("text", "String"))));
		assertFalse(hasColumn(table(), "text"));
		assertEquals(schema, storedSchema());
		assertEquals(before, state(rev));
	}

	public static Test suite() {
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(KBSetup.getSingleKBTest(THIS_CLASS),
			CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName), true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

}
