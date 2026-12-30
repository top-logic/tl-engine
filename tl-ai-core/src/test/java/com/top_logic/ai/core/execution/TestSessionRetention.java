/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.KBTestUtils;
import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.AgentExecutionStore.ChangeListener;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.screenshots.model.TlAiScreenshotsFactory;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.event.CommitChecker;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link SessionRetention}: which sessions the periodic cleanup deletes, and what stays.
 */
public class TestSessionRetention extends BasicTestCase {

	private static final long DAY = TimeUnit.DAYS.toMillis(1);

	/** The retention time of the tests, in days. */
	private static final int DAYS = 10;

	private final Date _now = new Date();

	private final List<AgentSession> _created = new ArrayList<>();

	private AgentExecutionStore _store;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_store = AgentExecutionStore.getInstance();
	}

	@Override
	protected void tearDown() throws Exception {
		_created.forEach(_store::deleteSession);
		HistoryUtils.updateSessionRevision();
		super.tearDown();
	}

	/** Old sessions of background and script runs are deleted, newer ones and all chats stay. */
	public void testOnlyExpiredRunsAreDeleted() {
		AgentSession background = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession script = session(SessionKind.SCRIPT, 11, 11);
		AgentSession newBackground = session(SessionKind.BACKGROUND, 9, 9);
		AgentSession newScript = session(SessionKind.SCRIPT, 9, 9);
		AgentSession chat = session(SessionKind.CHAT, 1000, 1000);

		assertEquals(2, cleanup(DAYS));

		assertDeleted(background, script);
		assertKept(newBackground, newScript, chat);
		assertEquals("Nothing is left to delete.", 0, cleanup(DAYS));
	}

	/** The last activity decides, and the creation for a session that records no activity. */
	public void testTheLastActivityDecides() {
		AgentSession usedAgain = session(SessionKind.BACKGROUND, 100, 1);
		AgentSession unusedOld = session(SessionKind.BACKGROUND, 100, null);
		AgentSession unusedNew = session(SessionKind.BACKGROUND, 1, null);

		assertEquals(1, cleanup(DAYS));

		assertDeleted(unusedOld);
		assertKept(usedAgain, unusedNew);
	}

	/** Without a retention time, nothing is deleted. */
	public void testZeroDeletesNothing() {
		AgentSession session = session(SessionKind.BACKGROUND, 10_000, 10_000);

		assertEquals(0, cleanup(0));

		assertKept(session);
	}

	/** Without the environment variable, nothing is deleted. */
	public void testTheDefaultIsToKeepAll() {
		assertEquals(0, ((AgentExecutionStore.Config<?>) _store.getConfig()).getRunRetentionDays());
	}

	/** A run that waits or works keeps its session, one that ended does not, however it ended. */
	public void testAnUnfinishedRunKeepsItsSession() {
		Set<ExecutionStatus> unfinished = EnumSet.of(ExecutionStatus.WAITING, ExecutionStatus.RUNNING);
		for (ExecutionStatus status : ExecutionStatus.values()) {
			AgentSession session = session(SessionKind.BACKGROUND, 11, 11);
			AgentExecution run = run(session, "status-" + status);
			change(() -> run.setStatus(
				com.top_logic.ai.core.execution.model.ExecutionStatus.type().getClassifier(status.name())));
			age(session, 11, 11);

			cleanup(DAYS);

			assertEquals(status.name(), unfinished.contains(status), session.tValid());
		}
	}

	/** An open question keeps the session, also when its run ended; one that is closed does not. */
	public void testAnOpenQuestionKeepsItsSession() {
		for (InteractionState state : InteractionState.values()) {
			AgentSession session = session(SessionKind.BACKGROUND, 11, 11);
			AgentExecution run = run(session, "question-" + state);
			InteractionRequest question =
				_store.createInteraction(run, InteractionType.QUESTION, "retention-" + state, null, "Which one?", null);
			HistoryUtils.updateSessionRevision();
			change(() -> {
				run.setStatus(com.top_logic.ai.core.execution.model.ExecutionStatus.completeClassifier());
				question.setState(
					com.top_logic.ai.core.execution.model.InteractionState.type().getClassifier(state.name()));
			});
			age(session, 11, 11);

			cleanup(DAYS);

			assertEquals(state.name(), state == InteractionState.PENDING, session.tValid());
		}
	}

	/** The parts of the session are deleted with it, what it consumed stays recorded. */
	public void testThePartsGoAndTheUsageStays() {
		AgentSession session = session(SessionKind.SCRIPT, 11, 11);
		AgentExecution run = run(session, "parts");
		_store.finishExecution(run, ExecutionStatus.COMPLETE, null, null, null, null, "done");
		HistoryUtils.updateSessionRevision();
		GeneratedDocument document = inTransaction(() -> {
			GeneratedDocument result = TlAiExecutionFactory.getInstance().createGeneratedDocument();
			result.setTitle("Report");
			result.setKind(GeneratedDocuments.kind("markdown"));
			result.setSource("# Report");
			result.setCreatedAt(_now);
			session.addDocument(result);
			return result;
		});
		Screenshot screenshot = inTransaction(() -> {
			Screenshot result = TlAiScreenshotsFactory.getInstance().createScreenshot();
			result.setId("retention-screenshot");
			result.setName("page.png");
			result.setImage(BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "image/png", "page.png"));
			session.addScreenshot(result);
			return result;
		});
		UsageRecord usage = usage(session);
		age(session, 11, 11);

		assertEquals(1, cleanup(DAYS));

		assertDeleted(session);
		assertFalse(run.tValid());
		assertFalse(document.tValid());
		assertFalse(screenshot.tValid());
		assertTrue(usage.tValid());
		assertNull(usage.getSession());
		change(usage::tDelete);
	}

	/** The database decides which sessions have expired: none of the others is loaded. */
	public void testOnlyExpiredSessionsAreRead() {
		AgentSession background = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession script = session(SessionKind.SCRIPT, 11, null);
		AgentSession usedAgain = session(SessionKind.BACKGROUND, 100, 1);
		AgentSession unusedNew = session(SessionKind.BACKGROUND, 1, null);
		AgentSession chat = session(SessionKind.CHAT, 1000, 1000);
		Set<ObjectKey> expired = Set.of(background.tId(), script.tId());
		List<ObjectKey> others = List.of(usedAgain.tId(), unusedNew.tId(), chat.tId());
		List<ObjectKey> all = new ArrayList<>(expired);
		all.addAll(others);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		KBTestUtils.removeFromCache(kb, all);

		List<AgentSession> found = SessionRetention.findExpired(new Date(_now.getTime() - DAYS * DAY));

		assertEquals(expired, toSet(found.stream().map(AgentSession::tId).toList()));
		for (ObjectKey other : others) {
			assertFalse("Loaded, but not expired: " + other, KBTestUtils.isLoaded(kb, other));
		}

		// The objects loaded before are not to be used any longer.
		_created.clear();
		all.forEach(key -> _created.add(kb.resolveObjectKey(key).getWrapper()));
	}

	/** A session that is used again while the cleanup deletes the others is kept. */
	public void testActivityDuringTheCleanup() {
		AgentSession first = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession second = session(SessionKind.BACKGROUND, 11, 11);

		int deleted = whenDeleted(id -> {
			for (AgentSession session : List.of(first, second)) {
				if (session.tValid()) {
					session.setLastUpdated(_now);
				}
			}
		}, () -> cleanup(DAYS));

		assertEquals(1, deleted);
		assertTrue("One of them was found first.", first.tValid() != second.tValid());
	}

	/** A session that cannot be deleted does not keep the others from being deleted. */
	public void testAFailureDoesNotStopTheCleanup() {
		AgentSession first = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession refused = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession last = session(SessionKind.BACKGROUND, 11, 11);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		CommitChecker veto = event -> {
			if (event.getDeletedObjectKeys().contains(refused.tId())) {
				throw new IllegalStateException("Refused by the test.");
			}
		};
		kb.addCommitChecker(veto);
		try {
			assertEquals(2, cleanup(DAYS));
		} finally {
			kb.removeCommitChecker(veto);
		}

		assertDeleted(first, last);
		assertKept(refused);
	}

	/**
	 * A session that somebody else deletes while it is being deleted, e.g. the cleanup of another node
	 * of the cluster, is no error, neither without a further change nor when both deletions change the
	 * usage records of the session.
	 */
	public void testASessionDeletedAtTheSameTime() {
		for (boolean withUsage : new boolean[] { false, true }) {
			AgentSession session = session(SessionKind.BACKGROUND, 11, 11);
			run(session, "same-time-" + withUsage);
			UsageRecord usage = withUsage ? usage(session) : null;

			_store.deleteSession(session, current -> {
				assertTrue("Fixes the view of the caller to the time before the deletion.", current.tValid());
				// Commits before the transaction of the caller does, which goes on with its older view.
				inOtherThread(() -> change(current::tDelete));
				assertTrue("Precondition: the deletion is not visible yet.", current.tValid());
				return true;
			});
			HistoryUtils.updateSessionRevision();

			assertDeleted(session);
			if (withUsage) {
				assertTrue(usage.tValid());
				assertNull(usage.getSession());
				change(usage::tDelete);
			}
			// Deleting it once more is no error as well.
			_store.deleteSession(session);
		}
	}

	/** The cleanup skips a session that was deleted since the search. */
	public void testASessionDeletedSinceTheSearch() {
		AgentSession first = session(SessionKind.BACKGROUND, 11, 11);
		AgentSession second = session(SessionKind.BACKGROUND, 11, 11);

		int deleted = whenDeleted(id -> {
			for (AgentSession session : List.of(first, second)) {
				if (session.tValid()) {
					session.tDelete();
				}
			}
		}, () -> cleanup(DAYS));

		assertEquals(1, deleted);
		assertDeleted(first, second);
	}

	// ---- helpers ----

	/** Runs the cleanup with the given retention time. */
	private int cleanup(int days) {
		int result = new SessionRetention(_store, days).deleteExpired(_now);
		HistoryUtils.updateSessionRevision();
		return result;
	}

	/** Changes the data in a transaction of its own as soon as the cleanup deleted a session. */
	private int whenDeleted(Consumer<String> change, IntSupplier cleanup) {
		ChangeListener listener = new ChangeListener() {
			@Override
			public void onAgentDataChanged(Person owner) {
				// Not of interest.
			}

			@Override
			public void onSessionDeleted(Person owner, String sessionId) {
				inOtherThread(() -> change(() -> change.accept(sessionId)));
			}
		};
		_store.addChangeListener(listener);
		try {
			return cleanup.getAsInt();
		} finally {
			_store.removeChangeListener(listener);
		}
	}

	private AgentSession session(SessionKind kind, int createdDaysAgo, Integer updatedDaysAgo) {
		AgentSession result = _store.createSession(kind, null, "retention");
		_created.add(result);
		HistoryUtils.updateSessionRevision();
		age(result, createdDaysAgo, updatedDaysAgo);
		return result;
	}

	private void age(AgentSession session, int createdDaysAgo, Integer updatedDaysAgo) {
		change(() -> {
			session.setCreatedAt(daysAgo(createdDaysAgo));
			session.setLastUpdated(updatedDaysAgo == null ? null : daysAgo(updatedDaysAgo));
		});
	}

	private Date daysAgo(int days) {
		return new Date(_now.getTime() - days * DAY);
	}

	private AgentExecution run(AgentSession session, String id) {
		AgentExecution result = _store.beginExecution(session, "retention-" + id, "agent", "model", "provider", null);
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private UsageRecord usage(AgentSession session) {
		return inTransaction(() -> {
			UsageRecord result = TlAiExecutionFactory.getInstance().createUsageRecord();
			result.setStartOfHour(daysAgo(11));
			result.setSession(session);
			result.setPurpose(UsagePurpose.answerClassifier());
			result.setInputTokens(1);
			result.setOutputTokens(1);
			result.setThinkingTokens(0);
			result.setCacheReadTokens(0);
			result.setCacheWriteTokens(0);
			result.setCost(0);
			return result;
		});
	}

	private static void change(Runnable change) {
		inTransaction(() -> {
			change.run();
			return null;
		});
	}

	private static <T> T inTransaction(Supplier<T> change) {
		T result;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			result = change.get();
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static void inOtherThread(Runnable job) {
		Throwable[] failure = new Throwable[1];
		Thread thread = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(TestSessionRetention.class, job::run);
			} catch (Throwable ex) {
				failure[0] = ex;
			}
		});
		thread.start();
		try {
			thread.join();
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
		if (failure[0] != null) {
			throw new RuntimeException(failure[0]);
		}
	}

	private static void assertDeleted(AgentSession... sessions) {
		for (AgentSession session : sessions) {
			assertFalse("Not deleted.", session.tValid());
		}
	}

	private static void assertKept(AgentSession... sessions) {
		for (AgentSession session : sessions) {
			assertTrue("Deleted.", session.tValid());
		}
	}

	/** The suite, against a knowledge base with the model. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSessionRetention.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}

}
