/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.element.model.migration.model.DeleteTLModuleProcessor;
import com.top_logic.element.model.migration.model.refactor.DeleteObjectsProcessor;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.migration.MigrationContext;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLModuleSingleton;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.Type;
import com.top_logic.util.TLContext;

/**
 * Test of the values and links of the objects deleted by {@link DeleteObjectsProcessor} and
 * {@link DeleteTLModuleProcessor}.
 */
@SuppressWarnings("javadoc")
public class TestDeleteObjectsWithValues extends AbstractLinkTableMigrationTest {

	private static final String OBJECT_TABLE = "GenericObject";

	private static final String LINKS = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION;

	private static final String SINGLETONS = TlModelFactory.KO_NAME_TL_MODULE_SINGLETONS;

	private static final String MODEL_MODULE = "test.deletedModule";

	private static final long TRUNK = TLContext.TRUNK_ID;

	private static final long OTHER_BRANCH = 2;

	private static final long DELETED = FIRST_ID + 1;

	private static final long OTHER = FIRST_ID + 2;

	private static final long ATTRIBUTE = FIRST_ID + 600;

	/**
	 * The values of the deleted objects are deleted in all branches, the links stay.
	 */
	public void testDeleteObjects() throws Exception {
		boolean branches = types().multipleBranches();
		Type[] type = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			util.createTLModule(connection, TRUNK, MODEL_MODULE, null);
			type[0] = util.createTLStructuredType(connection, TRUNK, MODEL_MODULE, "Deleted", Boolean.FALSE,
				Boolean.FALSE, null, false);
		});
		try {
			long typeId = ((LongID) type[0].getID()).longValue();
			insertObject(OBJECT_TABLE, DELETED, typeId);
			if (branches) {
				insertObject(OBJECT_TABLE, OTHER_BRANCH, DELETED, typeId, 2, MAX);
			}
			insertObject(OBJECT_TABLE, OTHER, FIRST_ID + 501);
			for (long id : new long[] { DELETED, OTHER }) {
				insertFlexData(OBJECT_TABLE, id);
				insertFlexBinary(OBJECT_TABLE, id, "key-" + id);
			}
			if (branches) {
				insertFlexData(OBJECT_TABLE, OTHER_BRANCH, DELETED, 2, MAX);
				insertFlexBinary(OBJECT_TABLE, OTHER_BRANCH, DELETED, "content", "key", 2, MAX);
			}
			insertLink(LINKS, FIRST_ID + 10, 1, MAX, OBJECT_TABLE, OTHER, ATTRIBUTE, OBJECT_TABLE, DELETED, 0);

			BufferingProtocol log = migrate(processors(migration("<delete-objects table=\"" + OBJECT_TABLE
				+ "\" type=\"" + MODEL_MODULE + ":Deleted\"/>")), TestDeleteObjectsWithValues::revalidate);

			assertEquals(List.of(row(OTHER, 1, MAX)), rows(OBJECT_TABLE));
			assertEquals(List.of(row(OTHER, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
			assertEquals(List.of(row(OTHER, 1, MAX)), rows(AbstractFlexDataManager.FLEX_BINARY_DATA));
			assertEquals(List.of(row(FIRST_ID + 10, 1, MAX)), rows(LINKS));
			assertInfo(log, "Deleted " + (branches ? 2 : 1) + " rows from table '" + OBJECT_TABLE + "'.");
		} finally {
			deleteModule();
		}
	}

	/**
	 * The singletons of a deleted module are deleted with their values and links.
	 */
	public void testDeleteModuleSingletons() throws Exception {
		Module[] module = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			util.createTLModule(connection, TRUNK, MODEL_MODULE, null);
			module[0] = util.getTLModule(connection, TRUNK, MODEL_MODULE);
		});

		insertObject(OBJECT_TABLE, DELETED, FIRST_ID + 500);
		insertObject(OBJECT_TABLE, OTHER, FIRST_ID + 500);
		insertSingleton(FIRST_ID + 20, ((LongID) module[0].getID()).longValue(), DELETED);
		for (long id : new long[] { DELETED, OTHER }) {
			insertFlexData(OBJECT_TABLE, id);
			insertFlexBinary(OBJECT_TABLE, id, "key-" + id);
		}
		insertLink(LINKS, FIRST_ID + 10, 1, MAX, OBJECT_TABLE, DELETED, ATTRIBUTE, OBJECT_TABLE, OTHER, 0);
		insertLink(LINKS, FIRST_ID + 11, 1, MAX, OBJECT_TABLE, OTHER, ATTRIBUTE, OBJECT_TABLE, DELETED, 0);
		insertLink(LINKS, FIRST_ID + 12, 1, MAX, OBJECT_TABLE, OTHER, ATTRIBUTE, OBJECT_TABLE, OTHER, 0);

		BufferingProtocol log = deleteModule();

		assertEquals(List.of(), rows(SINGLETONS));
		assertEquals(List.of(row(OTHER, 1, MAX)), rows(OBJECT_TABLE));
		assertEquals(List.of(row(OTHER, 1, MAX)), rows(AbstractFlexDataManager.FLEX_DATA));
		assertEquals(List.of(row(OTHER, 1, MAX)), rows(AbstractFlexDataManager.FLEX_BINARY_DATA));
		assertEquals(List.of(row(FIRST_ID + 12, 1, MAX)), rows(LINKS));
		assertInfo(log, "Deleted 1 singletons of module '" + MODEL_MODULE + "' from table " + OBJECT_TABLE + ".");
	}

	private void insertSingleton(long id, long module, long singleton) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put(BasicTypes.IDENTIFIER_DB_NAME, id);
		values.put(BasicTypes.REV_MIN_DB_NAME, 1L);
		values.put(BasicTypes.REV_MAX_DB_NAME, MAX);
		values.put(BasicTypes.REV_CREATE_DB_NAME, 1L);
		values.put(BasicTypes.BRANCH_DB_NAME, TRUNK);
		putReference(values, (MOReference) table(SINGLETONS).getAttribute("module"),
			TlModelFactory.KO_NAME_TL_MODULE, module, 0);
		putReference(values, (MOReference) table(SINGLETONS).getAttribute(TLModuleSingleton.SINGLETON_ATTR),
			OBJECT_TABLE, singleton, 0);
		values.put(table(SINGLETONS).getAttribute("name").getDbMapping()[0].getDBName(), "ROOT");
		insertRow(SINGLETONS, values);
	}

	private BufferingProtocol deleteModule() throws Exception {
		return migrate(processors(migration("<delete-module name=\"" + MODEL_MODULE + "\"/>")),
			TestDeleteObjectsWithValues::revalidate);
	}

	private static void revalidate(MigrationContext context, BufferingProtocol log, PooledConnection connection)
			throws SQLException {
		context.revalidateXRef(log, connection);
	}

	public static Test suite() {
		return suite(TestDeleteObjectsWithValues.class);
	}

}
