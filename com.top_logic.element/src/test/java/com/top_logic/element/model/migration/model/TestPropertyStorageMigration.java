/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.element.model.schema.AbstractColumnAdaptionTest;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;

/**
 * Test of the values of a property that is {@link UpdateTLPropertyProcessor renamed or moved} or
 * {@link DeleteTLPropertyProcessor deleted} by a migration, see {@link PropertyStorageMigration}.
 */
@SuppressWarnings("javadoc")
public class TestPropertyStorageMigration extends AbstractColumnAdaptionTest {

	private static final String SUB = "Special";

	/** With an explicit storage attribute, the renamed property still reads the same values. */
	public void testRenameWithStorageAttribute() throws Exception {
		for (String annotation : new String[] { "", ON }) {
			String suffix = annotation.isEmpty() ? "Flex" : "Column";
			String storage = storageAttribute("a" + suffix);
			start(model(item(annotation, property("a" + suffix, "String", storage))));
			ObjectId item = create("first", "Item", Map.of("a" + suffix, "one"));
			set(item, "a" + suffix, "two");
			long rev = lastRevision();
			Map<String, Object> before = state(rev);

			start(model(item(annotation, property("b" + suffix, "String", storage))),
				rename("a" + suffix, "b" + suffix));
			assertEquals(before, state(rev, Map.of("a" + suffix, "b" + suffix)));
			assertEquals(annotation.isEmpty() ? List.of("aFlex") : List.of(), flexAttributes());
			assertComplete();
			inTransaction(() -> object(item, Revision.CURRENT_REV).tDelete());
			_objects.clear();
			sql("DELETE FROM " + ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE "
				+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " = '" + table() + "'");
		}
	}

	/** The name of a deleted property is available for another one. */
	public void testDeleteAndRename() throws Exception {
		for (String annotation : new String[] { "", ON }) {
			String suffix = annotation.isEmpty() ? "Flex" : "Column";
			String a = "a" + suffix;
			String b = "b" + suffix;
			String unrelated = type("Second", table(), annotation, "", property(a, "String"));
			start(model(item(annotation, property(a, "String"), property(b, "String")), special(), unrelated));
			ObjectId first = create("first" + suffix, "Item", Map.of(a, "a1", b, "b1"));
			create("sub" + suffix, SUB, Map.of(a, "a2", b, "b2"));
			ObjectId other = create("other" + suffix, "Second", Map.of(a, "other"));
			set(first, a, "a3");
			set(first, b, "b3");
			set(other, a, "other2");
			long rev = lastRevision();
			Map<String, Object> before = state(rev);

			start(model(item(annotation, property(a, "String")), special(), unrelated), delete(a) + rename(b, a));
			Map<String, Object> after = state(rev, id -> id.name().startsWith("other") ? Map.of() : Map.of(b, a, a, a));
			before.forEach((key, value) -> {
				boolean deleted = key.endsWith("." + a) && !key.startsWith("other");
				assertEquals(key, deleted ? before.get(key.substring(0, key.length() - a.length()) + b) : value,
					after.get(key));
			});
			assertComplete();
			for (ObjectId id : List.copyOf(_objects.keySet())) {
				inTransaction(() -> object(id, Revision.CURRENT_REV).tDelete());
			}
			_objects.clear();
		}
	}

