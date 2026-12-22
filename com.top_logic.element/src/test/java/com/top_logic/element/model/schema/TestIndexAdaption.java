/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import junit.framework.Test;

import com.top_logic.basic.sql.DBHelper;
import com.top_logic.model.config.annotation.WithDBIndex;

/**
 * Test of creating and dropping the indexes requested by {@link WithDBIndex} in a database with
 * existing tables.
 */
@SuppressWarnings("javadoc")
public class TestIndexAdaption extends AbstractColumnAdaptionTest {

	private static final String INDEX = "<with-db-index/>";

	private static final String TEXT_INDEX = "TEXT BRANCH REV_MAX";

	/** The index is added to an existing column, and dropped again. The column is kept. */
	public void testExistingColumn() throws Exception {
		doTestExistingColumn(null);
	}

	/** Another migration is pending. */
	public void testExistingColumnWithMigration() throws Exception {
		doTestExistingColumn("");
	}

	private void doTestExistingColumn(String processors) throws Exception {
		String special = subtype();
		start(model(item(ON, property("text", "String", size(20))), special));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		set(first, "text", "two");
		create("sub", "Special", Map.of("text", "three"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Map<String, String> indexes = indexes(table());
		Map<String, String> subIndexes = indexes(subTable(_id));
		assertFalse(indexes.toString(), indexes.containsValue(TEXT_INDEX));

		start(model(item(ON, property("text", "String", size(20), INDEX)), special), processors);
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		assertAdded(subIndexes, subTable(_id), "TEXT", TEXT_INDEX);
		assertEquals(before, state(rev));
		assertComplete();

		start(model(item(ON, property("text", "String", size(20))), special), processors);
		assertEquals(indexes, indexes(table()));
		assertEquals(subIndexes, indexes(subTable(_id)));
		assertTrue(hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		assertComplete();

		// Together with the annotation of the column.
		start(model(item(ON, property("text", "String", size(20), INDEX)), special), processors);
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		start(model(item("", property("text", "String")), special), processors);
		assertEquals(indexes, indexes(table()));
		assertTrue(hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		assertComplete();
	}

	/** The index is requested together with its column. */
	public void testAddedColumn() throws Exception {
		doTestAddedColumn(null);
	}

	public void testAddedColumnWithMigration() throws Exception {
		doTestAddedColumn("");
	}

	public void testAddedColumnWithReplay() throws Exception {
		doTestAddedColumn(REPLAY);
	}

	private void doTestAddedColumn(String processors) throws Exception {
		start(model(item("", property("text", "String"), property("number", "Integer")), subtype()));
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1));
		set(first, "text", "two");
		create("sub", "Special", Map.of("text", "three"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Map<String, String> indexes = indexes(table());

		start(model(item(ON, property("text", "String", INDEX), property("number", "Integer", INDEX)), subtype()),
			processors);
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		Map<String, String> expected = new TreeMap<>(indexes);
		expected.put(dbName(table()) + "_TEXT", TEXT_INDEX);
		expected.put(dbName(table()) + "_NUMBER", "NUMBER BRANCH REV_MAX");
		assertEquals(expected, indexes(table()));
		assertComplete();
	}

	/** Not all changes are in the database, when the application stops. */
	public void testInterrupted() throws Exception {
		String plain = model(item(ON, property("text", "String", size(20)), property("number", "Integer")));
		String annotated =
			model(item(ON, property("text", "String", size(20), INDEX), property("number", "Integer", INDEX)));
		start(plain);
		create("first", "Item", Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String plainSchema = storedSchema();
		Map<String, String> plainIndexes = indexes(table());
		start(annotated);
		String annotatedSchema = storedSchema();
		Map<String, String> annotatedIndexes = indexes(table());

		// One index is created.
		sql("DROP INDEX " + ref(dbName(table()) + "_NUMBER"));
		storeSchema(plainSchema);
		start(annotated);
		assertEquals(annotatedIndexes, indexes(table()));
		assertEquals(annotatedSchema, storedSchema());
		assertComplete();

		// One index is dropped.
		sql("DROP INDEX " + ref(dbName(table()) + "_NUMBER"));
		start(plain);
		assertEquals(plainIndexes, indexes(table()));
		assertComplete();

		// The column is renamed, its index is dropped.
		start(annotated);
		sql("DROP INDEX " + ref(dbName(table()) + "_TEXT"));
		sql("ALTER TABLE " + dbTable(table()) + " ALTER COLUMN " + ref("TEXT") + " RENAME TO " + ref("other"));
		start(model(item(ON, property("text", "String", size(20), INDEX, column("other")),
			property("number", "Integer", INDEX))));
		assertEquals("other BRANCH REV_MAX", indexes(table()).get(dbName(table()) + "_other"));
		assertEquals(annotatedIndexes.size(), indexes(table()).size());
		assertEquals(before, state(rev));
		assertComplete();
	}

	/** An indexed column is renamed and widened. */
	public void testChangedColumn() throws Exception {
		start(model(item(ON, property("text", "String", size(20))), subtype()));
		Map<String, String> indexes = indexes(table());
		start(model(item(ON, property("text", "String", size(20), INDEX)), subtype()));
		ObjectId first = create("first", "Item", Map.of("text", "x".repeat(20)));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(ON, property("text", "String", size(50), INDEX)), subtype()));
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		assertComplete();

		start(model(item(ON, property("text", "String", size(50), INDEX, column("other"))), subtype()));
		assertAdded(indexes, table(), "other", "other BRANCH REV_MAX");
		assertComplete();

		start(model(item(ON, property("text", "String", size(80), INDEX, column("third"))), subtype()), "");
		assertAdded(indexes, table(), "third", "third BRANCH REV_MAX");
		assertEquals(before, state(rev));
		set(first, "text", "x".repeat(80));
		assertComplete();
	}

	/** The index is dropped, when the last property sharing the column does not request it. */
	public void testSharedColumn() throws Exception {
		String indexed = property("text", "String", INDEX);
		String plain = property("text", "String");
		start(model(item(ON, plain), type("Second", table(), ON, "", plain)));
		Map<String, String> indexes = indexes(table());
		start(model(item(ON, indexed), type("Second", table(), ON, "", indexed)));
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		start(model(item(ON, plain), type("Second", table(), ON, "", indexed)));
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		start(model(item(ON, plain), type("Second", table(), ON, "", plain)));
		assertEquals(indexes, indexes(table()));
	}

	/** The property with the index is renamed by a migration. */
	public void testRenamedProperty() throws Exception {
		start(model(item(ON, property("text", "String", INDEX)), subtype()));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		create("sub", "Special", Map.of("text", "three"));
		set(first, "text", "two");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String name = type("Item") + "#";
		start(model(item(ON, property("renamed", "String", INDEX)), subtype()),
			"<update-property name=\"" + name + "text\" new-name=\"" + name + "renamed\"/>");
		assertEquals(before, state(rev, Map.of("text", "renamed")));
		for (String table : List.of(table(), subTable(_id))) {
			Map<String, String> indexes = indexes(table);
			assertEquals("RENAMED BRANCH REV_MAX", indexes.get(dbName(table) + "_RENAMED"));
			assertFalse(indexes.toString(), indexes.containsKey(dbName(table) + "_TEXT"));
		}
		assertComplete();
	}

	/** A migration drops the column with the index. */
	public void testDroppedColumn() throws Exception {
		start(model(item(ON, property("number", "Integer")), subtype()));
		Map<String, String> indexes = indexes(table());
		start(model(item(ON, property("number", "Integer"), property("text", "String", INDEX)), subtype()));
		create("first", "Item", Map.of("number", 1));
		create("sub", "Special", Map.of("number", 2));

		start(model(item(ON, property("number", "Integer")), subtype()),
			"<drop-column table=\"" + table() + "\" column=\"text\"/>");
		assertFalse(hasColumn(table(), "text"));
		assertEquals(indexes, indexes(table()));
		assertComplete();
	}

	/** The size of the values in an index is limited by the database. */
	public void testSizeLimit() throws Exception {
		start(model(item(ON, property("text", "String", size(100)))));
		create("first", "Item", Map.of("text", "x".repeat(100)));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Map<String, String> indexes = indexes(table());
		String schema = storedSchema();

		DBHelper.Config dialect = pool().getSQLDialect().getConfig();
		dialect.setMaxIndexSize(Long.valueOf(4 * 50 + 16));
		try {
			for (String processors : new String[] { null, "" }) {
				Throwable problem =
					tryStart(model(item(ON, property("text", "String", size(100), INDEX))), processors);
				assertNotNull(problem);
				assertContains(problem, type("Item") + "#text");
				assertContains(problem, "at most 50 characters");
				resetMigration();

				// The existing column is larger than required.
				problem = tryStart(model(item(ON, property("text", "String", size(50), INDEX))), processors);
				assertNotNull(problem);
				assertContains(problem, type("Item") + "#text");
				assertContains(problem, "with 100 characters");
				assertContains(problem, "migration is required");
				resetMigration();
			}
			assertEquals(schema, storedSchema());
			assertEquals(indexes, indexes(table()));
			assertEquals(before, state(rev));
		} finally {
			dialect.setMaxIndexSize(null);
		}
		start(model(item(ON, property("text", "String", size(50), INDEX))));
		assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
		assertComplete();
	}

	/** A migration makes the column small enough for its index. */
	public void testReducedSize() throws Exception {
		start(model(item(ON, property("text", "String", size(100)))));
		create("first", "Item", Map.of("text", "x".repeat(50)));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Map<String, String> indexes = indexes(table());

		DBHelper.Config dialect = pool().getSQLDialect().getConfig();
		dialect.setMaxIndexSize(Long.valueOf(4 * 50 + 16));
		try {
			start(model(item(ON, property("text", "String", size(50), INDEX))),
				"<alter-column table=\"" + table() + "\" column=\"text\" db_size=\"50\"/>");
			assertAdded(indexes, table(), "TEXT", TEXT_INDEX);
			assertEquals(before, state(rev));
			assertComplete();
		} finally {
			dialect.setMaxIndexSize(null);
		}
	}

	/** The index of a reference exists without the annotation. */
	public void testReference() throws Exception {
		String target = type("Target", otherTable(), "", "");
		start(model(target, item("", reference("ref", "Target", "", ON))));
		create("first", "Item", Map.of());
		Map<String, String> indexes = indexes(table());
		assertEquals("REF_ID BRANCH REV_MAX", indexes.get(dbName(table()) + "_REF"));
		String schema = storedSchema();
		start(model(target, item("", reference("ref", "Target", "", ON, INDEX))));
		assertEquals(indexes, indexes(table()));
		assertEquals(schema, storedSchema());
		assertComplete();
	}

	private String subtype() {
		return type("Special", subTable(_id), "",
			"<generalizations><generalization type=\"Item\"/></generalizations>");
	}

	private void assertAdded(Map<String, String> before, String table, String name, String columns)
			throws SQLException {
		Map<String, String> expected = new TreeMap<>(before);
		expected.put(dbName(table) + "_" + name, columns);
		assertEquals(expected, indexes(table));
	}

	/**
	 * The columns of the indexes of the given table in the database by the name of the index.
	 *
	 * <p>
	 * The generated number in the name of the primary key, which changes when H2 writes the table again,
	 * is omitted.
	 * </p>
	 */
	private Map<String, String> indexes(String table) throws SQLException {
		Map<String, String> result = new TreeMap<>();
		for (List<Object> row : sql("SELECT INDEX_NAME, COLUMN_NAME FROM INFORMATION_SCHEMA.INDEX_COLUMNS"
			+ " WHERE TABLE_NAME = '" + dbName(table) + "' ORDER BY INDEX_NAME, ORDINAL_POSITION")) {
			result.merge(((String) row.get(0)).replaceFirst("^(PRIMARY_KEY)_.*", "$1"), (String) row.get(1), (left, right) -> left + " " + right);
		}
		return result;
	}

	public static Test suite() {
		return suite(TestIndexAdaption.class);
	}

}
