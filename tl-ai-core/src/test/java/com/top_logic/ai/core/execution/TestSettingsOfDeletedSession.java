/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionSettings;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.util.model.ModelService;

/**
 * What a window stores at a session: it reaches an existing session, and is dropped without a trace
 * once the session was deleted, e.g. in another window.
 */
public class TestSettingsOfDeletedSession extends BasicTestCase {

	private static final String TITLE = "The title";

	private static final String NEW_TITLE = "The other title";

	private static final SessionSettings SETTINGS =
		new SessionSettings("high", new LinkedHashSet<>(List.of("query")), List.of("reports"));

	private AgentExecutionStore _store;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
	}

	/** The counter check: each of the writes changes an existing session. */
	public void testAnExistingSessionIsChanged() {
		AgentSession session = sessionWithNews();
		try {
			assertTrue(_store.saveSettings(session, SETTINGS));
			assertTrue(_store.setApprovalMode(session, ApprovalMode.AUTO_APPROVE));
			assertTrue(_store.markNewsSeen(session));
			assertTrue(_store.replaceTitle(session, TITLE, NEW_TITLE));
			HistoryUtils.updateSessionRevision();

			assertEquals("high", session.getLastEffort());
			assertEquals(List.of("query"), List.copyOf(session.getApprovedTools()));
			assertEquals(List.of("reports"), session.getLoadedSkills());
			assertEquals(ApprovalMode.AUTO_APPROVE, AgentExecutionStore.approvalModeOf(session));
			assertNotNull(session.getNewsSeen());
			assertEquals(NEW_TITLE, session.getTitle());

			_store.updateTitle(session, TITLE);
			HistoryUtils.updateSessionRevision();
			assertEquals(TITLE, session.getTitle());
		} finally {
			_store.deleteSession(session);
		}
	}

	/** A window that knows of the deletion writes nothing. */
	public void testADeletedSessionIsLeftAlone() {
		AgentSession session = sessionWithNews();
		_store.deleteSession(session);
		HistoryUtils.updateSessionRevision();
		assertFalse(session.tValid());

		assertNothingIsWritten(session);
	}

	/** The same for a window whose interaction still sees the session. */
	public void testASessionDeletedBehindTheBackOfTheCaller() {
		AgentSession session = sessionWithNews();
		_store.deleteSession(session);
		assertTrue("Precondition: the deletion is not visible yet.", session.tValid());

		assertNothingIsWritten(session);
	}

	private void assertNothingIsWritten(AgentSession session) {
		long before = lastRevision();
		CollectingLogListener log =
			new CollectingLogListener(EnumSet.of(Level.WARN, Level.ERROR, Level.FATAL), true);
		try {
			assertFalse(_store.saveSettings(session, SETTINGS));
			assertFalse(_store.setApprovalMode(session, ApprovalMode.AUTO_APPROVE));
			assertFalse(_store.markNewsSeen(session));
			_store.updateTitle(session, NEW_TITLE);
			assertFalse(_store.replaceTitle(session, TITLE, NEW_TITLE));
		} finally {
			log.deactivate();
		}

		assertEquals(List.of(), log.getLogEntries().stream().map(LogEntry::getMessage).toList());
		assertEquals("No revision is written.", before, lastRevision());
	}

	private static long lastRevision() {
		return PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
	}

	/** A session in which a subagent ended, so that there is news to mark as seen. */
	private AgentSession sessionWithNews() {
		AgentSession session = _store.createSession(SessionKind.CHAT, null, TITLE);
		HistoryUtils.updateSessionRevision();
		AgentExecution run = _store.beginExecution(session, "run", "agent", "model", "provider", null);
		AgentExecution subagent = _store.beginExecution(session, "subagent", "agent", "model", "provider", null);
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			subagent.setParentExecution(run);
			subagent.setEndedAt(new Date());
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/** The suite, against a knowledge base with the model. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSettingsOfDeletedSession.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
