/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;

import test.com.top_logic.element.model.migration.AbstractLinkTableMigrationTest;

import com.top_logic.basic.LongID;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.db2.RevisionXref;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link MakeColumnAttributeProcessor} with a column storing a text.
 */
@SuppressWarnings("javadoc")
public class TestMakeColumnAttributeProcessor extends AbstractLinkTableMigrationTest {

	private static final String TYPE = "tl.imagegallery:GalleryImage";

	private static final String TABLE = "GalleryImage";

	/** A table that is not part of the schema of the database. */
	private static final String MISSING_TABLE = "MissingTable";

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

	/** An object without a value does not influence the values of other objects. */
	public void testObjectWithoutValue() throws Exception {
		for (long id = FIRST_ID + 1; id <= FIRST_ID + 4; id++) {
			insertImage(id, 1, MAX);
		}
		insertValue(FIRST_ID + 1, 1, MAX, "first");
		insertValue(FIRST_ID + 3, 1, MAX, "third");
		insertValue(FIRST_ID + 4, 1, MAX, "fourth");

		migrate(processors(migration(PROCESSOR)), null);

		assertEquals(Map.of(row(FIRST_ID + 1, 1, MAX), "first", row(FIRST_ID + 2, 1, MAX), "", row(FIRST_ID + 3, 1,
			MAX), "third", row(FIRST_ID + 4, 1, MAX), "fourth"), names());
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/**
	 * A row is split at the revisions in which the value changes, and the table is marked as touched
	 * in these revisions.
	 */
	public void testSplitRows() throws Exception {
		long id = FIRST_ID + 1;
		insertImage(id, 1, MAX);
		insertValue(id, 1, 4, "first");
		insertValue(id, 5, 7, "second");
		insertValue(id, 10, MAX, "third");
		deleteTouchedRevisions();
		try {
			migrate(processors(migration(PROCESSOR)), null);

			assertEquals(Map.of(row(id, 1, 4), "first", row(id, 5, 7), "second", row(id, 8, 9), "", row(id, 10, MAX),
				"third"), names());
			assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
			assertEquals(List.of(5L, 8L, 10L), touchedRevisions());
		} finally {
			deleteTouchedRevisions();
		}
	}

	/** The values of all objects are moved, if the objects are not processed at once. */
	public void testManyObjects() throws Exception {
		int count = 1234;
		Map<String, String> expected = new TreeMap<>();
		for (int n = 1; n <= count; n++) {
			long id = FIRST_ID + n;
			insertImage(id, 1, 4);
			insertImage(id, 5, MAX);
			boolean hasValue = n % 7 != 0;
			if (hasValue) {
				insertValue(id, 1, 4, "old" + n);
				insertValue(id, 5, MAX, "new" + n);
			}
			expected.put(row(id, 1, 4), hasValue ? "old" + n : "");
			expected.put(row(id, 5, MAX), hasValue ? "new" + n : "");
		}

		migrate(processors(migration(PROCESSOR)), null);

		assertEquals(expected, names());
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/** Attributes of objects in another table keep their values. */
	public void testOtherTable() throws Exception {
		long id = FIRST_ID + 1;
		insertImage(id, 1, MAX);
		insertValue("OtherTable", id, 1, MAX, "other");

		migrate(processors(migration(PROCESSOR)), null);

		assertEquals(Map.of(row(id, 1, MAX), ""), names());
		assertEquals(List.of(row(id, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/**
	 * In a database without the table there is nothing to move, a later migration step is executed.
	 */
	public void testMissingTable() throws Exception {
		long id = FIRST_ID + 1;
		insertImage(id, 1, MAX);
		insertValue(id, 1, MAX, "first");

		String missingTable = "<make-column-attribute types='" + TYPE + "' table='" + MISSING_TABLE + "' attribute='"
			+ ATTRIBUTE + "'/>";
		migrate(processors(migration(missingTable + PROCESSOR)), null);

		assertEquals(Map.of(row(id, 1, MAX), "first"), names());
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/** Moving the values of a column of a missing table to the flex table does nothing. */
	public void testMissingTableOfColumn() throws Exception {
		long id = FIRST_ID + 1;
		insertImage(id, 1, MAX);

		migrate(processors(migration("<make-flex-attribute types='" + TYPE + "' table='" + MISSING_TABLE
			+ "' column='" + COLUMN + "' attribute='" + ATTRIBUTE + "'/>")), null);

		assertEquals(Map.of(row(id, 1, MAX), ""), names());
		assertEquals(List.of(), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	private static List<Long> touchedRevisions() throws SQLException {
		List<Long> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement();
				ResultSet rows = statement.executeQuery("SELECT " + revisionColumn() + " FROM " + touchedByTest()
					+ " ORDER BY " + revisionColumn())) {
			while (rows.next()) {
				result.add(rows.getLong(1));
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	private static void deleteTouchedRevisions() throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			statement.executeUpdate("DELETE FROM " + touchedByTest());
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static String touchedByTest() throws SQLException {
		DBHelper sqlDialect = pool().getSQLDialect();
		return sqlDialect.tableRef(SQLH.mangleDBName(RevisionXref.REVISION_XREF_TYPE_NAME)) + " WHERE "
			+ sqlDialect.columnRef(SQLH.mangleDBName(RevisionXref.XREF_TYPE_ATTRIBUTE)) + " = '" + TABLE + "'";
	}

	private static String revisionColumn() throws SQLException {
		return pool().getSQLDialect().columnRef(SQLH.mangleDBName(RevisionXref.XREF_REV_ATTRIBUTE));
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
		insertValue(TABLE, id, revMin, revMax, value);
	}

	private void insertValue(String table, long id, long revMin, long revMax, String value) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(AbstractFlexDataManager.BRANCH_DBNAME, 1L);
		values.put(AbstractFlexDataManager.TYPE_DBNAME, table);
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
