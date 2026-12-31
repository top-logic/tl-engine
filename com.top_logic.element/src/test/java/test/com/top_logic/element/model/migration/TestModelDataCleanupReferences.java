/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import static com.top_logic.basic.db.sql.SQLFactory.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.model.migration.model.ModelDataCleanup;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;

/**
 * Tests what {@link ModelDataCleanup} does with the columns that refer to a deleted object.
 */
@SuppressWarnings("javadoc")
public class TestModelDataCleanupReferences extends AbstractLinkTableMigrationTest {

	private static final Class<TestModelDataCleanupReferences> THIS_CLASS = TestModelDataCleanupReferences.class;

	private static final String TARGET = "TestCleanupTarget";

	private static final String OPTIONAL = "TestCleanupOptional";

	private static final String MANDATORY = "TestCleanupMandatory";

	private static final String PART = "TestCleanupPart";

	private static final String OPTIONAL_PART = "TestCleanupOptionalPart";

	private static final String MISSING = "TestCleanupMissing";

	private static final String ANY_REF = "any";

	private static final String TARGET_REF = "target";

	private static final String WHOLE_REF = "whole";

	private static final long TRUNK = 1;

	private static final long BRANCH = 2;

	private static final long TYPE = FIRST_ID + 500;

	/** The object to delete. */
	private static final long A = FIRST_ID + 1;

	/** An object that stays. */
	private static final long B = FIRST_ID + 2;

	private static final long P = FIRST_ID + 11;

	private static final long Q = FIRST_ID + 12;

