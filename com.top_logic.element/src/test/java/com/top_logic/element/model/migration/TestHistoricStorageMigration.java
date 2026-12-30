/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import static com.top_logic.knowledge.service.KBUtils.*;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.element.meta.kbbased.storage.HistoricStorage;
import com.top_logic.element.model.schema.AbstractColumnAdaptionTest;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLObject;
import com.top_logic.model.config.annotation.WithDBColumns;

/**
 * Test of replacing {@link HistoricStorage} by {@link WithDBColumns columns} with a migration using
 * {@link MoveHistoricReferenceToColumn}.
 */
@SuppressWarnings("javadoc")
public class TestHistoricStorageMigration extends AbstractColumnAdaptionTest {

	private static final String HISTORIC_STORAGE =
		"<storage-algorithm><historic-storage/></storage-algorithm>";

	private static final String REF = "ref";

	private static final String HISTORIC = "history-type=\"historic\"";

	private static final String CURRENT = "history-type=\"current\"";

	/** All targets are in the same table. */
	public void testMonomorphic() throws Exception {
		doTestMigration("Part", otherTable(), true, HISTORIC, "");
	}

	/** The targets are in different tables. */
	public void testPolymorphic() throws Exception {
		doTestMigration("Any", "Object", false, HISTORIC, "");
	}

	/** The replaced storage also stores historic objects in a reference that is not historic. */
	public void testChangedHistoryType() throws Exception {
		doTestMigration("Part", otherTable(), true, CURRENT,
			"<update-reference name=\"" + type("Item") + "#" + REF + "\" history-type=\"historic\"/>");
	}

	private void doTestMigration(String targetType, String targetTable, boolean monomorphic, String historyType,
			String changedType) throws Exception {
		start(model(types(reference(REF, targetType, historyType, HISTORIC_STORAGE))));
		ObjectId part = create("part", "Part", Map.of("name", "one"));
		ObjectId first = create("first", "Item", Map.of(), REF);
		ObjectId sub = create("sub", "Special", Map.of(), REF);
		create("empty", "Item", Map.of(), REF);
		setTarget(first, part);
		set(part, "name", "two");
		setTarget(sub, part);
		setTarget(first, part);
		set(first, REF, null);
		setTarget(first, part);
		if (!monomorphic) {
			setTarget(sub, first);
		}
		long rev = lastRevision();
		Map<String, Object> before = state(rev);
		assertEquals(List.of("ref_BRC", "ref_ID", "ref_REV", "ref_TYPE"), flexAttributes());

		String[] newModel = types(reference(REF, targetType, HISTORIC, ON));
		Throwable problem = tryStart(model(newModel), null);
		assertNotNull("The columns must not be created without the values.", problem);
		assertContains(problem, "<move-historic-reference-to-column>");
		resetMigration();

		start(model(newModel), "<add-mo-reference table=\"" + table() + "\"><reference att_name=\"" + REF
			+ "\" target-type=\"" + targetTable + "\" monomorphic=\"" + monomorphic
			+ "\" history-type=\"historic\"/></add-mo-reference>"
			+ move(table()) + move(subTable(_id)) + changedType
			+ "<update-annotations name=\"" + type("Item") + "#" + REF + "\"><annotations>" + ON
			+ "</annotations></update-annotations>");
		assertEquals(before, state(rev));
		assertEquals(List.of(), flexAttributes());
		assertTrue(storedSchema().contains("<inline-reference"));
		assertComplete();

		setTarget(first, part);
		TLObject target = (TLObject) object(first, Revision.CURRENT_REV).tValueByName(REF);
		assertEquals("two", target.tValueByName("name"));
	}

	private static String move(String table) {
		return "<move-historic-reference-to-column table=\"" + table + "\" reference=\"" + REF
			+ "\" source-attribute=\"" + REF + "\"/>";
	}

	private String[] types(String reference) {
		String any = "<generalizations><generalization type=\"Any\"/></generalizations>";
		return new String[] { "<interface name=\"Any\"/>", type("Item", table(), "", any, reference),
			type("Special", subTable(_id), "", "<generalizations><generalization type=\"Item\"/></generalizations>"),
			type("Part", otherTable(), "", any, property("name", "String")) };
	}

	/** Assigns the last version of the target. */
	private static void setTarget(ObjectId id, ObjectId target) {
		inTransaction(() -> object(id, Revision.CURRENT_REV).tUpdateByName(REF,
			WrapperHistoryUtils.getWrapper(HistoryUtils.getLastRevision(), object(target, Revision.CURRENT_REV))));
	}

	public static Test suite() {
		return suite(TestHistoricStorageMigration.class);
	}

}
