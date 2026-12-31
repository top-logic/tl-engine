/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.basic.db.model.DBSchemaFactory;
import com.top_logic.basic.db.model.DBTable;
import com.top_logic.basic.db.model.util.DBSchemaUtils;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.dob.meta.BasicTypes;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.BranchSupport;
import com.top_logic.knowledge.service.migration.processors.AlignTableLayoutProcessor;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLObject;

/**
 * Test of starting an application without branches on a database that has branch columns, together
 * with other changes of the tables in the same start.
 *
 * @see SchemaConfiguration#hasMultipleBranches()
 * @see AlignTableLayoutProcessor
 */
@SuppressWarnings("javadoc")
public class TestBranchColumnsAdaption extends AbstractColumnAdaptionTest {

	/** Only the branch columns are dropped. */
	public void testDropped() throws Exception {
		doTestDropped("", null);
	}

	/** The model requests columns for its properties in the same start. */
	public void testDroppedWithAddedColumns() throws Exception {
		doTestDropped(ON, null);
	}

	/** Another migration is pending. */
	public void testDroppedWithMigration() throws Exception {
		doTestDropped(ON, "");
	}

	/** The pending migration works on the tables that still have branch columns. */
	public void testDroppedWithProcessor() throws Exception {
		doTestDropped("", "<delete-class name=\"" + type("Unused") + "\" type-table=\"" + otherTable() + "\"/>");
	}

	/** The pending migration replays the history. */
	public void testDroppedWithReplay() throws Exception {
		doTestDropped(ON, REPLAY);
	}

	private void doTestDropped(String annotations, String processors) throws Exception {
		start(model(item("", properties()), type("Unused", otherTable(), "", "", property("name", "String"))));
		ObjectId first = create("first", "Item", Map.of("text", "one", "number", 1, "values", List.of(1L, 2L)));
		ObjectId deleted = create("deleted", "Item", Map.of("text", "gone"));
		set(first, "text", "two");
		set(first, "number", 17);
		inTransaction(() -> object(deleted, Revision.CURRENT_REV).tDelete());
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertBranchColumns(true);

		_singleBranch = true;
		start(model(item(annotations, properties())), processors);
		assertBranchColumns(false);
		assertEquals(!annotations.isEmpty(), hasColumn(table(), "text"));
		assertEquals(before, state(rev));
		assertComplete();
		assertBranchColumns(false);

		set(first, "text", "three");
		assertEquals("three", object(first, Revision.CURRENT_REV).tValueByName("text"));
	}

	/**
	 * The branch column of an empty reference and of a reference to a current object does not contain
	 * a branch. After branches are enabled again, a reference to a current object follows its
	 * branch.
	 */
	public void testReferences() throws Exception {
		String model = model(
			type("Item", table(), "", "",
				reference("historic", "Part", "history-type=\"historic\"", ON),
				reference("mixed", "Part", "history-type=\"mixed\"", ON)),
			type("Part", otherTable(), "", "", property("name", "String")));
		start(model);
		ObjectId part = create("part", "Part", Map.of("name", "part"));
		create("empty", "Item", Map.of(), "historic", "mixed");
		ObjectId current = create("current", "Item", Map.of("mixed", object(part, Revision.CURRENT_REV)));
		TLObject oldPart =
			WrapperHistoryUtils.getWrapper(HistoryUtils.getLastRevision(), object(part, Revision.CURRENT_REV));
		create("old", "Item", Map.of("historic", oldPart, "mixed", oldPart));
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		List<List<Object>> rows = dump(dbName(table()));

		_singleBranch = true;
		start(model);
		assertBranchColumns(false);
		assertEquals(before, state(rev));

		_singleBranch = false;
		start(model);
		assertBranchColumns(true);
		assertEquals(before, state(rev));
		assertEquals(sorted(rows), sorted(dump(dbName(table()))));

		long branch =
			HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision()).getBranchId();
		try {
			TLObject copy = object(new ObjectId("copy", current.table(), branch, current.id()), Revision.CURRENT_REV);
			assertEquals(object(new ObjectId("part copy", part.table(), branch, part.id()), Revision.CURRENT_REV),
				copy.tValueByName("mixed"));
		} finally {
			removeBranch(branch);
		}
	}

	/** The rows without the order of the columns, which changes when a column is added. */
	private static List<String> sorted(List<List<Object>> rows) {
		return rows.stream().map(row -> row.stream().map(String::valueOf).sorted().toList().toString()).sorted()
			.toList();
	}

	/** A database with another branch is not changed, and the start fails. */
	public void testOtherBranch() throws Exception {
		start(model(item("", properties())));
		ObjectId first = create("first", "Item", Map.of("text", "one"));
		long branch =
			HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision()).getBranchId();
		String schema = storedSchema();
		List<List<Object>> rows = dump(dbName(table()));

		_singleBranch = true;
		Throwable problem = tryStart(model(item("", properties())), null);
		assertNotNull("Started with another branch.", problem);
		assertContains(problem, "[" + branch + "]");
		assertContains(problem, BranchSupport.MULTIPLE_BRANCHES_CONFIG);

		_singleBranch = false;
		start(model(item("", properties())));
		assertEquals(schema, storedSchema());
		assertEquals(rows, dump(dbName(table())));
		assertEquals("one", object(first, Revision.CURRENT_REV).tValueByName("text"));

		removeBranch(branch);
	}

	/** Lets the other tests of the class convert the database. */
	private void removeBranch(long branch) throws Exception {
		for (DBTable table : DBSchemaUtils.extractSchema(pool()).getTables()) {
			if (table.getColumn(BasicTypes.BRANCH_DB_NAME) != null) {
				sql("DELETE FROM " + ref(table.getName()) + " WHERE " + ref(BasicTypes.BRANCH_DB_NAME) + " = "
					+ branch);
			}
		}
	}

	private void assertBranchColumns(boolean expected) throws Exception {
		assertEquals(expected, kb().getMORepository().multipleBranches());
		for (String name : List.of(dbName(table()), AbstractFlexDataManager.FLEX_DATA_DB_NAME)) {
			DBTable table = DBSchemaUtils.extractTable(pool(), DBSchemaFactory.createDBSchema(), name);
			assertEquals(name, expected, table.getColumn(BasicTypes.BRANCH_DB_NAME) != null);
		}
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return suite(TestBranchColumnsAdaption.class);
	}

}