	private static final long R = FIRST_ID + 13;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		insertObject(TARGET, A, TYPE);
		insertObject(TARGET, B, TYPE + 1);
	}

	/** An optional column becomes empty in all revisions, also one that pins a revision. */
	public void testOptionalColumnIsCleared() throws Exception {
		referer(OPTIONAL, TRUNK, P, 1, 9, ANY_REF, TARGET, A);
		referer(OPTIONAL, TRUNK, P, 10, MAX, ANY_REF, TARGET, A);
		referer(OPTIONAL, TRUNK, Q, 1, MAX, ANY_REF, TARGET, B);
		referer(OPTIONAL, TRUNK, R, 1, MAX, TARGET_REF, TARGET, A);
		// Same identifier in another table.
		referer(OPTIONAL, TRUNK, R + 1, 1, MAX, ANY_REF, OPTIONAL, A);

		assertEquals(1, delete().deleted());

		assertEquals(List.of(row(B, 1, MAX)), rows(TARGET));
		assertEquals(List.of(
			"11:[1, 9] - -", "11:[10, MAX] - -",
			"12:[1, MAX] " + TARGET + ":2 -",
			"13:[1, MAX] - -",
			"14:[1, MAX] " + OPTIONAL + ":1 -"), columns(OPTIONAL, ANY_REF, TARGET_REF));
	}

	/** A reference to the object with the same identifier on another branch is kept. */
	public void testRefererOfOtherBranchIsKept() throws Exception {
		if (!PersistencyLayer.getKnowledgeBase().getMORepository().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}
		referer(OPTIONAL, TRUNK, R, 1, MAX, ANY_REF, TARGET, A);
		referer(OPTIONAL, BRANCH, R + 1, 1, MAX, ANY_REF, TARGET, A);

		assertEquals(1, delete().deleted());

		assertEquals(List.of(
			"13:[1, MAX] - -",
			"14:[1, MAX] " + TARGET + ":1 -"), columns(OPTIONAL, ANY_REF, TARGET_REF));
	}

	/** The parts of a deleted object are deleted, with their data and their own parts. */
	public void testReferersAreDeleted() throws Exception {
		referer(PART, TRUNK, P, 1, MAX, WHOLE_REF, TARGET, A);
		referer(PART, TRUNK, Q, 1, MAX, WHOLE_REF, PART, P);
		referer(PART, TRUNK, R, 1, MAX, WHOLE_REF, TARGET, B);
		referer(OPTIONAL_PART, TRUNK, R + 1, 1, MAX, WHOLE_REF, PART, Q);
		referer(OPTIONAL, TRUNK, R + 2, 1, MAX, ANY_REF, PART, P);
		insertFlexData(PART, P);
		insertFlexData(PART, R);

		assertEquals(1, delete().deleted());

		assertEquals(List.of("13:[1, MAX] " + TARGET + ":2"), columns(PART, WHOLE_REF));
		assertEquals(List.of(), rows(OPTIONAL_PART));
		assertEquals(List.of("15:[1, MAX] - -"), columns(OPTIONAL, ANY_REF, TARGET_REF));
		assertEquals(List.of(row(R, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/** An object that belongs to another whole now stays, without its time in the deleted whole. */
	public void testFormerWholeIsDeleted() throws Exception {
		referer(PART, TRUNK, P, 1, 9, WHOLE_REF, TARGET, A);
		referer(PART, TRUNK, P, 10, MAX, WHOLE_REF, TARGET, B);
		referer(PART, TRUNK, Q, 1, 9, WHOLE_REF, TARGET, B);
		referer(PART, TRUNK, Q, 10, 19, WHOLE_REF, TARGET, A);
		referer(OPTIONAL_PART, TRUNK, R, 1, 9, WHOLE_REF, TARGET, A);
		referer(OPTIONAL_PART, TRUNK, R, 10, MAX, WHOLE_REF, TARGET, B);

		delete();

		assertEquals(List.of("11:[10, MAX] " + TARGET + ":2"), columns(PART, WHOLE_REF));
		assertEquals(List.of("13:[1, 9] -", "13:[10, MAX] " + TARGET + ":2"), columns(OPTIONAL_PART, WHOLE_REF));
	}

	/** Objects that are parts of each other are deleted once. */
	public void testCycle() throws Exception {
		referer(PART, TRUNK, P, 1, MAX, WHOLE_REF, PART, Q);
		referer(PART, TRUNK, Q, 1, MAX, WHOLE_REF, PART, P);

		Result result = delete(PART, P);

		assertFalse(result.log().hasErrors());
		assertEquals(List.of(), rows(PART));
	}

	/** A mandatory column can not be cleared, the message names it. */
	public void testMandatoryColumn() throws Exception {
		referer(MANDATORY, TRUNK, P, 1, MAX, ANY_REF, TARGET, B);
		delete();

		insertObject(TARGET, A, TYPE);
		referer(MANDATORY, TRUNK, Q, 1, MAX, ANY_REF, TARGET, A);
		BufferingProtocol log = delete(TARGET, A).log();

		assertTrue(log.hasErrors());
		String error = log.getErrors().toString();
		assertTrue(error, error.contains(MANDATORY));
		assertTrue(error, error.contains("'" + ANY_REF + "'"));
	}

	/** The objects of a type are treated like single ones, those of a missing table as well. */
	public void testDeleteInstances() throws Exception {
		referer(OPTIONAL, TRUNK, P, 1, MAX, ANY_REF, TARGET, A);
		referer(OPTIONAL, TRUNK, Q, 1, MAX, ANY_REF, MISSING, A);
		referer(PART, TRUNK, P, 1, MAX, WHOLE_REF, TARGET, A);
		referer(PART, TRUNK, Q, 1, MAX, WHOLE_REF, MISSING, A);

		run((context, log, connection) -> {
			try {
				ModelDataCleanup cleanup = new ModelDataCleanup(context, log, connection);
				cleanup.deleteInstances(TRUNK, TARGET, Set.of(LongID.valueOf(TYPE)));
				cleanup.deleteInstances(TRUNK, MISSING, Set.of(LongID.valueOf(TYPE)));
				context.revalidateXRef(log, connection);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, null);

		assertEquals(List.of("11:[1, MAX] - -", "12:[1, MAX] - -"), columns(OPTIONAL, ANY_REF, TARGET_REF));
		assertEquals(List.of(), rows(PART));
	}

	/** The columns referring to an object of a missing table are treated like the ones of other objects. */
	public void testDeleteObjectOfMissingTable() throws Exception {
		referer(OPTIONAL, TRUNK, P, 1, MAX, ANY_REF, MISSING, A);
		referer(OPTIONAL, TRUNK, Q, 1, MAX, ANY_REF, MISSING, B);
		referer(PART, TRUNK, P, 1, MAX, WHOLE_REF, MISSING, A);
		referer(PART, TRUNK, Q, 1, MAX, WHOLE_REF, MISSING, B);
		insertFlexData(MISSING, A);
		insertFlexData(MISSING, B);

		assertEquals(0, delete(MISSING, A).deleted());

		assertEquals(List.of("11:[1, MAX] - -", "12:[1, MAX] " + MISSING + ":2 -"),
			columns(OPTIONAL, ANY_REF, TARGET_REF));
		assertEquals(List.of("12:[1, MAX] " + MISSING + ":2"), columns(PART, WHOLE_REF));
		assertEquals(List.of(row(B, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
	}

	/** A column that only the stored schema declares is skipped, the other ones are cleared. */
	public void testMissingColumn() throws Exception {
		DBAttribute column = reference(OPTIONAL, TARGET_REF).getColumn(ReferencePart.name);
		String renamed = column.getDBName() + "_X";
		referer(OPTIONAL, TRUNK, P, 1, MAX, ANY_REF, TARGET, A);

		renameColumn(OPTIONAL, column, column.getDBName(), renamed);
		try {
			assertEquals(1, delete().deleted());
		} finally {
			renameColumn(OPTIONAL, column, renamed, column.getDBName());
		}

		assertEquals(List.of("11:[1, MAX] - -"), columns(OPTIONAL, ANY_REF, TARGET_REF));
	}

	private static void renameColumn(String typeName, DBAttribute column, String oldName, String newName)
			throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			query(modifyColumnName(SQLFactory.table(table(typeName).getDBMapping().getDBName()), oldName, newName,
				column.getSQLType(), column.isSQLNotNull(), column.isBinary(), column.getSQLSize(),
				column.getSQLPrecision())).toSql(connection.getSQLDialect()).executeUpdate(connection);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private Result delete() throws Exception {
		Result result = delete(TARGET, A);
		assertFalse("Errors: " + result.log().getErrors(), result.log().hasErrors());
		return result;
	}

	private Result delete(String table, long id) throws Exception {
		int[] deleted = { -1 };
		BufferingProtocol result = run((context, log, connection) -> {
			try {
				deleted[0] = new ModelDataCleanup(context, log, connection)
					.deleteObjects(TRUNK, table, List.of(LongID.valueOf(id)));
				context.revalidateXRef(log, connection);
			} catch (SQLException ex) {
				throw new RuntimeException(ex);
			}
		}, null);
		return new Result(deleted[0], result);
	}

	private record Result(int deleted, BufferingProtocol log) {
		// Pure value.
	}

	/** Writes a row of an object whose given column refers to the given target. */
	private void referer(String table, long branch, long id, long revMin, long revMax, String column,
			String targetTable, long target) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin);
		values.put(BasicTypes.REV_MAX_DB_NAME, revMax);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, branch);
		putReference(values, reference(table, PersistentObject.TYPE_REF),
			ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE, TYPE, 0);
		for (String other : List.of(ANY_REF, TARGET_REF, WHOLE_REF)) {
			if (table(table).hasAttribute(other)) {
				putReference(values, reference(table, other), null, 0, 0);
			}
		}
		putReference(values, reference(table, column), targetTable, target, MAX);
		insertRow(table, values);
	}

	private static MOReference reference(String table, String name) {
		return (MOReference) table(table).getAttribute(name);
	}

	/**
	 * The life time and the given references of the rows of the test, "-" for an empty reference.
	 */
	private List<String> columns(String typeName, String... references) throws SQLException {
		MOClass table = table(typeName);
		List<String> result = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try (Statement statement = connection.createStatement()) {
			DBHelper sql = connection.getSQLDialect();
			String id = sql.columnRef(BasicTypes.IDENTIFIER_DB_NAME);
			String revMin = sql.columnRef(BasicTypes.REV_MIN_DB_NAME);
			try (ResultSet rows = statement.executeQuery("SELECT * FROM "
				+ sql.tableRef(table.getDBMapping().getDBName()) + " WHERE " + id + " >= " + FIRST_ID
				+ " ORDER BY " + id + ", " + revMin)) {
				while (rows.next()) {
					StringBuilder row = new StringBuilder(row(rows.getLong(BasicTypes.IDENTIFIER_DB_NAME),
						rows.getLong(BasicTypes.REV_MIN_DB_NAME), rows.getLong(BasicTypes.REV_MAX_DB_NAME)));
					for (String name : references) {
						row.append(' ').append(value(rows, reference(typeName, name)));
					}
					result.add(row.toString());
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	private static String value(ResultSet rows, MOReference reference) throws SQLException {
		long target = rows.getLong(reference.getColumn(ReferencePart.name).getDBName());
		DBAttribute typeColumn = reference.getColumn(ReferencePart.type);
		String type = typeColumn == null ? null : rows.getString(typeColumn.getDBName());
		if (target == 0) {
			assertNull("No type without a target.", type);
			return "-";
		}
		return (type == null ? "" : type + ":") + (target - FIRST_ID);
	}

	public static Test suite() {
		return KBSetup.withAndWithoutBranches(TestModelDataCleanupReferences::kbTest);
	}

	private static Test kbTest() {
		Test kbSetup = KBSetup.getSingleKBTest(THIS_CLASS);
		String configFileName = THIS_CLASS.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		String createFilePath = CustomPropertiesDecorator.createFileName(THIS_CLASS, configFileName);
		Test customConfigSetup = TestUtils.doNotMerge(new CustomPropertiesSetup(kbSetup, createFilePath, true));
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}
}
