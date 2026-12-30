/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import junit.framework.Test;

import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.element.meta.kbbased.storage.LinkStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.DBKnowledgeAssociation;
import com.top_logic.knowledge.service.db2.RevisionXref;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of moving the values of references with history from link tables to columns by restarting the
 * application with another model.
 */
@SuppressWarnings("javadoc")
public class TestReferenceColumnAdaption extends AbstractColumnAdaptionTest {

	private static final String[] LINK_TABLES = { "hasWrapperAttValue", "hasStructureChild",
		"hasWrapperDeleteReferer", "hasWrapperVeto", "hasHistoricValue", "hasMixedValue" };

	private static final String XREF = RevisionXref.REVISION_XREF_TYPE_NAME;

	private static final String SINGLE = "";

	private static final String HISTORIC = "history-type=\"historic\"";

	private static final String COMPOSITE = "composite=\"true\"";

	private static final String SET = "composite=\"true\" multiple=\"true\"";

	private static final String LIST = "composite=\"true\" multiple=\"true\" ordered=\"true\"";

	private static final String GENERALIZES_ANY =
		"<generalizations><generalization type=\"Any\"/></generalizations>";

	private static final String[] ITEM_PROPERTIES = { "mono", "poly", "historic", "one", "many", "list" };

	private static String any() {
		return "<interface name=\"Any\"/>";
	}

	/** An item with references of all kinds. */
	private String items(String annotation) {
		return itemWith(
			reference("mono", "Part", SINGLE, annotation),
			reference("poly", "Any", SINGLE, annotation),
			reference("historic", "Part", HISTORIC, annotation),
			reference("one", "Part", COMPOSITE, annotation),
			reference("many", "Part", SET, annotation),
			reference("list", "Part", LIST, annotation));
	}

	private String itemWith(String... references) {
		return type("Item", table(), "", GENERALIZES_ANY, references);
	}

	private String special() {
		return type("Special", subTable(_id), "",
			"<generalizations><generalization type=\"Item\"/></generalizations>");
	}

	private String part() {
		return type("Part", otherTable(), "", GENERALIZES_ANY, property("name", "String"));
	}

	private String[] types(String annotation) {
		return new String[] { any(), items(annotation), special(), part() };
	}

	private String[] typesWith(String... references) {
		return new String[] { any(), itemWith(references), special(), part() };
	}

	private ObjectId part(String name) {
		return create(name, "Part", Map.of("name", name), "name", CONTAINER);
	}

	private static TLObject current(ObjectId id) {
		return object(id, Revision.CURRENT_REV);
	}

	private static List<TLObject> objects(ObjectId... ids) {
		List<TLObject> result = new ArrayList<>();
		for (ObjectId id : ids) {
			result.add(current(id));
		}
		return result;
	}

	private static void delete(ObjectId id) {
		inTransaction(() -> current(id).tDelete());
	}

	/** Creates objects with a history that contains all kinds of changes. */
	private List<ObjectId> createHistory() {
		ObjectId first = create("first", "Item", Map.of(), ITEM_PROPERTIES);
		ObjectId second = create("second", "Item", Map.of(), ITEM_PROPERTIES);
		ObjectId special = create("special", "Special", Map.of(), ITEM_PROPERTIES);
		List<ObjectId> parts = new ArrayList<>();
		for (int n = 0; n < 9; n++) {
			parts.add(part("part" + n));
		}

		set(first, "mono", current(parts.get(0)));
		set(first, "mono", current(parts.get(1)));
		set(special, "mono", current(parts.get(1)));
		set(first, "poly", current(second));
		set(first, "poly", current(parts.get(0)));
		set(first, "poly", current(special));
		inTransaction(() -> {
			Revision revision = HistoryUtils.getLastRevision();
			current(first).tUpdateByName("historic",
				WrapperHistoryUtils.getWrapper(revision, current(parts.get(0))));
		});
		set(parts.get(0), "name", "changed");

		set(first, "one", current(parts.get(2)));
		set(second, "many", objects(parts.get(3), parts.get(4)));
		// Moves a part to another container, and another reference.
		inTransaction(() -> {
			current(second).tUpdateByName("many", objects(parts.get(4)));
			current(special).tUpdateByName("many", objects(parts.get(3)));
		});
		inTransaction(() -> {
			current(special).tUpdateByName("many", List.of());
			current(special).tUpdateByName("one", current(parts.get(3)));
		});
		set(parts.get(3), "name", "moved");

		set(first, "list", objects(parts.get(5), parts.get(6), parts.get(7)));
		set(first, "list", objects(parts.get(7), parts.get(5), parts.get(6)));
		set(first, "list", objects(parts.get(7), parts.get(6)));

		// Deletes a target.
		delete(parts.get(1));
		// Deletes a container with its parts.
		delete(second);
		ArrayList<ObjectId> result = new ArrayList<>(List.of(first, special));
		result.addAll(parts);
		return result;
	}

