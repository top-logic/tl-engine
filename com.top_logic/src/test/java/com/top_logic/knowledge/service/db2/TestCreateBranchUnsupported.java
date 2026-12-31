/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.Collections;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;

import com.top_logic.dob.MetaObject;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.TLContext;

/**
 * Test of {@link HistoryManager#createBranch(Branch, Revision, Set)} in an application that supports
 * only the trunk.
 *
 * @see BranchSupport#MULTIPLE_BRANCHES_CONFIG
 */
public class TestCreateBranchUnsupported extends AbstractDBKnowledgeBaseTest {

	/**
	 * The set up of the test has created the trunk of a new database.
	 */
	public void testTrunk() {
		assertFalse(kb().getMORepository().multipleBranches());
		assertEquals(TLContext.TRUNK_ID, trunk().getBranchId());
		assertEquals(TLContext.TRUNK_ID, kb().getHistoryManager().getContextBranch().getBranchId());
	}

	/**
	 * Branching all types fails.
	 */
	public void testAllTypes() throws Exception {
		assertBranchFails(null);
	}

	/**
	 * Branching a single type fails.
	 */
	public void testSingleType() throws Exception {
		assertBranchFails(types(B_NAME));
	}

	/**
	 * A branch sharing the data of all types fails.
	 */
	public void testNoTypes() throws Exception {
		assertBranchFails(Collections.emptySet());
	}

	private void assertBranchFails(Set<? extends MetaObject> branchedTypes) throws Exception {
		HistoryManager history = kb().getHistoryManager();
		long lastRevision = history.getLastRevision();
		try {
			history.createBranch(trunk(), history.getRevision(lastRevision), branchedTypes);
			fail("Branch created without branch support.");
		} catch (UnsupportedOperationException ex) {
			assertTrue("Unexpected message: " + ex.getMessage(),
				ex.getMessage().contains(BranchSupport.MULTIPLE_BRANCHES_CONFIG));
		}
		assertEquals("Revision created.", lastRevision, history.getLastRevision());

		// The knowledge base can still be changed.
		KnowledgeObject item;
		try (Transaction tx = kb().beginTransaction()) {
			item = newB("b1");
			tx.commit();
		}
		assertEquals(TLContext.TRUNK_ID, item.getBranchContext());
	}

	/**
	 * Suite of {@link TestCreateBranchUnsupported}.
	 */
	public static Test suite() {
		return suiteNoBranches(TestCreateBranchUnsupported.class);
	}

}
