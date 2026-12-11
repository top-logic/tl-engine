/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.model.i18n.I18NAttributeStorage;
import com.top_logic.element.model.migration.model.MigrationUtils;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Test of the migration <code>Ticket_30740_internationalize_role_description</code> of the
 * migration module <code>tl-element</code>, which makes the description of a role an
 * internationalized text.
 *
 * <p>
 * The test brings the database into the layout before the migration: the table of the roles gets
 * the column of the description, and the attribute <code>tl.accounts:Role#description</code> the
 * type <code>tl.core:String</code>. Then it runs the processors of the migration file.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestInternationalizeRoleDescription extends AbstractLinkTableMigrationTest {

	private static final String MIGRATION_MODULE = "tl-element";

	private static final String MIGRATION_FILE =
		"Ticket_30740_internationalize_role_description" + MigrationUtil.MIGRATION_FILE_SUFFIX;

	private static final String ROLE_TABLE = BoundedRole.OBJECT_NAME;

	private static final String COLUMN = BoundedRole.ATTRIBUTE_DESCRIPTION;

	private static final String ROLE_MODULE = "tl.accounts";

	private static final String ROLE_CLASS = "Role";

	private static final String I18N_TABLE = I18NAttributeStorage.I18N_STORAGE_KO_TYPE;

	private static final String OLD_LAYOUT =
		"<add-mo-attribute table='" + ROLE_TABLE + "'>"
			+ "<mo_attribute att_name='" + COLUMN + "' att_type='String' mandatory='false' db_size='10000'/>"
			+ "</add-mo-attribute>"
			+ "<update-property name='" + BoundedRole.ROLE_TYPE + "#" + COLUMN + "' new-type='tl.core:String'/>";

	private static final String CURRENT_LAYOUT =
		"<update-property name='" + BoundedRole.ROLE_TYPE + "#" + COLUMN + "' new-type='tl.model.i18n:I18NString'/>"
			+ "<drop-column table='" + ROLE_TABLE + "' column='" + COLUMN + "'/>";

	public void testCarriesDescriptionOverAsTextOfDefaultLanguage() throws Exception {
		long described = FIRST_ID + 1;
		long undescribed = FIRST_ID + 2;
		String text = "Reads the reports.\nHeld on the security root.";

		String baseline = readBaseline();
		assertNotNull("No model baseline stored.", baseline);
		boolean migrated = false;
		try {
			String[] dbColumn = { null };
			migrateStoredSchema(processors(migration(OLD_LAYOUT)), (context, log, connection) -> {
				MOClass oldTable = (MOClass) context.getPersistentRepository().getType(ROLE_TABLE);
				dbColumn[0] = oldTable.getAttribute(COLUMN).getDbMapping()[0].getDBName();
			});
			assertEquals("tl.core:String", baselineType(readBaseline()));

			insertRole(described, "TestInternationalizeRoleDescription.Described");
			insertRole(undescribed, "TestInternationalizeRoleDescription.Undescribed");
			setDescription(dbColumn[0], described, text);

			BufferingProtocol log = migrateStoredSchema(migrationProcessors(), (context, protocol, connection) -> {
				MOClass table = (MOClass) context.getPersistentRepository().getType(ROLE_TABLE);
				assertNull("The column is not dropped from the stored schema.", table.getAttributeOrNull(COLUMN));
			});
			migrated = true;

			String defaultLanguage = ResourcesModule.getInstance().getDefaultLocale().getLanguage();
			assertEquals(List.of(defaultLanguage + "=" + text), translations(described));
			assertEquals(List.of(), translations(undescribed));
			assertEquals("tl.model.i18n:I18NString", baselineType(readBaseline()));
			assertFalse("The column is not dropped from the table.", hasColumn(dbColumn[0]));
			assertInfo(log, "Moved '1' values of '" + BoundedRole.ROLE_TYPE + "#" + COLUMN + "'");
		} finally {
			if (!migrated) {
				migrateStoredSchema(processors(migration(CURRENT_LAYOUT)), null);
			}
			deleteTranslations();
			storeBaseline(baseline);
		}
	}

	/**
	 * Runs the given processor on the schema stored in the database, as a start of the application
	 * does.
	 */
	private BufferingProtocol migrateStoredSchema(MigrationProcessor processor, ContextAction after)
			throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			MigrationContext context = new MigrationContext(log, connection);
			processor.doMigration(context, log, connection);
			if (after != null) {
				after.run(context, log, connection);
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
		assertFalse("Migration reported errors: " + log.getErrors(), log.hasErrors());
		return log;
	}

	private static MigrationProcessor migrationProcessors() {
		BufferingProtocol log = new BufferingProtocol();
		MigrationConfig migration = MigrationUtil.readMigration(log, MIGRATION_MODULE, MIGRATION_FILE);
		assertNotNull("Migration '" + MIGRATION_FILE + "' of module '" + MIGRATION_MODULE + "' not found.",
			migration);
		assertFalse("Reading the migration failed: " + log.getErrors(), log.hasErrors());
		return processors(migration);
	}

	private static String baselineType(String baseline) throws Exception {
		Document document = DOMUtil.parse(baseline);
		BufferingProtocol log = new BufferingProtocol();
		Element type = MigrationUtils.getTLTypeOrFail(log, MigrationUtils.getTLModuleOrFail(document, ROLE_MODULE),
			ROLE_CLASS);
		return MigrationUtils.getTLTypePartOrFail(log, type, COLUMN).getAttribute("type");
	}

	/**
	 * Writes the row of a role. The table stores no type: all its rows are roles.
	 */
	private void insertRole(long id, String name) throws SQLException {
		MOClass table = table(ROLE_TABLE);

		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, 1L);
		values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		values.put(table.getAttribute(BoundedRole.NAME_ATTRIBUTE).getDbMapping()[0].getDBName(), name);
		insertRow(ROLE_TABLE, values);
	}

	private static void setDescription(String dbColumn, long id, String text) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			String sql = "UPDATE " + sqlDialect.tableRef(table(ROLE_TABLE).getDBMapping().getDBName()) + " SET "
				+ sqlDialect.columnRef(dbColumn) + " = ? WHERE "
				+ sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?";
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setString(1, text);
				statement.setLong(2, id);
				assertEquals(1, statement.executeUpdate());
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static boolean hasColumn(String dbColumn) throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		try {
			String tableName = table(ROLE_TABLE).getDBMapping().getDBName();
			try (ResultSet columns = connection.getMetaData().getColumns(null, null, tableName, null)) {
				while (columns.next()) {
					if (dbColumn.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
						return true;
					}
				}
			}
			return false;
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	/**
	 * The translations stored for the role with the given identifier, as
	 * <code>language=text</code>.
	 */
	private static List<String> translations(long role) throws SQLException {
		List<String> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			MOClass table = table(I18N_TABLE);
			String sql = "SELECT " + sqlDialect.columnRef(column(table, I18NAttributeStorage.LANGUAGE_ATTRIBUTE_NAME))
				+ ", " + sqlDialect.columnRef(column(table, I18NAttributeStorage.VALUE_ATTRIBUTE_NAME)) + " FROM "
				+ sqlDialect.tableRef(table.getDBMapping().getDBName()) + " WHERE "
				+ sqlDialect.columnRef(objectColumn(table)) + " = ?";
			try (PreparedStatement statement = connection.prepareStatement(sql)) {
				statement.setLong(1, role);
				try (ResultSet rows = statement.executeQuery()) {
					while (rows.next()) {
						result.add(rows.getString(1) + "=" + rows.getString(2));
					}
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	private static void deleteTranslations() throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			MOClass table = table(I18N_TABLE);
			statement.executeUpdate("DELETE FROM " + sqlDialect.tableRef(table.getDBMapping().getDBName())
				+ " WHERE " + sqlDialect.columnRef(objectColumn(table)) + " >= " + FIRST_ID);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static String objectColumn(MOClass i18nTable) {
		MOReference object = (MOReference) i18nTable.getAttribute(I18NAttributeStorage.OBJECT_ATTRIBUTE_NAME);
		return object.getColumn(ReferencePart.name).getDBName();
	}

	private static String column(MOClass table, String attribute) {
		return table.getAttribute(attribute).getDbMapping()[0].getDBName();
	}

	public static Test suite() {
		return suite(TestInternationalizeRoleDescription.class);
	}

}