	/** Asserts that the references can be changed after the move. */
	private void assertUsable(List<ObjectId> objects) {
		ObjectId first = objects.get(0);
		ObjectId special = objects.get(1);
		ObjectId target = objects.get(2);
		ObjectId part = objects.get(10);
		set(first, "mono", current(target));
		set(first, "poly", current(target));
		set(special, "list", objects(part));
		assertEquals(current(special), current(part).tContainer());
		inTransaction(() -> {
			current(special).tUpdateByName("list", List.of());
			current(first).tUpdateByName("many", objects(part));
		});
		assertEquals(current(first), current(part).tContainer());
		assertEquals("many", current(part).tContainerReference().getName());
		assertEquals(Set.of(current(part)), Set.copyOf((Collection<?>) current(first).tValueByName("many")));
		set(first, "many", List.of());
		set(first, "mono", null);
		set(first, "poly", null);
	}

	/** The number of links of the objects of this test. */
	private int links() throws SQLException {
		int result = 0;
		for (String table : LINK_TABLES) {
			result += links(table);
		}
		return result;
	}

	private int links(String linkTable) throws SQLException {
		return ((Number) sql("SELECT COUNT(*) FROM " + dbTable(linkTable) + ownLinks(linkTable)).get(0).get(0))
			.intValue();
	}

	private String ownLinks(String linkTable) {
		return " WHERE " + part(linkTable, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME, ReferencePart.type) + " IN ('"
			+ table() + "', '" + subTable(_id) + "', '" + otherTable() + "')";
	}

	private static String part(String table, String reference, ReferencePart part) {
		return ref(((MOReference) ((MOClass) kb().getMORepository().getTypeOrNull(table)).getAttribute(reference))
			.getColumn(part).getDBName());
	}

	/** The revisions with a new version of an object that are not recorded as change of the table. */
	private Map<String, List<List<Object>>> missingXRef() throws SQLException {
		Map<String, List<List<Object>>> result = new TreeMap<>();
		for (String table : List.of(table(), subTable(_id), otherTable())) {
			result.put(table, sql("SELECT DISTINCT o." + ref(BasicTypes.REV_MIN_DB_NAME) + ", o."
				+ ref(BasicTypes.BRANCH_DB_NAME) + " FROM " + dbTable(table) + " o WHERE NOT EXISTS (SELECT 1 FROM "
				+ dbTable(XREF) + " x WHERE x." + column(XREF, RevisionXref.XREF_TYPE_ATTRIBUTE) + "='" + table
				+ "' AND x." + column(XREF, RevisionXref.XREF_REV_ATTRIBUTE) + "=o."
				+ ref(BasicTypes.REV_MIN_DB_NAME) + " AND x." + column(XREF, RevisionXref.XREF_BRANCH_ATTRIBUTE)
				+ "=o." + ref(BasicTypes.BRANCH_DB_NAME) + ")"));
		}
		return result;
	}

	private void assertXRef() throws SQLException {
		for (List<List<Object>> missing : missingXRef().values()) {
			assertEquals(List.of(), missing);
		}
	}

	private void assertStored() throws Exception {
		assertXRef();
		assertMoved();
	}

	private void assertMoved() throws Exception {
		assertEquals(0, links());
		List<List<Object>> parts = dump(dbName(otherTable()));
		assertComplete();
		assertEquals(parts, dump(dbName(otherTable())));
	}

	public void testMove() throws Exception {
		doTestMove(null);
	}

	public void testMoveWithMigration() throws Exception {
		doTestMove("");
	}

	public void testMoveWithReplay() throws Exception {
		doTestMove(REPLAY);
	}

	private void doTestMove(String processors) throws Exception {
		start(model(types("")));
		List<ObjectId> objects = createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertTrue(links() > 0);

		start(model(types(ON)), processors);
		assertState(before, state(rev));
		assertStored();
		assertUsable(objects);
		assertState(withoutCurrent(before), withoutCurrent(state(rev)));
		assertEquals(0, links());
	}

	private static Map<String, Object> withoutCurrent(Map<String, Object> state) {
		Map<String, Object> result = new LinkedHashMap<>(state);
		result.keySet().removeIf(key -> key.contains("@current"));
		return result;
	}

