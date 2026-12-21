/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;

import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;

import com.top_logic.basic.LongID;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link MakeColumnAttributeProcessor} with a column storing a text.
 */
@SuppressWarnings("javadoc")
public class TestMakeColumnAttributeProcessor extends AbstractLinkTableMigrationTest {

	private static final String TYPE = "tl.imagegallery:GalleryImage";

	private static final String TABLE = "GalleryImage";

	private static final String COLUMN = "name";

	private static final String ATTRIBUTE = "dynamicName";

	private static final String PROCESSOR =
		"<make-column-attribute types='" + TYPE + "' table='" + TABLE + "' column='" + COLUMN + "' attribute='"
			+ ATTRIBUTE + "'/>";

	/**
	 * Each row of an object gets the value that was valid in its life time, the rows of the flex
	 * table are removed.
	 */
	public void testMoveValues() throws Exception {
		long changed = FIRST_ID + 1;
		long unchanged = FIRST_ID + 2;
		insertImage(changed, 1, 4);
		insertImage(changed, 5, MAX);
		insertImage(unchanged, 1, MAX);
		insertValue(changed, 1, 4, "first");
		insertValue(changed, 5, MAX, "second");
		insertValue(unchanged, 1, MAX, "other");

		migrate(processors(migration(PROCESSOR)), null);

		assertEquals(Map.of(row(changed, 1, 4), "first", row(changed, 5, MAX), "second", row(unchanged, 1, MAX),
			"other"), names());
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	private void insertImage(long id, long revMin, long revMax) throws Exception {
		MOClass table = table(TABLE);
		long type = ((LongID) TLModelUtil.findType(TYPE).tId().getObjectName()).longValue();

		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, 1L);
		putReference(values, (MOReference) table.getAttribute(PersistentObject.TYPE_REF),
			ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE, type, 0);
		values.put(nameColumn(table), "");
		insertRow(TABLE, values);
	}

	private void insertValue(long id, long revMin, long revMax, String value) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(AbstractFlexDataManager.BRANCH_DBNAME, 1L);
		values.put(AbstractFlexDataManager.TYPE_DBNAME, TABLE);
		values.put(AbstractFlexDataManager.IDENTIFIER_DBNAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(AbstractFlexDataManager.ATTRIBUTE_DBNAME, ATTRIBUTE);
		values.put(AbstractFlexDataManager.DATA_TYPE_DBNAME, AbstractFlexDataManager.STRING_TYPE);
		values.put(AbstractFlexDataManager.VARCHAR_DATA_DBNAME, value);
		insertRow(AbstractFlexDataManager.FLEX_DATA, values);
	}

	private static String nameColumn(MOClass table) {
		return table.getAttribute(COLUMN).getDbMapping()[0].getDBName();
	}

	/**
	 * The names stored in the rows of the test by the description of the row.
	 */
	private static Map<String, String> names() throws SQLException {
		MOClass table = table(TABLE);
		Map<String, String> result = new TreeMap<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sqlDialect = connection.getSQLDialect();
			String id = sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME);
			try (ResultSet rows = statement.executeQuery("SELECT " + id + ", "
				+ sqlDialect.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", "
				+ sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME) + ", " + sqlDialect.columnRef(nameColumn(table))
				+ " FROM " + sqlDialect.tableRef(table.getDBMapping().getDBName()) + " WHERE " + id + " >= "
				+ FIRST_ID)) {
				while (rows.next()) {
					result.put(row(rows.getLong(1), rows.getLong(2), rows.getLong(3)), rows.getString(4));
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	public static Test suite() {
		return suite(TestMakeColumnAttributeProcessor.class);
	}

}
