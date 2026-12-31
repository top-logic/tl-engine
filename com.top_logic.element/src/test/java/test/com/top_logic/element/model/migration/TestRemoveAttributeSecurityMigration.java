/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.migration.data.MigrationException;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;
import com.top_logic.util.TLContext;

/**
 * Test of the migration <code>Ticket_31082_remove_attribute_security</code> of the migration module
 * <code>tl-element</code>, which removes the assignment of attributes to categories and the rights
 * of the categories.
 *
 * <p>
 * The test brings the database into the layout before the migration: the schema gets the table
 * <code>classifiedBy</code>, the table of required roles accepts attributes and classifiers as
 * source, and the model gets the reference to the categories. Then it runs the processors of the
 * migration file.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestRemoveAttributeSecurityMigration extends AbstractLinkTableMigrationTest {

	private static final String MIGRATION_MODULE = "tl-element";

	private static final String MIGRATION_FILE =
		"Ticket_31082_remove_attribute_security" + MigrationUtil.MIGRATION_FILE_SUFFIX;

	private static final String CATEGORIES = "classifiedBy";

	private static final String CATEGORIES_DB_NAME = SQLH.mangleDBName(CATEGORIES);

	private static final String ROLE_SOURCES = "needsRoleAware";

	private static final String RIGHTS = PersBoundComp.NEEDS_ROLE;

	private static final String ATTRIBUTES = ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE;

	private static final String CLASSIFIERS = FastListElement.OBJECT_NAME;

	private static final String VIEWS = PersBoundComp.OBJECT_NAME;

	private static final String MODEL_MODULE = "tl.model";

	private static final String PART_CLASS = "TLStructuredTypePart";

	private static final String REFERENCE = MODEL_MODULE + ":" + PART_CLASS + "#" + CATEGORIES;

	private static final String OLD_TABLES =
		"<processor class='com.top_logic.knowledge.service.migration.processors.AddApplicationTypesProcessor'>"
			+ "<schema>"
			+ "<association super_class='Association' object_name='" + CATEGORIES + "'><attributes>"
			+ "<source override='true' target-type='" + ATTRIBUTES + "'/>"
			+ "<destination override='true' target-type='" + CLASSIFIERS + "'/>"
			+ "</attributes></association>"
			+ "<alternative object_name='" + ROLE_SOURCES + "'><specialisations>"
			+ "<specialisation name='" + VIEWS + "'/>"
			+ "<specialisation name='" + ATTRIBUTES + "'/>"
			+ "<specialisation name='" + CLASSIFIERS + "'/>"
			+ "</specialisations></alternative>"
			+ "</schema></processor>";

	private static final String OLD_MODEL =
		"<create-reference name='" + REFERENCE + "' multiple='true' type='tl.model:TLClassifier'><annotations>"
			+ "<storage-algorithm><set-storage monomorphic-table='true' table='" + CATEGORIES + "'/></storage-algorithm>"
			+ "<delete-protected/></annotations></create-reference>";

	private static final long VIEW_RIGHT = FIRST_ID + 1;

	private static final long ATTRIBUTE_RIGHT = FIRST_ID + 2;

	private static final long CATEGORY_RIGHT = FIRST_ID + 3;

	private String _baseline;

	private String _schema;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_baseline = readBaseline();
		assertNotNull("No model baseline stored.", _baseline);
		_schema = readSchema();
	}

	@Override
	protected void tearDown() throws Exception {
		if (hasCategoryTable()) {
			// Left behind by a failed test.
			execute("DROP TABLE", CATEGORIES_DB_NAME, "");
			migrate(processors(migration("<delete-reference name='" + REFERENCE + "'/>")), null);
		}
		storeSchema(_schema);
		storeBaseline(_baseline);
		super.tearDown();
	}

	/** The categories and their rights are gone, the rights of views and the other types are kept. */
	public void testRemovesCategories() throws Exception {
		createOldLayout();
		insertRight(VIEW_RIGHT, VIEWS);
		insertRight(ATTRIBUTE_RIGHT, ATTRIBUTES);
		insertRight(CATEGORY_RIGHT, CLASSIFIERS);
		insertCategory();
		assertEquals(3, rows(RIGHTS).size());

		BufferingProtocol log = migrate(migrationProcessors(), (context, protocol, connection) -> {
			context.revalidateXRef(protocol, connection);
			assertFalse(hasReference(context, connection));
		});

		assertEquals(List.of(row(VIEW_RIGHT, 1, MAX)), rows(RIGHTS));
		assertFalse("Table not dropped.", hasCategoryTable());
		assertFalse("Reference not deleted from the model baseline.", hasReferenceInBaseline());
		assertInfo(log, "Adopted the changed definitions of types without table changes to the stored schema: "
			+ RIGHTS);
		assertFalse("Not adopted: " + log.getInfos(),
			log.getInfos().stream().anyMatch(info -> info.contains("not adopted")));
		assertEquals("The stored schema is that of the application.", _schema, readSchema());
	}

	/** The migration can be applied to a database without the categories. */
	public void testWithoutCategories() throws Exception {
		insertRight(VIEW_RIGHT, VIEWS);

		migrate(migrationProcessors(), null);

		assertEquals(List.of(row(VIEW_RIGHT, 1, MAX)), rows(RIGHTS));
		assertEquals(_schema, readSchema());
		assertEquals(_baseline, readBaseline());
	}

	private void createOldLayout() throws Exception {
		migrate(processors(migration(OLD_TABLES)), null);
		SchemaConfiguration schema = loadSchema();
		Document document = DOMUtil.parse(KBSchemaUtil.serializeSchema(schema));
		sourceOfRights(document).setAttribute("target-type", ROLE_SOURCES);
		storeSchema(DOMUtil.toString(document));
		migrate(processors(migration(OLD_MODEL)),
			(context, log, connection) -> assertTrue(hasReference(context, connection)));
		assertTrue(hasCategoryTable());
		assertTrue(hasReferenceInBaseline());
	}

	private static Element sourceOfRights(Document schema) {
		var associations = schema.getElementsByTagName("association");
		for (int n = 0; n < associations.getLength(); n++) {
			Element association = (Element) associations.item(n);
			if (RIGHTS.equals(association.getAttribute("object_name"))) {
				return (Element) association.getElementsByTagName("source").item(0);
			}
		}
		throw new AssertionError("No type '" + RIGHTS + "' in the stored schema.");
	}

	private void insertRight(long id, String sourceType) throws SQLException {
		MOClass table = table(RIGHTS);
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, 1L);
		values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		putReference(values, (MOReference) table.getAttribute(DBKnowledgeAssociation.REFERENCE_SOURCE_NAME),
			sourceType, id + 100, 0);
		putReference(values, (MOReference) table.getAttribute(DBKnowledgeAssociation.REFERENCE_DEST_NAME),
			BoundedRole.OBJECT_NAME, id + 200, 0);
		values.put(table.getAttribute(PersBoundComp.ATTRIBUTE_CMDGRP).getDbMapping()[0].getDBName(), "Read");
		insertRow(RIGHTS, values);
	}

	/** Writes a row to the table that is not part of the schema of the application. */
	private static void insertCategory() throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		StringBuilder columns = new StringBuilder();
		StringBuilder args = new StringBuilder();
		try (ResultSet rows = connection.getMetaData().getColumns(null, null, CATEGORIES_DB_NAME, null)) {
			while (rows.next()) {
				String column = rows.getString("COLUMN_NAME");
				columns.append(columns.isEmpty() ? "" : ", ").append(connection.getSQLDialect().columnRef(column));
				args.append(args.isEmpty() ? "" : ", ").append(column.endsWith("_TYPE") ? "'x'" : "1");
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		execute("INSERT INTO", CATEGORIES_DB_NAME, " (" + columns + ") VALUES (" + args + ")");
	}

	private static void execute(String command, String table, String rest) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			statement.executeUpdate(command + " " + sqlDialect.tableRef(table) + rest);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static boolean hasCategoryTable() throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			return DBSchemaUtils.exists(connection, CATEGORIES_DB_NAME);
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	private static boolean hasReference(MigrationContext context, PooledConnection connection) throws Exception {
		try {
			return context.getSQLUtils().getTLTypePartOrFail(connection, TLContext.TRUNK_ID, MODEL_MODULE, PART_CLASS,
				CATEGORIES) != null;
		} catch (MigrationException ex) {
			return false;
		}
	}

	private static boolean hasReferenceInBaseline() throws Exception {
		Document document = DOMUtil.parse(readBaseline());
		BufferingProtocol log = new BufferingProtocol();
		Element type = MigrationUtils.getTLTypeOrFail(log, MigrationUtils.getTLModuleOrFail(document, MODEL_MODULE),
			PART_CLASS);
		try {
			return MigrationUtils.getTLTypePartOrFail(log, type, CATEGORIES) != null;
		} catch (MigrationException ex) {
			return false;
		}
	}

	private static MigrationProcessor migrationProcessors() {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION_FILE);
		assertNotNull("Migration '" + MIGRATION_FILE + "' of module '" + MIGRATION_MODULE + "' not found.",
			migration);
		assertFalse("Reading the migration failed: " + log.getErrors(), log.hasErrors());
		return processors(migration);
	}

	/** The stored schema in the form it is written by the application. */
	private static String readSchema() {
		return KBSchemaUtil.serializeSchema(loadSchema());
	}

	private static SchemaConfiguration loadSchema() {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			return KBSchemaUtil.loadSchema(connection, PersistencyLayer.DEFAULT_KNOWLEDGE_BASE_NAME);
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

	public static Test suite() {
		return suite(TestRemoveAttributeSecurityMigration.class);
	}

}