	public void testBranch() throws Exception {
		start(model(types("")));
		List<ObjectId> objects = createHistory();
		var branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision());
		List<ObjectId> copies = new ArrayList<>();
		for (ObjectId id : List.copyOf(_objects.keySet())) {
			ObjectId copy = new ObjectId("copy of " + id.name(), id.table(), branch.getBranchId(), id.id());
			_objects.put(copy, _objects.get(id));
			if (objects.contains(id)) {
				copies.add(copy);
			}
		}
		// The objects are ordered by their creation: first, special, parts.
		ObjectId first = copies.get(0);
		ObjectId special = copies.get(1);
		ObjectId unused = copies.get(10);
		var trunk = HistoryUtils.setContextBranch(branch);
		try {
			set(first, "mono", current(unused));
			set(special, "list", objects(unused));
			set(first, "list", objects(copies.get(8), copies.get(9)));
		} finally {
			HistoryUtils.setContextBranch(trunk);
		}
		set(objects.get(0), "many", objects(objects.get(10)));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		// The creation of a branch is not recorded.
		Map<String, List<List<Object>>> missing = missingXRef();
		start(model(types(ON)));
		assertState(before, state(rev));
		assertEquals(missing, missingXRef());
		assertMoved();
	}

	/** The columns are created and a part of the links is moved, but the schema is not stored. */
	public void testInterrupted() throws Exception {
		start(model(types("")));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		sql("CREATE TABLE SINGLE_COPY AS SELECT * FROM " + dbTable("hasWrapperAttValue")
			+ ownLinks("hasWrapperAttValue"));
		assertFalse(sql("SELECT * FROM SINGLE_COPY").isEmpty());
		try {
			start(model(types(ON)));
			for (String table : List.of(table(), subTable(_id))) {
				// The move of the references to current objects is repeated.
				for (String name : List.of("mono", "poly")) {
					sql("UPDATE " + dbTable(table) + " SET " + part(table, name, ReferencePart.name) + "=0");
				}
			}
			sql("UPDATE " + dbTable(table()) + " SET " + part(table(), "poly", ReferencePart.type) + "=NULL");
			sql("UPDATE " + dbTable(subTable(_id)) + " SET " + part(subTable(_id), "poly", ReferencePart.type)
				+ "=NULL");
			sql("INSERT INTO " + dbTable("hasWrapperAttValue") + " SELECT * FROM SINGLE_COPY");
		} finally {
			sql("DROP TABLE SINGLE_COPY");
		}
		storeSchema(schema);

		start(model(types(ON)));
		assertState(before, state(rev));
		assertStored();
	}

	/** A part of the links of compositions is moved, but the schema is not stored. */
	public void testInterruptedCompositions() throws Exception {
		start(model(types("")));
		List<ObjectId> objects = createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		// The parts with other containers and other positions in history.
		String remaining = "(" + objects.get(5).id().toExternalForm() + ", " + objects.get(9).id().toExternalForm()
			+ ")";
		String links = "hasStructureChild";
		sql("CREATE TABLE LINK_COPY AS SELECT * FROM " + dbTable(links) + ownLinks(links) + " AND "
			+ part(links, DBKnowledgeAssociation.REFERENCE_DEST_NAME, ReferencePart.name) + " IN " + remaining);
		int remainingLinks = sql("SELECT * FROM LINK_COPY").size();
		assertTrue("Several versions of links: " + remainingLinks, remainingLinks > 4);
		assertTrue(remainingLinks < links(links));
		try {
			start(model(types(ON)));
			String parts = otherTable();
			sql("UPDATE " + dbTable(parts) + " SET "
				+ part(parts, InlineReferenceDerivation.CONTAINER, ReferencePart.type) + "=NULL, "
				+ part(parts, InlineReferenceDerivation.CONTAINER, ReferencePart.name) + "=0, "
				+ part(parts, InlineReferenceDerivation.CONTAINER_REFERENCE, ReferencePart.name) + "=0, "
				+ column(parts, InlineReferenceDerivation.CONTAINER_ORDER) + "=NULL WHERE "
				+ ref(BasicTypes.IDENTIFIER_DB_NAME) + " IN " + remaining);
			sql("INSERT INTO " + dbTable(links) + " SELECT * FROM LINK_COPY");
		} finally {
			sql("DROP TABLE LINK_COPY");
		}
		assertEquals(remainingLinks, links());
		storeSchema(schema);

		start(model(types(ON)));
		assertState(before, state(rev));
		assertStored();
	}

	/** The columns are created, but no link is moved. */
	public void testInterruptedBeforeMove() throws Exception {
		start(model(types("")));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		int links = links();
		List<String> tables = new ArrayList<>();
		for (String table : List.of(table(), subTable(_id), otherTable(), XREF)) {
			tables.add(dbName(table));
		}
		for (String table : LINK_TABLES) {
			tables.add(dbName(table));
		}
		for (String table : tables) {
			sql("CREATE TABLE " + ref("COPY_" + table) + " AS SELECT * FROM " + ref(table));
		}
		try {
			start(model(types(ON)));
			assertEquals(0, links());
			for (String table : tables) {
				restore(table);
			}
			// The creation of a mandatory column consists of several steps.
			String column = part(table(), "mono", ReferencePart.name);
			sql("ALTER TABLE " + dbTable(table()) + " ALTER COLUMN " + column + " DROP NOT NULL");
			sql("UPDATE " + dbTable(table()) + " SET " + column + "=NULL");
		} finally {
			for (String table : tables) {
				sql("DROP TABLE " + ref("COPY_" + table));
			}
		}
		assertEquals(links, links());
		storeSchema(schema);

		start(model(types(ON)));
		assertState(before, state(rev));
		assertStored();
	}

	/** Restores the rows of a table, additional columns are empty. */
	private void restore(String table) throws SQLException {
		List<String> columns = new ArrayList<>();
		List<String> values = new ArrayList<>();
		for (List<Object> column : sql("SELECT c.COLUMN_NAME, c.IS_NULLABLE, o.COLUMN_NAME"
			+ " FROM INFORMATION_SCHEMA.COLUMNS c LEFT JOIN INFORMATION_SCHEMA.COLUMNS o"
			+ " ON o.TABLE_NAME='COPY_" + table + "' AND o.COLUMN_NAME=c.COLUMN_NAME WHERE c.TABLE_NAME='" + table
			+ "'")) {
			String name = ref((String) column.get(0));
			columns.add(name);
			values.add(column.get(2) != null ? name : "YES".equals(column.get(1)) ? "NULL" : "0");
		}
		sql("DELETE FROM " + ref(table));
		sql("INSERT INTO " + ref(table) + " (" + String.join(", ", columns) + ") SELECT "
			+ String.join(", ", values) + " FROM " + ref("COPY_" + table));
	}

	public void testUnversioned() throws Exception {
		doTestUnversioned(unversionedTable(1), unversionedTable(2), null);
	}

	public void testUnversionedWithMigration() throws Exception {
		doTestUnversioned(unversionedTable(3), unversionedTable(4), "");
	}

	/** Moves the current values of objects without history. */
	private void doTestUnversioned(String ownerTable, String partTable, String processors) throws Exception {
		String part = type("Part", partTable, "", "", property("name", "String"));
		start(model(owner(ownerTable, ""), part));
		ObjectId first = create("first", "Item", Map.of(), "mono", "list");
		ObjectId second = create("second", "Item", Map.of(), "mono", "list");
		List<ObjectId> parts = new ArrayList<>();
		for (int n = 0; n < 5; n++) {
			parts.add(part("part" + n));
		}
		set(first, "mono", current(parts.get(0)));
		set(first, "mono", current(parts.get(1)));
		set(second, "mono", current(parts.get(1)));
		set(first, "list", objects(parts.get(0), parts.get(1), parts.get(2)));
		set(first, "list", objects(parts.get(2), parts.get(0), parts.get(1)));
		inTransaction(() -> {
			current(first).tUpdateByName("list", objects(parts.get(2), parts.get(0)));
			current(second).tUpdateByName("list", objects(parts.get(3), parts.get(1)));
		});
		set(parts.get(0), "name", "changed");
		Map<String, Object> before = currentState();
		assertTrue(allLinks(ownerTable) > 0);

		start(model(owner(ownerTable, ON), part), processors);
		assertState(before, currentState());
		assertEquals(0, allLinks(ownerTable));
		assertTables();
		assertFalse(isPending());

		set(second, "list", objects(parts.get(1), parts.get(4), parts.get(3)));
		set(second, "mono", null);
		assertEquals(objects(parts.get(1), parts.get(4), parts.get(3)), current(second).tValueByName("list"));
		assertEquals(current(second), current(parts.get(4)).tContainer());
		delete(first);
		assertNull(current(parts.get(0)));
		assertNotNull(current(parts.get(1)));
		assertEquals(0, allLinks(ownerTable));
	}

	private static String owner(String table, String annotation) {
		return type("Item", table, "", "", reference("mono", "Part", SINGLE, annotation),
			reference("list", "Part", LIST, annotation));
	}

	private int allLinks(String ownerTable) throws SQLException {
		int result = 0;
		for (String table : LINK_TABLES) {
			for (String linkTable : List.of(table, table + "Unversioned")) {
				result += sql("SELECT * FROM " + dbTable(linkTable) + " WHERE "
					+ part(linkTable, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME, ReferencePart.type) + "='"
					+ ownerTable + "'").size();
			}
		}
		return result;
	}

	public void testAnnotationRemoved() throws Exception {
		doTestRemoved(null);
	}

	public void testAnnotationRemovedWithMigration() throws Exception {
		doTestRemoved("");
	}

	private void doTestRemoved(String processors) throws Exception {
		start(model(types(ON)));
		List<ObjectId> objects = createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		start(model(types("")), processors);
		assertState(before, state(rev));
		assertStored();
		assertUsable(objects);
		assertEquals(0, links());

		// The columns are used again.
		start(model(types(ON)), processors);
		assertEquals(0, links());
		assertComplete();
	}

	/** The columns of single references and compositions get another prefix. */
	public void testPrefix() throws Exception {
		start(model(types(ON)));
		List<ObjectId> objects = createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String[] renamed = typesWith(
			reference("mono", "Part", SINGLE, column("TARGET")),
			reference("poly", "Any", SINGLE, column("ANY")),
			reference("historic", "Part", HISTORIC, column("OLD")),
			reference("one", "Part", COMPOSITE, column("OWNER")),
			reference("many", "Part", SET, column("OWNER")),
			reference("list", "Part", LIST, column("OWNER")));
		for (String processors : new String[] { null, "" }) {
			start(model(processors == null ? renamed : types(ON)), processors);
			assertState(before, state(rev));
			assertStored();
			assertEquals(processors == null ? "TARGET_ID" : "MONO_ID",
				unquoted(part(table(), processors == null ? monoAttribute() : "mono", ReferencePart.name)));
		}
		start(model(renamed));
		assertUsable(objects);

		// Without the annotation, the columns with this prefix are used.
		Map<String, Object> state = state(rev);
		start(model(types("")));
		assertState(state, state(rev));
		assertStored();
		assertEquals(List.of(), sql("SELECT TARGET_ID, ANY_ID, ANY_TYPE, OLD_ID, OLD_REV FROM " + dbTable(table())
			+ " WHERE 1=0"));
		assertEquals(List.of(), sql("SELECT OWNER_ID, OWNER_TYPE FROM " + dbTable(otherTable()) + " WHERE 1=0"));
	}

	private String monoAttribute() {
		return hasColumn(table(), "TARGET") ? "TARGET" : "mono";
	}

	private static String unquoted(String name) {
		return name.replaceAll("[^A-Za-z0-9_]", "");
	}

	/** Only one of several compositions with the same columns gets its own columns. */
	public void testPrefixOfSharedColumns() throws Exception {
		start(model(types(ON)));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		Throwable problem = tryStart(model(typesWith(
			reference("mono", "Part", SINGLE, ON),
			reference("poly", "Any", SINGLE, ON),
			reference("historic", "Part", HISTORIC, ON),
			reference("one", "Part", COMPOSITE, column("OWNER")),
			reference("many", "Part", SET, ON),
			reference("list", "Part", LIST, ON))), null);
		assertNotNull(problem);
		assertContains(problem, type("Item") + "#one");
		assertState(before, state(rev));
	}

	/** The renamed references and types keep their values. */
	public void testRename() throws Exception {
		start(model(types(ON)));
		createHistory();
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String name = type("Item") + "#";
		String[] types = typesWith(
			reference("target", "Part", SINGLE, ON),
			reference("poly", "Any", SINGLE, ON),
			reference("historic", "Part", HISTORIC, ON),
			reference("one", "Part", COMPOSITE, ON),
			reference("parts", "Part", SET, ON),
			reference("list", "Part", LIST, ON));
		start(model(types),
			"<update-reference name=\"" + name + "mono\" new-name=\"" + name + "target\"/>"
				+ "<update-reference name=\"" + name + "many\" new-name=\"" + name + "parts\"/>");
		Map<String, String> renamed = Map.of("mono", "target", "many", "parts");
		Map<String, Object> after = state(rev, renamed);
		after.replaceAll((key, value) -> value instanceof String text ? text.replace("#parts", "#many") : value);
		assertState(before, after);
		assertTrue(hasColumn(table(), "target"));
		assertFalse(hasColumn(table(), "mono"));
		assertStored();

		for (int n = 0; n < types.length; n++) {
			types[n] = types[n].replace("name=\"Item\"", "name=\"Renamed\"").replace("type=\"Item\"",
				"type=\"Renamed\"");
		}
		start(model(types),
			"<update-class name=\"" + type("Item") + "\" new-name=\"" + type("Renamed") + "\"/>");
		after = state(rev, renamed);
		after.replaceAll((key, value) -> value instanceof String text ? text.replace("#parts", "#many") : value);
		assertState(before, after);
		assertStored();
	}

	/** The values of a deleted reference are deleted, too. */
	public void testDeleteReference() throws Exception {
		start(model(types(ON)));
		List<ObjectId> objects = createHistory();
		long rev = lastRevision();
		_objects.replaceAll((id, properties) -> properties.stream()
			.filter(property -> !property.equals("mono") && !property.equals("list") && !property.equals(CONTAINER))
			.toList());
		Map<String, Object> before = state(rev);
		String[] types = typesWith(
			reference("poly", "Any", SINGLE, ON),
			reference("historic", "Part", HISTORIC, ON),
			reference("one", "Part", COMPOSITE, ON),
			reference("many", "Part", SET, ON));
		start(model(types), "<delete-reference name=\"" + type("Item") + "#mono\"/><delete-reference name=\""
			+ type("Item") + "#list\"/>");
		assertState(before, state(rev));
		assertStored();
		assertNull(current(objects.get(9)).tContainer());
		assertEquals(List.of(List.of(0L)),
			sql("SELECT DISTINCT " + part(table(), "mono", ReferencePart.name) + " FROM " + dbTable(table())));
	}

	/** The values that refer to objects of a deleted type are deleted. */
	public void testDeleteType() throws Exception {
		String other = type("Other", otherTable(), "", GENERALIZES_ANY);
		start(model(any(), items(ON), special(), part(), other));
		ObjectId target = create("target", "Other", Map.of());
		ObjectId first = create("first", "Item", Map.of("poly", current(target)));
		ObjectId part = part("part");
		ObjectId second = create("second", "Item", Map.of("poly", current(part)));
		_objects.remove(target);
		start(model(types(ON)),
			"<delete-class name=\"" + type("Other") + "\" type-table=\"" + otherTable() + "\"/>");
		assertNull(current(first).tValueByName("poly"));
		assertEquals(current(part), current(second).tValueByName("poly"));
		assertStored();
	}

	/**
	 * The parts of an object of a deleted type are deleted, a part that belongs to another container
	 * now loses its former one with the reference and the position.
	 */
	public void testDeleteTypeOfContainer() throws Exception {
		start(model(types(ON)));
		ObjectId item = create("item", "Item", Map.of());
		ObjectId deleted = create("deleted", "Special", Map.of());
		ObjectId part = part("part");
		ObjectId moved = part("moved");
		set(deleted, "list", objects(part, moved));
		inTransaction(() -> {
			current(deleted).tUpdateByName("list", objects(part));
			current(item).tUpdateByName("list", objects(moved));
		});
		_objects.remove(deleted);
		_objects.remove(part);

		start(model(any(), items(ON), part()), "<delete-class name=\"" + type("Special") + "\" type-table=\""
			+ subTable(_id) + "\"/>");

		assertNull(current(part));
		assertEquals(current(item), current(moved).tContainer());
		String parts = otherTable();
		String container = part(parts, InlineReferenceDerivation.CONTAINER, ReferencePart.name);
		assertEquals(List.of(), sql("SELECT * FROM " + dbTable(parts) + " WHERE " + container + "=0 AND ("
			+ part(parts, InlineReferenceDerivation.CONTAINER, ReferencePart.type) + " IS NOT NULL OR "
			+ part(parts, InlineReferenceDerivation.CONTAINER_REFERENCE, ReferencePart.name) + "<>0 OR "
			+ column(parts, InlineReferenceDerivation.CONTAINER_ORDER) + " IS NOT NULL)"));
		assertEquals(List.of(List.of(0L)),
			sql("SELECT DISTINCT " + container + " FROM " + dbTable(parts) + " WHERE " + container + "=0"));
	}

	/** The type that defines the references is deleted together with its objects. */
	public void testDeleteOwner() throws Exception {
		doTestDeleteOwner("Holder", "<delete-class name=\"" + type("Holder") + "\" fail-on-existing-attributes=\"false\""
			+ " type-table=\"" + subTable(_id) + "\"/>");
	}

	public void testDeleteModuleOfOwner() throws Exception {
		doTestDeleteOwner(null, "<delete-module name=\"" + module() + "Other\" fail-on-existing-types=\"false\""
			+ " type-tables=\"" + subTable(_id) + "\"/>");
	}

	private void doTestDeleteOwner(String localName, String processor) throws Exception {
		String holder = type("Holder", subTable(_id), "", "",
			reference("parts", type("Part"), SET, ON), reference("mono", type("Part"), SINGLE, ON));
		String withHolder = localName != null ? model(any(), itemWith(), special(), part(), holder)
			: model(any(), itemWith(), special(), part()).replace("</modules>",
				"<module name=\"" + module() + "Other\"><types>" + holder + "</types></module></modules>");
		start(withHolder);
		ObjectId part = part("part");
		inTransaction(() -> {
			TLClass type = (TLClass) TLModelUtil
				.findType(localName != null ? type(localName) : module() + "Other:Holder");
			TLObject object = DynamicModelService.getInstance().createObject(type);
			object.tUpdateByName("parts", objects(part));
			object.tUpdateByName("mono", current(part));
		});
		assertNotNull(current(part).tContainer());

		start(model(typesWith()), processor);
		assertNull(current(part).tContainer());
		assertEquals(List.of(List.of(0L)), sql("SELECT DISTINCT "
			+ part(otherTable(), InlineReferenceDerivation.CONTAINER, ReferencePart.name) + " FROM "
			+ dbTable(otherTable())));
		assertStored();
	}

	/** A reference to the objects of one table gets targets in several tables. */
	public void testMonoToPoly() throws Exception {
		start(model(typesWith(reference("mono", "Part", SINGLE, ON))));
		ObjectId part = part("part");
		ObjectId first = create("first", "Item", Map.of("mono", current(part)));
		ObjectId empty = create("empty", "Item", Map.of(), "mono");
		set(first, "mono", null);
		set(first, "mono", current(part));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);

		String[] poly = typesWith(reference("mono", "Any", SINGLE, ON));
		start(model(poly));
		assertState(before, state(rev));
		assertStored();
		set(empty, "mono", current(first));
		assertEquals(current(first), current(empty).tValueByName("mono"));

		// The columns are wide enough for all targets.
		set(empty, "mono", null);
		start(model(typesWith(reference("mono", "Part", SINGLE, ON))));
		assertEquals(current(part), current(first).tValueByName("mono"));
		assertStored();
	}

	private void assertStopped(String[] model, String... messages) throws Exception {
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		String schema = storedSchema();
		int links = links();
		for (String processors : new String[] { null, "" }) {
			Throwable problem = tryStart(model(model), processors);
			assertNotNull(problem);
			for (String message : messages) {
				assertContains(problem, message);
			}
			assertEquals(schema, storedSchema());
			assertState(before, state(rev));
			assertEquals(links, links());
			resetMigration();
		}
	}

	/** The part has two containers in different references. */
	public void testTwoContainers() throws Exception {
		start(model(typesWith(reference("one", "Part", COMPOSITE), reference("many", "Part", SET))));
		ObjectId part = part("part");
		_objects.put(part, List.of("name"));
		ObjectId first = create("first", "Item", Map.of("many", objects(part)));
		ObjectId second = create("second", "Item", Map.of("many", List.of()));
		copyLink("hasStructureChild", first, second);
		assertStopped(typesWith(reference("one", "Part", COMPOSITE, ON), reference("many", "Part", SET, ON)),
			"two containers", type("Item") + "#many");
	}

	/** The composition has already columns, and the links assign another container. */
	public void testContainerInColumns() throws Exception {
		start(model(typesWith(reference("one", "Part", COMPOSITE, ON), reference("many", "Part", SET))));
		ObjectId part = part("part");
		_objects.put(part, List.of("name"));
		ObjectId other = part("other");
		create("first", "Item", Map.of("one", current(part)));
		create("second", "Item", Map.of("many", objects(other)));
		sql("UPDATE " + dbTable("hasStructureChild") + " SET "
			+ part("hasStructureChild", DBKnowledgeAssociation.REFERENCE_DEST_NAME, ReferencePart.name) + "="
			+ part.id().toExternalForm() + ownLinks("hasStructureChild"));
		kb().refetch();
		_objects.replaceAll((id, properties) -> List.of());
		assertStopped(typesWith(reference("one", "Part", COMPOSITE, ON), reference("many", "Part", SET, ON)),
			"two containers", type("Item") + "#many");
	}

	/** Several links for a reference with a single value. */
	public void testSeveralValues() throws Exception {
		start(model(typesWith(reference("mono", "Part", SINGLE))));
		ObjectId part = part("part");
		ObjectId first = create("first", "Item", Map.of("mono", current(part)), new String[] { "mono" });
		_objects.put(first, List.of());
		copyLink("hasWrapperAttValue", first, first);
		assertStopped(typesWith(reference("mono", "Part", SINGLE, ON)), "several values", type("Item") + "#mono");
	}

	/** A link to an object in another table. */
	public void testUnexpectedTable() throws Exception {
		start(model(typesWith(reference("mono", "Any", SINGLE))));
		ObjectId first = create("first", "Item", Map.of(), "mono");
		set(first, "mono", current(first));
		assertStopped(typesWith(reference("mono", "Part", SINGLE, ON)), type("Item") + "#mono", table());
	}

	/** The links of an unordered reference have no position. */
	public void testMissingOrder() throws Exception {
		start(model(typesWith(reference("many", "Part", SET))));
		create("first", "Item", Map.of("many", objects(part("part"))));
		sql("UPDATE " + dbTable("hasStructureChild") + " SET " + column("hasStructureChild", LinkStorage.SORT_ORDER)
			+ "=NULL" + ownLinks("hasStructureChild"));
		assertStopped(typesWith(reference("many", "Part", LIST, ON)), "position", type("Item") + "#many");
	}

	/** The values cannot be moved from the columns of the parts to other columns. */
	public void testChangedKind() throws Exception {
		start(model(typesWith(reference("ref", "Part", COMPOSITE, ON))));
		create("first", "Item", Map.of("ref", current(part("part"))));
		assertStopped(typesWith(reference("ref", "Part", SINGLE, ON)), type("Item") + "#ref");
	}

	/** The targets are in another table. */
	public void testOtherTargetTable() throws Exception {
		start(model(typesWith(reference("mono", "Part", SINGLE, ON))));
		create("first", "Item", Map.of("mono", current(part("part"))));
		assertStopped(typesWith(reference("mono", "Special", SINGLE, ON)), "'mono'", otherTable());
	}

	/** The columns of a reference without values are adapted to its definition. */
	public void testChangedKindWithoutValues() throws Exception {
		start(model(typesWith(reference("ref", "Part", COMPOSITE, ON))));
		ObjectId first = create("first", "Item", Map.of(), "ref");
		start(model(typesWith(reference("ref", "Part", SINGLE, ON))));
		ObjectId part = part("part");
		set(first, "ref", current(part));
		assertEquals(current(part), current(first).tValueByName("ref"));
		assertStored();
	}

	/** A container has several parts, but the reference gets a single value. */
	public void testSeveralParts() throws Exception {
		start(model(typesWith(reference("many", "Part", SET, ON))));
		create("first", "Item", Map.of("many", objects(part("one"), part("two"))));
		assertStopped(typesWith(reference("many", "Part", COMPOSITE, ON)), type("Item") + "#many", "several values");
	}

	/** The columns do not store the revision of the target. */
	public void testChangedHistoryType() throws Exception {
		start(model(typesWith(reference("mono", "Part", SINGLE, ON))));
		create("first", "Item", Map.of("mono", current(part("part"))));
		assertStopped(typesWith(reference("mono", "Part", HISTORIC, ON)), "'mono'", "revision");
	}

	/** The values of a reference that the model no longer has do not influence other objects. */
	public void testVanishedReference() throws Exception {
		start(model(typesWith(reference("mono", "Part", "deletion-policy=\"delete-referer\"", ON),
			reference("poly", "Any", SINGLE, ON))));
		ObjectId part = part("part");
		ObjectId first = create("first", "Item", Map.of("mono", current(part)), "poly");
		start(model(typesWith(reference("poly", "Any", SINGLE, ON))));
		assertStored();
		delete(part);
		assertNotNull(current(first));
		assertStored();
	}

	/** Adds a second link of the same reference with the same target in a single revision. */
	private void copyLink(String linkTable, ObjectId source, ObjectId newSource) throws SQLException {
		String id = ref(BasicTypes.IDENTIFIER_DB_NAME);
		String sourceColumn = part(linkTable, DBKnowledgeAssociation.REFERENCE_SOURCE_NAME, ReferencePart.name);
		sql("CREATE TABLE LINK_COPY AS SELECT * FROM " + dbTable(linkTable) + ownLinks(linkTable) + " AND "
			+ sourceColumn + "=" + source.id().toExternalForm());
		try {
			sql("UPDATE LINK_COPY SET " + id + "=" + id + "+1000000000, "
				+ ref(BasicTypes.REV_MAX_DB_NAME) + "=" + ref(BasicTypes.REV_MIN_DB_NAME) + ", " + sourceColumn + "="
				+ newSource.id().toExternalForm());
			sql("INSERT INTO " + dbTable(linkTable) + " SELECT * FROM LINK_COPY");
		} finally {
			sql("DROP TABLE LINK_COPY");
		}
		assertEquals(2, links(linkTable));
	}

	/** The index allows to find the parts of a container. */
	public void testIndex() throws Exception {
		start(model(types("")));
		start(model(types(ON)));
		List<Object> indexes = sql("SELECT DISTINCT INDEX_NAME FROM INFORMATION_SCHEMA.INDEX_COLUMNS WHERE TABLE_NAME='"
			+ dbName(otherTable()) + "' AND COLUMN_NAME LIKE 'CONTAINER%'").stream().map(row -> row.get(0)).toList();
		assertFalse(indexes.isEmpty());
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return suite(TestReferenceColumnAdaption.class);
	}

}
