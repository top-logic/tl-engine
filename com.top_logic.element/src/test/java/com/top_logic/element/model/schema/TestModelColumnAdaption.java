/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.schema.config.PrimitiveAttributeConfig;
import com.top_logic.element.meta.form.constraint.ColumnSizeCheck;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.KBSchemaUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.config.annotation.WithDBColumns;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of adapting the tables of a database with history to {@link ModelColumnAdaption changed
 * annotations} by restarting the application with another model.
 */
@SuppressWarnings("javadoc")
public class TestModelColumnAdaption extends AbstractColumnAdaptionTest {

	/** Creates objects with a history that contains all kinds of changes. */
	private void createHistory() {
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1, "flag", true, "day", DAY,
			"ratio", 0.5, "values", List.of(1L, 2L)));
		ObjectId empty = create("empty", "Item", Map.of(), "text", "number");
		ObjectId sub = create("sub", "Special", Map.of("text", "special", "number", 3));
		ObjectId deleted = create("deleted", "Item", Map.of("text", "gone", "number", 4));
		// A revision in which only this value changes.
		set(first, "text", "two");
		set(first, "number", 17);
		set(first, "text", null);
		set(first, "flag", false);
		set(empty, "text", "late");
		set(sub, "text", "special two");
		set(first, "text", "three");
		inTransaction(() -> object(deleted, Revision.CURRENT_REV).tDelete());
	}

	private String[] plainModel() {
		return new String[] { item("", properties()), special("") };
	}

	private String special(String... properties) {
		return type("Special", subTable(_id), "",
			"<generalizations><generalization type=\"Item\"/></generalizations>", properties);
	}

	private String[] annotatedModel() {
		return new String[] { item(ON, properties()), special("") };
	}

	public void testAdded() throws Exception {
		doTestAdded(null);
	}

	/** Another migration is pending. */
	public void testAddedWithMigration() throws Exception {
		doTestAdded("");
	}

	/** The pending migration replays the history. */
	public void testAddedWithReplay() throws Exception {
		doTestAdded(REPLAY);
	}

	private void doTestAdded(String processors) throws Exception {
		start(model(plainModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(List.of("day", "flag", "number", "ratio", "text", "values"), flexAttributes());

		start(model(annotatedModel()), processors);
		assertTrue(hasColumn(table(), "text"));
		assertTrue(hasColumn(subTable(_id), "text"));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
		assertEquals(before, state(rev));
	}

	public void testBranch() throws Exception {
		start(model(plainModel()));
		createHistory();
		ObjectId first = _objects.keySet().iterator().next();
		var branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision());
		ObjectId copy = new ObjectId("copy", first.table(), branch.getBranchId(), first.id());
		for (ObjectId id : List.copyOf(_objects.keySet())) {
			_objects.put(new ObjectId(id == first ? "copy" : "copy of " + id.name(), id.table(), branch.getBranchId(),
				id.id()), _objects.get(id));
		}
		set(copy, "text", "on branch");
		set(first, "text", "on trunk");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals("on branch", before.get("copy@current.text"));
		assertEquals("on trunk", before.get("first@current.text"));

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The row of the object does not start a new version when a value changes. */
	public void testSplit() throws Exception {
		start(model(plainModel()));
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1));
		set(first, "text", "two");
		set(first, "text", null);
		set(first, "number", 2);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String condition = " WHERE " + ref(BasicTypes.IDENTIFIER_DB_NAME) + "="
			+ ((LongID) first.id()).longValue();
		String table = dbTable(table());
		sql("DELETE FROM " + table + condition + " AND " + ref(BasicTypes.REV_MAX_DB_NAME) + "<>"
			+ Revision.CURRENT_REV);
		sql("UPDATE " + table + " SET " + ref(BasicTypes.REV_MIN_DB_NAME) + "=" + _firstRev + condition);
		sql("DELETE FROM " + ref("REVISION_XREF") + " WHERE " + ref("REV") + ">" + _firstRev + " AND "
			+ ref("TYPE") + "='" + table() + "'");

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertEquals(List.of(_firstRev, _firstRev + 1, _firstRev + 2, _firstRev + 3),
			sql("SELECT " + ref("REV") + " FROM " + ref("REVISION_XREF") + " WHERE " + ref("TYPE") + "='" + table()
				+ "' AND " + ref("REV") + "<=" + rev + " ORDER BY 1").stream().map(row -> row.get(0)).toList());
		assertComplete();
	}

	/** A former value is too long. */
	public void testTooLong() throws Exception {
		start(model(item("", property("text", "String"), property("other", "String"))));
		ObjectId first = create("first", "Item", Map.of("text", "x".repeat(30), "other", "y".repeat(12)));
		set(first, "text", "short");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		List<List<Object>> rows = dump(dbName(table()));
		List<List<Object>> flex = dump(AbstractFlexDataManager.FLEX_DATA_DB_NAME);

		String annotated = model(item(ON, property("text", "String", size(20)), property("other", "String", size(10))));
		for (String processors : new String[] { null, "" }) {
			Throwable problem = tryStart(annotated, processors);
			assertNotNull(problem);
			assertContains(problem, type("Item") + "#text");
			assertContains(problem, type("Item") + "#other");
			assertContains(problem, "30");
			assertEquals(schema, storedSchema());
			assertEquals(rows, dump(dbName(table())));
			assertEquals(flex, dump(AbstractFlexDataManager.FLEX_DATA_DB_NAME));
			assertEquals(before, state(rev));
			resetMigration();
		}
	}

	/** The data type changes together with the annotation. */
	public void testIncompatibleValue() throws Exception {
		start(model(item("", property("value", "String"))));
		create("first", "Item", Map.of("value", "text"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Throwable problem = tryStart(model(item(ON, property("value", "Integer"))), null);
		assertNotNull(problem);
		assertContains(problem, type("Item") + "#value");
		assertEquals(before, state(rev));
	}

	/** Tables are changed, a part of the values is moved, but the schema is not stored. */
	public void testInterrupted() throws Exception {
		start(model(plainModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		String flexTable = ref(AbstractFlexDataManager.FLEX_DATA_DB_NAME);
		sql("CREATE TABLE FLEX_COPY AS SELECT * FROM " + flexTable + " WHERE "
			+ ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + " IN ('text', 'number') AND "
			+ ref(AbstractFlexDataManager.TYPE_DBNAME) + " IN ('" + table() + "', '" + subTable(_id) + "')");
		try {
			start(model(annotatedModel()));
			sql("INSERT INTO " + flexTable + " SELECT * FROM FLEX_COPY WHERE "
				+ ref(AbstractFlexDataManager.ATTRIBUTE_DBNAME) + "='text'");
			sql("UPDATE " + dbTable(table()) + " SET " + column(table(), "text") + "=NULL");
			sql("ALTER TABLE " + dbTable(table()) + " DROP COLUMN " + column(table(), "ratio"));
			sql("ALTER TABLE " + dbTable(subTable(_id)) + " DROP COLUMN " + column(table(), "text"));
		} finally {
			sql("DROP TABLE FLEX_COPY");
		}
		before.keySet().removeIf(key -> key.endsWith(".ratio"));
		_objects.replaceAll((id, properties) -> properties.stream().filter(name -> !name.equals("ratio")).toList());
		storeSchema(schema);

		start(model(annotatedModel()));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	public void testSizes() throws Exception {
		start(model(item(ON, property("text", "String", size(20)))));
		ObjectId first = create("first", "Item", Map.of("text", "x".repeat(20)));
		assertEquals(20, columnSize("text"));

		start(model(item(ON, property("text", "String", size(50)))));
		assertEquals(50, columnSize("text"));
		set(first, "text", "x".repeat(50));
		assertComplete();

		start(model(item(ON, property("text", "String", size(10)))));
		assertEquals(50, columnSize("text"));
		assertEquals("x".repeat(50), object(first, Revision.CURRENT_REV).tValueByName("text"));
		assertComplete();

		// Also without the annotation.
		start(model(item("", property("text", "String", size(80)))));
		assertEquals(80, columnSize("text"));
		TLClass type = (TLClass) TLModelUtil.findType(type("Item"));
		assertEquals(80, ColumnSizeCheck.getMaxLength(type, type.getPart("text")));
		set(first, "text", "x".repeat(80));
		assertComplete();
	}

	private int columnSize(String attribute) {
		return (int) ((MOClass) kb().getMORepository().getTypeOrNull(table())).getAttribute(attribute)
			.getDbMapping()[0].getSQLSize();
	}

	public void testAnnotationRemoved() throws Exception {
		doTestRemoved(null);
	}

	public void testAnnotationRemovedWithMigration() throws Exception {
		doTestRemoved("");
	}

	private void doTestRemoved(String processors) throws Exception {
		start(model(annotatedModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(plainModel()), processors);
		assertTrue(hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		set(_objects.keySet().iterator().next(), "text", "written");
		assertEquals("written", object(_objects.keySet().iterator().next(), Revision.CURRENT_REV).tValueByName("text"));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The name of the column is added, changed, and removed. */
	public void testName() throws Exception {
		start(model(annotatedModel()));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String[] annotations = { column("TEXT_COLUMN"), column("other"), column("text"), "", column("again"), null };
		String[] columns = { "TEXT_COLUMN", "other", "text", "text", "again", "text" };
		for (int n = 0; n < columns.length; n++) {
			start(annotations[n] == null ? model(plainModel())
				: model(item(ON, properties(annotations[n])), special("")), n % 2 == 0 ? null : "");
			assertTrue(hasColumn(table(), columns[n]));
			assertTrue(hasColumn(subTable(_id), columns[n]));
			assertEquals("text".equals(columns[n]), hasColumn(table(), "text"));
			assertEquals(before, state(rev));
			assertEquals(List.of(), flexAttributes());
			assertComplete();
		}
	}

	/** The column is used by the properties of two types. */
	public void testNameOfSharedColumn() throws Exception {
		String second = type("Second", table(), ON, "", property("text", "String"));
		start(model(item(ON, property("text", "String")), second));
		create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("text", "two"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		Throwable problem = tryStart(model(item(ON, property("text", "String", column("other"))), second), null);
		assertNotNull(problem);
		assertContains(problem, type("Item") + "#text");
		assertContains(problem, type("Second") + "#text");
		assertEquals(before, state(rev));

		// Renaming both is possible.
		start(model(item(ON, property("text", "String", column("other"))),
			type("Second", table(), ON, "", property("text", "String", column("other")))));
		assertEquals(before, state(rev));
		assertComplete();
	}

	/** Values are assigned to a column that exists already. */
	public void testNameOfExistingColumn() throws Exception {
		String second = type("Second", table(), "", "", property("title", "String", column("other")));
		start(model(item("", property("text", "String")), second));
		create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("title", "two"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(List.of("text"), flexAttributes());

		start(model(item("", property("text", "String", column("other"))), second));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	public void testTypeChange() throws Exception {
		start(model(item(ON, property("value", "Integer"))));
		create("first", "Item", Map.of("value", 1));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		for (String annotation : new String[] { ON, "" }) {
			Throwable problem = tryStart(model(item(annotation, property("value", "String"))), null);
			assertNotNull(problem);
			assertContains(problem, type("Item") + "#value");
			assertContains(problem, "migration is required");
			assertEquals(before, state(rev));
		}
	}

	/** Properties of the same name have different columns in the same table. */
	public void testSameName() throws Exception {
		start(model(item("", property("value", "String")),
			type("Second", table(), "", "", property("value", "Integer")),
			type("Third", table(), "", "", property("value", "String"))));
		ObjectId first = create("first", "Item", Map.of("value", "one"));
		ObjectId second = create("second", "Second", Map.of("value", 2));
		create("third", "Third", Map.of("value", "three"));
		set(first, "value", "changed");
		set(second, "value", 3);
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item("", property("value", "String", column("stringValue"))),
			type("Second", table(), "", "", property("value", "Integer", column("intValue"))),
			type("Third", table(), "", "", property("value", "String"))));
		assertEquals(before, state(rev));
		assertEquals(List.of("value"), flexAttributes());
		assertTrue(hasColumn(table(), "stringValue"));
		assertTrue(hasColumn(table(), "intValue"));
		assertFalse(hasColumn(table(), "value"));
		assertComplete();
	}

	/** Objects of a type that exists only in the database. */
	public void testTypeInDatabase() throws Exception {
		start(model(item("", property("text", "String"))));
		inTransaction(() -> {
			TLClass item = (TLClass) TLModelUtil.findType(type("Item"));
			TLClass local = TLModelUtil.addClass(item.getModule(), "Local");
			local.getGeneralizations().add(item);
		});
		create("local", "Local", Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		start(model(item("", property("text", "String", column("other")))));
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
	}

	/** A property is renamed by a migration. */
	public void testRenamedProperty() throws Exception {
		for (String annotation : new String[] { ON, "" }) {
			String suffix = annotation.isEmpty() ? "Flex" : "Column";
			String unrelated = type("Second", table(), "", "", property("other" + suffix, "String"));
			start(model(item(annotation, property("text" + suffix, "String")), special(""), unrelated));
			ObjectId first = create("first" + suffix, "Item", Map.of("text" + suffix, "one"));
			ObjectId sub = create("sub" + suffix, "Special", Map.of("text" + suffix, "sub"));
			set(first, "text" + suffix, "two");
			long rev = lastRevision();
			Map<ObjectId, List<String>> objects = new LinkedHashMap<>(_objects);
			_objects.keySet().retainAll(List.of(first, sub));
			Map<String, Object> before = state(rev);

			String name = type("Item") + "#";
			start(model(item(annotation, property("renamed" + suffix, "String")), special(""), unrelated),
				"<update-property name=\"" + name + "text" + suffix + "\" new-name=\"" + name + "renamed" + suffix
					+ "\"/>");
			assertEquals(before, state(rev, Map.of("text" + suffix, "renamed" + suffix)));
			assertEquals(!annotation.isEmpty(), hasColumn(table(), "renamed" + suffix));
			assertFalse(hasColumn(table(), "text" + suffix));
			assertEquals(annotation.isEmpty() ? List.of("renamed" + suffix) : List.of(), flexAttributes());
			assertComplete();
			_objects.clear();
			_objects.putAll(objects);
		}
	}

	/** Dynamic values of unrelated types keep the name of their property. */
	public void testRenamedPropertyOfOneType() throws Exception {
		String second = type("Second", table(), "", "", property("text", "String"));
		start(model(item("", property("text", "String")), second));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		ObjectId other = create("second", "Second", Map.of("text", "two"));
		start(model(item("", property("renamed", "String")), second), rename("text", "renamed"));
		assertEquals("one", object(first, Revision.CURRENT_REV).tValueByName("renamed"));
		assertEquals("two", object(other, Revision.CURRENT_REV).tValueByName("text"));
	}

	/** Only one of two properties that share a column is renamed. */
	public void testRenamedPropertyWithSharedColumn() throws Exception {
		String second = type("Second", table(), ON, "", property("text", "String"));
		start(model(item(ON, property("text", "String")), second));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		create("second", "Second", Map.of("text", "two"));
		set(first, "text", "three");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(item(ON, property("renamed", "String")), second), rename("text", "renamed"));
		Map<String, Object> after = state(rev, id -> id.equals(first) ? Map.of("text", "renamed") : Map.of());
		assertEquals(before, after);
		assertTrue(hasColumn(table(), "text"));
		assertTrue(hasColumn(table(), "renamed"));
		assertEquals(List.of(), flexAttributes());
		assertComplete();
	}

	/** The name of the column changes with the annotations of a migration. */
	public void testAnnotationsOfMigration() throws Exception {
		start(model(item(ON, property("text", "String", column("first")))));
		ObjectId item = create("first", "Item", Map.of("text", "one"));
		set(item, "text", "two");
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String name = "name=\"" + type("Item") + "#text\"";
		String[] processors = {
			"<add-annotations " + name + "><annotations>" + column("second") + "</annotations></add-annotations>",
			"<update-annotations " + name + "><annotations>" + column("third") + "</annotations></update-annotations>",
			"<remove-annotations " + name + "><annotations><annotation class=\"" + WithDBColumns.class.getName()
				+ "\"/></annotations></remove-annotations>" };
		String[] columns = { "second", "third", "text" };
		for (int n = 0; n < columns.length; n++) {
			start(model(item(ON, n == 2 ? property("text", "String") : property("text", "String", column(columns[n])))),
				processors[n]);
			assertTrue(hasColumn(table(), columns[n]));
			assertFalse(hasColumn(table(), n == 0 ? "first" : columns[n - 1]));
			assertEquals(before, state(rev));
			assertComplete();
		}
	}

	/** A property is replaced by another one of the same type. */
	public void testUndeclaredRename() throws Exception {
		start(model(item("", property("text", "String"), property("number", "Integer"))));
		CollectingLogListener listener = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			start(model(item("", property("renamed", "String"), property("number", "Integer"))));
		} finally {
			listener.deactivate();
		}
		List<String> hints = listener.getLogEntries().stream().map(LogEntry::getMessage)
			.filter(message -> message.contains("<update-property")).toList();
		assertEquals(hints.toString(), 1, hints.size());
		assertTrue(hints.get(0), hints.get(0).contains(type("Item") + "#text"));
		assertTrue(hints.get(0), hints.get(0).contains("new-name=\"" + type("Item") + "#renamed\""));
	}

	private String rename(String oldName, String newName) {
		return "<update-property name=\"" + type("Item") + "#" + oldName + "\" new-name=\"" + type("Item") + "#"
			+ newName + "\"/>";
	}

	/** A table whose primary key was lost gets it back at the next start. */
	public void testMissingPrimaryKey() throws Exception {
		String table = dbName(SecurityStorage.SECURITY_STORAGE_OBJECT_NAME);
		sql("ALTER TABLE " + ref(table) + " DROP PRIMARY KEY");
		BufferingProtocol log = new BufferingProtocol();
		KBSchemaUtil.checkTables(log, kb());
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());

		start(EMPTY_MODEL);
		assertTables();
	}

	/** The declaration of a column is not a request of the model. */
	public void testDeclaredColumn() throws Exception {
		start(model(item("", property("text", "String"))));
		create("first", "Item", Map.of("text", "one"));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		PrimitiveAttributeConfig declared = TypedConfiguration.newConfigItem(PrimitiveAttributeConfig.class);
		declared.setAttributeName("text");
		declared.setValueType(MOPrimitive.STRING);
		declared.setDBSize(100);
		_declaredColumns.put(table(), List.of(declared));
		start(model(item("", property("text", "String"))));
		assertFalse(hasColumn(table(), "text"));
		assertEquals(schema, storedSchema());
		assertEquals(before, state(rev));
	}

	public static Test suite() {
		return suite(TestModelColumnAdaption.class);
	}

}
