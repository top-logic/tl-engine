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

import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;

/**
 * Test of the model and of objects in a branch.
 *
 * @see HistoryManager#createBranch(Branch, Revision, java.util.Set)
 */
@SuppressWarnings("javadoc")
public class TestBranchedModel extends AbstractColumnAdaptionTest {

	/** The generalizations of a type and the values of historic references are part of a branch. */
	public void testInheritedReferences() throws Exception {
		start(model(
			type("Item", table(), "", "",
				reference("historic", "Part", "history-type=\"historic\""),
				reference("mixed", "Part", "history-type=\"mixed\""),
				reference("list", "Part", "composite=\"true\" multiple=\"true\" ordered=\"true\"")),
			type("Special", subTable(_id), "", "<generalizations><generalization type=\"Item\"/></generalizations>"),
			type("Part", otherTable(), "", "", property("name", "String"))));
		ObjectId special = create("special", "Special", Map.of(), "list", "historic", "mixed");
		ObjectId first = create("first", "Part", Map.of("name", "first"));
		ObjectId second = create("second", "Part", Map.of("name", "second"));
		set(special, "historic",
			WrapperHistoryUtils.getWrapper(HistoryUtils.getLastRevision(), object(first, Revision.CURRENT_REV)));
		set(special, "mixed", object(first, Revision.CURRENT_REV));

		Branch branch = HistoryUtils.createBranch(HistoryUtils.getTrunk(), HistoryUtils.getLastRevision());
		TLObject specialCopy = copy(special, branch);
		TLObject firstCopy = copy(first, branch);
		TLObject secondCopy = copy(second, branch);

		TLClass type = (TLClass) specialCopy.tType();
		TLClass trunkType = (TLClass) object(special, Revision.CURRENT_REV).tType();
		assertEquals(names(trunkType), names(type));
		assertNotNull(type.getPart("list"));
		assertEquals(object(special, Revision.CURRENT_REV).tValueByName("historic"),
			specialCopy.tValueByName("historic"));
		assertEquals(firstCopy, specialCopy.tValueByName("mixed"));

		Branch trunk = HistoryUtils.setContextBranch(branch);
		try {
			inTransaction(() -> specialCopy.tUpdateByName("list", List.of(secondCopy, firstCopy)));
		} finally {
			HistoryUtils.setContextBranch(trunk);
		}
		assertEquals(List.of(secondCopy, firstCopy), specialCopy.tValueByName("list"));
		assertEquals(List.of(), object(special, Revision.CURRENT_REV).tValueByName("list"));
	}

	private static List<String> names(TLClass type) {
		return type.getGeneralizations().stream().map(TLClass::getName).toList();
	}

	private static TLObject copy(ObjectId id, Branch branch) {
		return object(new ObjectId(id.name(), id.table(), branch.getBranchId(), id.id()), Revision.CURRENT_REV);
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return suite(TestBranchedModel.class);
	}

}
