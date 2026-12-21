/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLClassifier;
import com.top_logic.util.model.ModelService;

/**
 * Every session the {@link AgentExecutionStore} creates stores the approval mode it runs with, in the
 * transaction that creates it.
 */
public class TestSessionApprovalMode extends BasicTestCase {

	/** A chat started without a choice stores {@link ApprovalMode#MANUAL}. */
	public void testAChatStoresManual() {
		AgentSession chat = store().createSession(SessionKind.CHAT, null, "chat");
		HistoryUtils.updateSessionRevision();

		assertStored(ApprovalMode.MANUAL, chat);
	}

	/**
	 * An unattended session, e.g. one of a script, stores {@link ApprovalMode#AUTO_APPROVE} with the
	 * session, not in a write of its own.
	 */
	public void testAnUnattendedSessionStoresAutoApprove() {
		long revision = lastRevision();
		AgentSession script =
			store().createSession(SessionKind.SCRIPT, null, "script", ApprovalMode.AUTO_APPROVE);
		HistoryUtils.updateSessionRevision();

		assertEquals("The mode is written with the session.", revision + 1, lastRevision());
		assertStored(ApprovalMode.AUTO_APPROVE, script);
	}

	private static void assertStored(ApprovalMode expected, AgentSession session) {
		TLClassifier stored = session.getApprovalMode();
		assertNotNull("The session stores its approval mode.", stored);
		assertEquals(expected.name(), stored.getName());
	}

	private static long lastRevision() {
		return PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
	}

	private static AgentExecutionStore store() {
		return AgentExecutionStore.getInstance();
	}

	/** The suite, with a knowledge base and the store. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionApprovalMode.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
