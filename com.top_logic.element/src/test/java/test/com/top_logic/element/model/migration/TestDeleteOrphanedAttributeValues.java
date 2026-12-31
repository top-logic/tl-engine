/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.processors.DeleteOrphanedAttributeValuesProcessor;

/**
 * Test of {@link DeleteOrphanedAttributeValuesProcessor}.
 */
@SuppressWarnings("javadoc")
public class TestDeleteOrphanedAttributeValues extends AbstractLinkTableMigrationTest {

	private static final String OBJECT_TABLE = "GenericObject";

	private static final String MISSING_TABLE = "TableNotInDatabase";

	private static final String UNKNOWN_TABLE = "TableNotInStoredSchema";

	private static final long TRUNK = 1L;

	private static final long OTHER_BRANCH = 2L;

	private static final long LIVING = FIRST_ID + 1;

	private static final long HISTORIC = FIRST_ID + 2;

	private static final long ORPHAN = FIRST_ID + 3;

	private static final long BRANCHED = FIRST_ID + 4;

	private static final long OF_MISSING_TABLE = FIRST_ID + 5;

	private static final long TYPE = FIRST_ID + 500;

	/**
	 * Only the values without an object in any revision are deleted, from both tables.
	 */
	public void testDeleteOrphans() throws Exception {
		insertObject(OBJECT_TABLE, LIVING, TYPE);
		// An object with two rows.
		insertObject(OBJECT_TABLE, TRUNK, HISTORIC, TYPE, 1, 3);
		insertObject(OBJECT_TABLE, TRUNK, HISTORIC, TYPE, 4, 6);
		for (long id : new long[] { LIVING, ORPHAN }) {
			insertValues(OBJECT_TABLE, TRUNK, id, 1, MAX);
		}
		insertValues(OBJECT_TABLE, TRUNK, HISTORIC, 1, 6);
		// A former value of a missing object.
		insertValues(OBJECT_TABLE, TRUNK, ORPHAN + 100, 2, 5);
		insertValues(MISSING_TABLE, TRUNK, OF_MISSING_TABLE, 1, MAX);
		// The identifier of a living object, but of another table.
		insertValues(MISSING_TABLE, TRUNK, LIVING + 100, 1, MAX);

		BufferingProtocol log = cleanup();

		for (String flexTable : flexTypes()) {
			assertEquals(List.of(row(LIVING, 1, MAX), row(HISTORIC, 1, 6)), rows(flexTable));
		}
		assertEquals(List.of(row(LIVING, 1, MAX), row(HISTORIC, 1, 3), row(HISTORIC, 4, 6)),
			rows(OBJECT_TABLE).stream().sorted().toList());
		for (String flexTable : List.of(AbstractFlexDataManager.FLEX_DATA_DB_NAME,
			AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME)) {
			assertInfo(log, "Deleted 2 values of missing objects of table '" + OBJECT_TABLE + "' from '" + flexTable
				+ "'.");
			assertInfo(log, "Deleted 2 values of missing objects of table '" + MISSING_TABLE + "' from '" + flexTable
				+ "', the table of the objects does not exist.");
		}

		BufferingProtocol second = cleanup();
		assertInfo(second, "Deleted 0 values of missing objects from 'FLEX_DATA'.");
		assertInfo(second, "Deleted 0 values of missing objects from 'FLEX_BINARY'.");
	}

	/**
	 * An object exists in its branch only.
	 */
	public void testBranches() throws Exception {
		if (!types().multipleBranches()) {
			// This test uses branches, but there is no multiple branch support.
			return;
		}

		insertObject(OBJECT_TABLE, LIVING, TYPE);
		insertObject(OBJECT_TABLE, OTHER_BRANCH, BRANCHED, TYPE, 1, MAX);
		insertValues(OBJECT_TABLE, TRUNK, LIVING, 1, MAX);
		insertValues(OBJECT_TABLE, OTHER_BRANCH, LIVING, 2, MAX);
		insertValues(OBJECT_TABLE, TRUNK, BRANCHED, 1, MAX);
		insertValues(OBJECT_TABLE, OTHER_BRANCH, BRANCHED, 2, MAX);

		migrate(processors(migration("<" + DeleteOrphanedAttributeValuesProcessor.Config.TAG_NAME + "/>")),
			(context, log, connection) -> {
				assertTrue("Test needs a database with branches.", context.hasBranchSupport());
			});

		for (String flexTable : flexTypes()) {
			assertEquals(List.of(row(LIVING, 1, MAX), row(BRANCHED, 2, MAX)), rows(flexTable));
		}
	}

	/**
	 * The objects of a table that exists in the database, but not in the stored schema, exist.
	 */
	public void testTableNotInStoredSchema() throws Exception {
		assertNull(types().getTypeOrNull(UNKNOWN_TABLE));
		insertValues(UNKNOWN_TABLE, TRUNK, LIVING, 1, MAX);
		insertValues(UNKNOWN_TABLE, TRUNK, ORPHAN, 1, MAX);

		String table = sqlDialect().tableRef(SQLH.mangleDBName(UNKNOWN_TABLE));
		String branch = sqlDialect().columnRef(BasicTypes.BRANCH_DB_NAME);
		String id = sqlDialect().columnRef(BasicTypes.IDENTIFIER_DB_NAME);
		execute("CREATE TABLE " + table + " (" + branch + " BIGINT NOT NULL, " + id + " BIGINT NOT NULL)");
		try {
			execute("INSERT INTO " + table + " VALUES (" + TRUNK + ", " + LIVING + ")");
			cleanup();
		} finally {
			execute("DROP TABLE " + table);
		}

		for (String flexTable : flexTypes()) {
			assertEquals(List.of(row(LIVING, 1, MAX)), rows(flexTable));
		}
	}

	private static List<String> flexTypes() {
		return List.of(AbstractFlexDataManager.FLEX_DATA, AbstractFlexDataManager.FLEX_BINARY_DATA);
	}

	private void insertValues(String table, long branch, long id, long revMin, long revMax) throws SQLException {
		insertFlexData(table, branch, id, revMin, revMax);
		insertFlexBinary(table, branch, id, "content", "key-" + id, revMin, revMax);
	}

	private BufferingProtocol cleanup() throws Exception {
		return migrate(
			processors(migration("<" + DeleteOrphanedAttributeValuesProcessor.Config.TAG_NAME + "/>")), null);
	}

	private static DBHelper sqlDialect() throws SQLException {
		return pool().getSQLDialect();
	}

	private static void execute(String sql) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (Statement statement = connection.createStatement()) {
			statement.execute(sql);
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	public static Test suite() {
		return suite(TestDeleteOrphanedAttributeValues.class);
	}

}
