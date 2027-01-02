/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.orgunit;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.element.structured.util.SequenceIdGenerator;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.RowLevelLockingSequenceManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests the numbers assigned to organizational units.
 */
@SuppressWarnings("javadoc")
public class TestOrgUnitNumbers extends BasicTestCase {

	/** Name of the counter in the database of an application with organizational units. */
	private static final String SEQUENCE = "OrgUnit" + SequenceIdGenerator.SEQUENCE_SUFFIX;

	/** The numbers continue the counter that exists in the database. */
	public void testConsecutiveNumbers() throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();

		try (Transaction tx = kb.beginTransaction()) {
			PooledConnection connection = ((CommitHandler) kb).createCommitContext().getConnection();
			new RowLevelLockingSequenceManager().nextSequenceNumber(connection.getSQLDialect(), connection, 3, SEQUENCE);
			assertTrue(RowLevelLockingSequenceManager.resetSequence(connection, SEQUENCE, 41));
			tx.commit();
		}

		OrgUnitFactory factory = OrgUnitFactory.getInstance();
		try (Transaction tx = kb.beginTransaction()) {
			OrgUnitBase first = create(factory.getRootOrgUnit(), "First", OrgUnitFactory.ELEMENT_NAME_ORG_HEAD);
			OrgUnitBase second = create(first, "Second", OrgUnitFactory.ELEMENT_NAME_ORG_UNIT);
			tx.commit();

			assertEquals("O00042", first.getOrgID());
			assertEquals("O00043", second.getOrgID());
		}

		try (Transaction tx = kb.beginTransaction()) {
			OrgUnitBase third = create(factory.getRootOrgUnit(), "Third", OrgUnitFactory.ELEMENT_NAME_ORG_HEAD);
			tx.commit();

			assertEquals("O00044", third.getOrgID());
		}
	}

	private static OrgUnitBase create(OrgUnitAll parent, String name, String type) {
		return (OrgUnitBase) parent.createChild(name, type);
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestOrgUnitNumbers.class,
			ServiceTestSetup.createStarterFactory(ModelService.Module.INSTANCE));
	}

}
