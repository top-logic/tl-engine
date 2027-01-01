/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.kafka.demo.model.types;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.knowledge.service.ExtIDFactory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.model.ModelService;

/**
 * Test of the {@link ExternalIdStorage}: the model shows the identifier stored by the import.
 */
public class TestExternalIdStorage extends BasicTestCase {

	private static final String ID = "external-4711";

	/** Nodes with and without an identifier of another system. */
	public void testExternalId() {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			RemoteNode imported = newNode("imported");
			imported.tSetData(ExtIDFactory.DEFAULT_EXTERNAL_ID_ATTR, ID);
			RemoteNode local = newNode("local");

			assertEquals(ID, imported.tValueByName(RemoteNode.EXTERNAL_ID_ATTR));
			assertEquals(ID, imported.getExternalId());
			assertNull(local.getExternalId());
			tx.rollback();
		}
	}

	private static RemoteNode newNode(String name) {
		RemoteNode result = KafkaDemoFactory.getInstance().createRemoteNode();
		result.setName(name);
		return result;
	}

	/** The suite of tests to perform. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestExternalIdStorage.class, ModelService.Module.INSTANCE));
	}

}