	/** A derived column without other property is dropped. */
	public void testDeleteWithColumn() throws Exception {
		start(model(item(ON, property("text", "String"), property("number", "Integer")), special()));
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1), "number");
		create("sub", SUB, Map.of("text", "two", "number", 2), "number");
		set(first, "text", "three");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(ON, property("number", "Integer")), special()), delete("text"));
		assertFalse(hasColumn(table(), "text"));
		assertFalse(hasColumn(subTable(_id), "text"));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** Only the values of the deleted property are cleared in a column with another property. */
	public void testDeleteWithSharedColumn() throws Exception {
		String second = type("Second", table(), ON, "", property("text", "String"));
		start(model(item(ON, property("text", "String")), second));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		ObjectId other = create("second", "Second", Map.of("text", "two"));
		set(first, "text", "three");
		set(other, "text", "four");
		_objects.put(first, List.of());
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(ON), second), delete("text"));
		assertTrue(hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		assertEquals(List.of(List.of("four"), List.of("two")), sql("SELECT DISTINCT " + column(table(), "text")
			+ " FROM " + dbTable(table()) + " WHERE " + column(table(), "text") + " IS NOT NULL ORDER BY 1"));
		assertComplete();
	}

	/** Another property with the same storage attribute keeps the values. */
	public void testDeleteWithSharedStorageAttribute() throws Exception {
		String other = property("other", "String", storageAttribute("text"));
		start(model(item("", property("text", "String"), other)));
		create("first", "Item", Map.of("text", "one"), "other");
		Map<String, Object> before = currentState();
		start(model(item("", other)), delete("text"));
		assertEquals(before, currentState());
	}

	public void testDeleteOverride() throws Exception {
		start(model(item("", property("text", "String")), special("<property name=\"text\" override=\"true\""
			+ " type=\"tl.core:String\"><annotations>" + size(100) + "</annotations></property>")));
		create("sub", SUB, Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		start(model(item("", property("text", "String")), special()),
			"<delete-property name=\"" + type(SUB) + "#text\"/>");
		assertEquals(before, state(rev));
	}

	public void testDeleteBinary() throws Exception {
		start(model(item("", property("data", "Binary"))));
		create("first", "Item", Map.of("data", BinaryDataFactory.createBinaryData(new byte[] { 1, 2 })));
		assertEquals(1, binaryValues());
		start(model(item("")), delete("data"));
		assertEquals(0, binaryValues());
	}

	private int binaryValues() throws SQLException {
		return sql("SELECT " + ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " FROM "
			+ ref(AbstractFlexDataManager.FLEX_BINARY_DATA_DB_NAME) + " WHERE "
			+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " = '" + table() + "'").size();
	}

	/** All objects still have the property. */
	public void testMoveToGeneralization() throws Exception {
		for (String annotation : new String[] { "", ON }) {
			String suffix = annotation.isEmpty() ? "Flex" : "Column";
			String text = "text" + suffix;
			String renamed = "renamed" + suffix;
			start(model(item(annotation), special(property(text, "String"))));
			ObjectId sub = create("sub" + suffix, SUB, Map.of(text, "one"));
			set(sub, text, "two");
			long rev = lastRevision();
			Map<String, Object> before = state(rev);
			start(model(item(annotation, property(renamed, "String")), special()),
				move(SUB + "#" + text, "Item#" + renamed));
			assertEquals(before, state(rev, Map.of(text, renamed)));
			assertComplete();
			inTransaction(() -> object(sub, Revision.CURRENT_REV).tDelete());
			_objects.clear();
		}
	}

	/** Only the instances of the specialization keep their values. */
	public void testMoveToSpecialization() throws Exception {
		for (String annotation : new String[] { "", ON }) {
			for (String renamed : new String[] { "text", "renamed" }) {
				String suffix = (annotation.isEmpty() ? "Flex" : "Column") + renamed;
				String text = "text" + suffix;
				String newName = renamed + suffix;
				start(model(item(annotation, property(text, "String")), special()));
				ObjectId first = create("first" + suffix, "Item", Map.of(text, "gone"));
				set(first, text, "gone2");
				ObjectId sub = create("sub" + suffix, SUB, Map.of(text, "one"));
				set(sub, text, "two");
				_objects.put(first, List.of());
				long rev = lastRevision();
				Map<String, Object> before = state(rev);
				start(model(item(annotation), special(property(newName, "String"))),
					move("Item#" + text, SUB + "#" + newName));
				assertEquals(before, state(rev, Map.of(text, newName)));
				assertEquals(annotation.isEmpty() ? List.of(newName) : List.of(), flexAttributes());
				if (hasColumn(table(), text)) {
					assertEquals(List.of(), sql("SELECT " + column(table(), text) + " FROM " + dbTable(table())
						+ " WHERE " + column(table(), text) + " IS NOT NULL"));
				}
				assertComplete();
				inTransaction(() -> object(first, Revision.CURRENT_REV).tDelete());
				inTransaction(() -> object(sub, Revision.CURRENT_REV).tDelete());
				_objects.clear();
				sql("DELETE FROM " + ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME) + " WHERE "
					+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " = '" + subTable(_id) + "'");
			}
		}
	}

	private String special(String... properties) {
		return type(SUB, subTable(_id), "", "<generalizations><generalization type=\"Item\"/></generalizations>",
			properties);
	}

	private static String storageAttribute(String name) {
		return "<storage-algorithm><primitive-storage storage-attribute=\"" + name + "\"/></storage-algorithm>";
	}

	private String delete(String name) {
		return "<delete-property name=\"" + type("Item") + "#" + name + "\"/>";
	}

	private String rename(String oldName, String newName) {
		return move("Item#" + oldName, "Item#" + newName);
	}

	private String move(String oldName, String newName) {
		return "<update-property name=\"" + type(oldName) + "\" new-name=\"" + type(newName) + "\"/>";
	}

	public static Test suite() {
		return suite(TestPropertyStorageMigration.class);
	}

}
