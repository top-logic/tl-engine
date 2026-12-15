/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.Date;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link AgentExecutionStore#replaceTitle(AgentSession, String, String)}: a derived title
 * gives way to a better one, a title somebody gave the session does not.
 */
public class TestReplaceSessionTitle extends BasicTestCase {

	private static final String DERIVED = "How many invoices are";

	private static final String BETTER = "Open invoices";

	/** The expected title is replaced, and the session counts as updated. */
	public void testExpectedTitleIsReplaced() throws InterruptedException {
		AgentSession chat = chat();
		Date before = chat.getLastUpdated();
		Thread.sleep(5);

		assertTrue(store().replaceTitle(chat, DERIVED, BETTER));
		HistoryUtils.updateSessionRevision();

		assertEquals(BETTER, chat.getTitle());
		assertTrue(chat.getLastUpdated().after(before));
	}

	/**
	 * A rename wins, also one that the calling thread does not see yet, and nothing is committed.
	 */
	public void testRenamedSessionKeepsItsTitle() {
		AgentSession chat = chat();
		store().updateTitle(chat, "Mine");
		long revision = lastRevision();

		assertFalse(store().replaceTitle(chat, DERIVED, BETTER));
		assertEquals(revision, lastRevision());

		HistoryUtils.updateSessionRevision();
		assertEquals("Mine", chat.getTitle());
	}

	/** A session deleted in the meantime is left alone. */
	public void testDeletedSession() {
		AgentSession chat = chat();
		store().deleteSession(chat);

		assertFalse(store().replaceTitle(chat, DERIVED, BETTER));
	}

	private static AgentSession chat() {
		AgentSession chat = store().createSession(SessionKind.CHAT, null, DERIVED);
		HistoryUtils.updateSessionRevision();
		return chat;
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
				new TestSuite(TestReplaceSessionTitle.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
