/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.migration;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.TLID;
import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.sql.SQLH;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.db2.SourceReference;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.impl.util.TLStructuredTypeColumns;
import com.top_logic.model.internal.PersistentType;
import com.top_logic.model.migration.Util;
import com.top_logic.model.migration.data.BranchIdType;
import com.top_logic.model.migration.data.Module;
import com.top_logic.model.migration.data.Type;
import com.top_logic.model.migration.data.TypeGeneralization;
import com.top_logic.util.TLContext;

/**
 * Test of the model migration processors creating a model element whose name was used by an
 * element deleted before, e.g. by an incremental model change of the running application.
 *
 * <p>
 * The deleted element keeps its historic rows. A creating processor must neither take it for an
 * existing element nor create a second element with the same name in the historic revisions:
 * It revives the deleted element with its identifier, starting directly after its deletion.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestReviveDeletedModelElements extends AbstractLinkTableMigrationTest {

	private static final String MODEL_MODULE = "test.revive.deleted";

	private static final String CLASS_A = "A";

	private static final String CLASS_B = "B";

	private static final String ENUM = "E";

	private static final String PROPERTY = "name";

	private static final String REFERENCE = "ref";

	private static final String CLASSIFIER = "c1";

	private static final String A = MODEL_MODULE + ":" + CLASS_A;

	private static final String B = MODEL_MODULE + ":" + CLASS_B;

	private static final String E = MODEL_MODULE + ":" + ENUM;

	private static final String TL_OBJECT = "tl.model:TLObject";

	private static final String TL_STRING = "tl.core:String";

	private static final long TRUNK = TLContext.TRUNK_ID;

	private static final String MODULE_TABLE = TlModelFactory.KO_NAME_TL_MODULE;

	private static final String CLASS_TABLE = ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE;

	private static final String ENUM_TABLE = TlModelFactory.KO_NAME_TL_ENUMERATION;

	private static final String PART_TABLE = ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE;

	private static final String CLASSIFIER_TABLE = TlModelFactory.KO_NAME_TL_CLASSIFIER;

	private static final String GENERALIZATION_TABLE = ApplicationObjectUtil.META_ELEMENT_GENERALIZATIONS;

	/**
	 * The steps creating a module with a class, an enumeration and their parts.
	 */
	private static final String CREATE_MODULE =
		"<create-module name=\"" + MODEL_MODULE + "\"/>"
			+ "<create-class name=\"" + A + "\" primary-generalization=\"" + TL_OBJECT + "\"/>"
			+ "<create-property name=\"" + A + "#" + PROPERTY + "\" type=\"" + TL_STRING + "\"/>"
			+ "<create-reference name=\"" + A + "#" + REFERENCE + "\" type=\"" + A + "\"/>"
			+ "<create-enumeration name=\"" + E + "\"/>"
			+ "<create-classifier name=\"" + E + "#" + CLASSIFIER + "\"/>";

	private String _baseline;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_baseline = readBaseline();
	}

	@Override
	protected void tearDown() throws Exception {
		deleteTestModule();
		storeBaseline(_baseline);
		super.tearDown();
	}

	/**
	 * Creating a deleted module with its elements again revives all of them: Each element keeps
	 * its identifier and gets a row starting directly after its deletion.
	 */
	public void testReviveDeletedModule() throws Exception {
		migrate(processors(migration(CREATE_MODULE)), null);
		Map<String, BranchIdType> created = elements();

		for (BranchIdType element : created.values()) {
			markDeleted(element);
		}
		// The model baseline does not contain deleted elements.
		storeBaseline(_baseline);
		assertNull("Lookup found the deleted module.", module());

		BufferingProtocol log = migrate(processors(migration(CREATE_MODULE)), null);
		assertFalse("Deleted element taken for an existing one: " + log.getInfos(),
			log.getInfos().stream().anyMatch(info -> info.contains("already exists")));

		Map<String, BranchIdType> revived = elements();
		assertEquals("Elements not revived with their identifiers.", ids(created), ids(revived));
		for (BranchIdType element : revived.values()) {
			assertRevived(element);
		}
	}

	/**
	 * Creating a deleted class in a module that still exists revives the class and its primary
	 * generalization, and a further generalization can be added to it.
	 */
	public void testReviveDeletedClass() throws Exception {
		migrate(processors(migration(CREATE_MODULE)), null);
		String baselineWithoutB = readBaseline();
		migrate(processors(migration(
			"<create-class name=\"" + B + "\" primary-generalization=\"" + TL_OBJECT + "\"/>")), null);
		Type b = type(CLASS_B);
		List<TypeGeneralization> generalizations = generalizations(b);
		assertEquals(1, generalizations.size());

		markDeleted(b);
		markDeleted(generalizations.get(0));
		storeBaseline(baselineWithoutB);
		assertNull("Lookup found the deleted class.", type(CLASS_B));

		migrate(processors(migration(
			"<create-class name=\"" + B + "\" primary-generalization=\"" + TL_OBJECT + "\"/>"
				+ "<add-class-generalizations name=\"" + B + "\">"
				+ "<generalizations><generalization type=\"" + A + "\"/></generalizations>"
				+ "</add-class-generalizations>")),
			null);

		Type revived = type(CLASS_B);
		assertEquals("Class not revived with its identifier.", b.getID(), revived.getID());
		assertRevived(revived);
		assertRevived(generalizations.get(0));
		Set<TLID> destinations = new LinkedHashSet<>();
		for (TypeGeneralization link : generalizations(revived)) {
			destinations.add(link.getDestination());
		}
		assertEquals("Generalizations of the revived class.",
			Set.of(type(TL_OBJECT).getID(), type(CLASS_A).getID()), destinations);
	}

	/**
	 * A class renamed later is not revived under its old name, since it still exists under its new
	 * one: Creating a class with the old name creates a new class.
	 */
	public void testRenamedClassNotRevived() throws Exception {
		migrate(processors(migration(CREATE_MODULE)), null);
		Type a = type(CLASS_A);
		// Renaming by a migration rewrites all rows of the class and the model baseline.
		migrate(processors(migration("<update-class name=\"" + A + "\" new-name=\"" + B + "\"/>")), null);
		renamedLater(a, CLASS_A);
		assertNull("Lookup found the class under its old name.", type(CLASS_A));

		migrate(processors(migration(
			"<create-class name=\"" + A + "\" primary-generalization=\"" + TL_OBJECT + "\"/>")), null);

		Type created = type(CLASS_A);
		assertNotNull("Class not created.", created);
		assertFalse("Renamed class revived under its old name.", created.getID().equals(a.getID()));
		assertEquals("Renamed class lost.", a.getID(), type(CLASS_B).getID());
	}

	/**
	 * The elements created by {@link #CREATE_MODULE}, by a description of the element.
	 */
	private Map<String, BranchIdType> elements() throws Exception {
		Map<String, BranchIdType> result = new LinkedHashMap<>();
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			Module module = util.getTLModule(connection, TRUNK, MODEL_MODULE);
			result.put("module", module);
			Type a = util.getTLTypeOrFail(connection, module, CLASS_A);
			result.put(A, a);
			result.put(A + "#" + PROPERTY, util.getTLTypePart(connection, a, PROPERTY));
			result.put(A + "#" + REFERENCE, util.getTLTypePart(connection, a, REFERENCE));
			Type association = util.getTLTypeOrFail(connection, module,
				TLStructuredTypeColumns.syntheticAssociationName(CLASS_A, REFERENCE));
			result.put("association", association);
			result.put("self end", util.getTLTypePart(connection, association,
				TLStructuredTypeColumns.SELF_ASSOCIATION_END_NAME));
			result.put("target end", util.getTLTypePart(connection, association, REFERENCE));
			// Historic rows of a link with another order are reported separately.
			Map<TLID, TypeGeneralization> generalizations = new LinkedHashMap<>();
			for (TypeGeneralization link : util.getGeneralizations(connection, a)) {
				generalizations.putIfAbsent(link.getID(), link);
			}
			assertEquals(1, generalizations.size());
			result.put(A + " generalization", generalizations.values().iterator().next());
			Type e = util.getTLTypeOrFail(connection, module, ENUM);
			result.put(E, e);
			result.put(E + "#" + CLASSIFIER, util.getTLTypePart(connection, e, CLASSIFIER));
		});
		for (Map.Entry<String, BranchIdType> entry : result.entrySet()) {
			assertNotNull("Missing " + entry.getKey(), entry.getValue());
		}
		return result;
	}

	private static Map<String, TLID> ids(Map<String, BranchIdType> elements) {
		Map<String, TLID> result = new LinkedHashMap<>();
		elements.forEach((key, element) -> result.put(key, element.getID()));
		return result;
	}

	private Module module() throws Exception {
		Module[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			result[0] = context.getSQLUtils().getTLModule(connection, TRUNK, MODEL_MODULE);
		});
		return result[0];
	}

	/**
	 * The type with the given name in the test module, or the given qualified type.
	 */
	private Type type(String typeName) throws Exception {
		Type[] result = { null };
		migrate(noProcessor(), (context, log, connection) -> {
			Util util = context.getSQLUtils();
			int separator = typeName.indexOf(':');
			if (separator < 0) {
				result[0] = util.getTLTypeOrNull(connection, TRUNK, MODEL_MODULE, typeName);
			} else {
				result[0] = util.getTLTypeOrNull(connection, TRUNK, typeName.substring(0, separator),
					typeName.substring(separator + 1));
			}
		});
		return result[0];
	}

	private List<TypeGeneralization> generalizations(Type type) throws Exception {
		List<TypeGeneralization> result = new ArrayList<>();
		migrate(noProcessor(), (context, log, connection) -> {
			result.addAll(context.getSQLUtils().getGeneralizations(connection, type));
		});
		return result;
	}

	/**
	 * Ends the life time of the current row of the given element in the revision it started, as
	 * deleting the element in the knowledge base does.
	 */
	private void markDeleted(BranchIdType element) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			String revMax = sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME);
			try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE " + tableRef(sqlDialect, element.getTable())
					+ " SET " + revMax + " = " + sqlDialect.columnRef(BasicTypes.REV_MIN_DB_NAME)
					+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?"
					+ " AND " + revMax + " = ?")) {
				statement.setLong(1, id(element));
				statement.setLong(2, MAX);
				assertEquals("No current row of " + element, 1, statement.executeUpdate());
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	/**
	 * Splits the history of the given type, as renaming the type in the knowledge base does: The
	 * current row ends and is continued by a row with the current name, the ended row gets the
	 * given old name.
	 */
	private void renamedLater(Type type, String oldName) throws SQLException {
		Map<String, Object> values = new LinkedHashMap<>();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"SELECT * FROM " + tableRef(sqlDialect, type.getTable())
					+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?")) {
				statement.setLong(1, id(type));
				try (ResultSet row = statement.executeQuery()) {
					assertTrue(row.next());
					ResultSetMetaData metaData = row.getMetaData();
					for (int n = 1; n <= metaData.getColumnCount(); n++) {
						values.put(metaData.getColumnLabel(n), row.getObject(n));
					}
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		markDeleted(type);
		long revMin = ((Number) values.get(BasicTypes.REV_MIN_DB_NAME)).longValue();
		values.put(BasicTypes.REV_MIN_DB_NAME, revMin + 1);
		insertRow(type.getTable(), values);

		PooledConnection writeConnection = pool().borrowWriteConnection();
		try {
			DBHelper sqlDialect = writeConnection.getSQLDialect();
			try (PreparedStatement statement = writeConnection.prepareStatement(
				"UPDATE " + tableRef(sqlDialect, type.getTable())
					+ " SET " + sqlDialect.columnRef(SQLH.mangleDBName(TLNamed.NAME_ATTRIBUTE)) + " = ?"
					+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?"
					+ " AND " + sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME) + " = ?")) {
				statement.setString(1, oldName);
				statement.setLong(2, id(type));
				statement.setLong(3, revMin);
				assertEquals(1, statement.executeUpdate());
			}
			writeConnection.commit();
		} finally {
			pool().releaseWriteConnection(writeConnection);
		}
	}

	/**
	 * Checks that the given element has two rows: the one ending with its deletion, and the one
	 * reviving it in the revision after.
	 */
	private void assertRevived(BranchIdType element) throws SQLException {
		List<long[]> lifeTimes = new ArrayList<>();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			try (PreparedStatement statement = connection.prepareStatement(
				"SELECT " + sqlDialect.columnRef(BasicTypes.REV_MIN_DB_NAME) + ", "
					+ sqlDialect.columnRef(BasicTypes.REV_MAX_DB_NAME) + ", "
					+ sqlDialect.columnRef(BasicTypes.REV_CREATE_DB_NAME)
					+ " FROM " + tableRef(sqlDialect, element.getTable())
					+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?"
					+ " ORDER BY " + sqlDialect.columnRef(BasicTypes.REV_MIN_DB_NAME))) {
				statement.setLong(1, id(element));
				try (ResultSet rows = statement.executeQuery()) {
					while (rows.next()) {
						lifeTimes.add(new long[] { rows.getLong(1), rows.getLong(2), rows.getLong(3) });
					}
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		assertEquals("Rows of " + element, 2, lifeTimes.size());
		long[] deleted = lifeTimes.get(0);
		long[] revived = lifeTimes.get(1);
		assertEquals("Deleted row of " + element + " changed.", deleted[0], deleted[1]);
		assertEquals("Revived row of " + element + " does not follow the deletion.", deleted[1] + 1, revived[0]);
		assertEquals("Revived row of " + element + " is not current.", MAX, revived[1]);
		assertEquals("Revived " + element + " changed its creation revision.", deleted[2], revived[2]);
	}

	/**
	 * Removes all rows of the test module and its elements, including the historic ones.
	 */
	private void deleteTestModule() throws SQLException {
		Set<Long> modules = ids(MODULE_TABLE, SQLH.mangleDBName(TLNamed.NAME_ATTRIBUTE), Set.of(MODEL_MODULE));
		Set<Long> classes = ids(CLASS_TABLE, Util.refID(PersistentType.MODULE_REF), modules);
		Set<Long> enums = ids(ENUM_TABLE, Util.refID(PersistentType.MODULE_REF), modules);
		Set<Long> parts = ids(PART_TABLE, Util.refID(TLStructuredTypePart.OWNER_ATTR), classes);
		Set<Long> classifiers = ids(CLASSIFIER_TABLE, Util.refID(FastListElement.OWNER_ATTRIBUTE), enums);
		Set<Long> generalizations =
			ids(GENERALIZATION_TABLE, Util.refID(SourceReference.REFERENCE_SOURCE_NAME), classes);

		delete(GENERALIZATION_TABLE, generalizations);
		delete(CLASSIFIER_TABLE, classifiers);
		delete(PART_TABLE, parts);
		delete(ENUM_TABLE, enums);
		delete(CLASS_TABLE, classes);
		delete(MODULE_TABLE, modules);
	}

	/**
	 * The identifiers of all rows of the given table with one of the given values in the given
	 * column.
	 */
	private Set<Long> ids(String table, String column, Set<?> values) throws SQLException {
		Set<Long> result = new LinkedHashSet<>();
		PooledConnection connection = pool().borrowReadConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			for (Object value : values) {
				try (PreparedStatement statement = connection.prepareStatement(
					"SELECT " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME)
						+ " FROM " + tableRef(sqlDialect, table)
						+ " WHERE " + sqlDialect.columnRef(column) + " = ?")) {
					statement.setObject(1, value);
					try (ResultSet rows = statement.executeQuery()) {
						while (rows.next()) {
							result.add(rows.getLong(1));
						}
					}
				}
			}
		} finally {
			pool().releaseReadConnection(connection);
		}
		return result;
	}

	private void delete(String table, Set<Long> ids) throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try {
			DBHelper sqlDialect = connection.getSQLDialect();
			for (Long id : ids) {
				try (PreparedStatement statement = connection.prepareStatement(
					"DELETE FROM " + tableRef(sqlDialect, table)
						+ " WHERE " + sqlDialect.columnRef(BasicTypes.IDENTIFIER_DB_NAME) + " = ?")) {
					statement.setLong(1, id);
					statement.executeUpdate();
				}
			}
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static String tableRef(DBHelper sqlDialect, String table) {
		return sqlDialect.tableRef(table(table).getDBMapping().getDBName());
	}

	private static long id(BranchIdType element) {
		return ((LongID) element.getID()).longValue();
	}

	public static Test suite() {
		return suite(TestReviveDeletedModelElements.class);
	}

}
