/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * A run waits only on a request that is stored and addressed to an account, and the stored request
 * holds what a channel shows of it (#30609).
 *
 * <p>
 * The run is recorded and asks for the approval of a write tool through a wait in a
 * {@link UserInteractionStore}, as a chat run does: a person answers it from another thread, here
 * the test thread.
 * </p>
 */
public class TestAddressedInteractionRequests extends BasicTestCase {

	/** Long enough that a run that waits for it is seen waiting. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	/** A wait that ends in time for a test that does not answer. */
	private static final Duration SHORT_WAIT = Duration.ofSeconds(2);

	/**
	 * Within this time the run sees a row that was answered on another node: its observer reads the
	 * rows each {@link CancelSignalObserver#POLL_INTERVAL_MS}. Far below {@link #LONG_WAIT}, the
	 * deadline of the wait, and wide enough for a loaded build machine.
	 */
	private static final Duration BEFORE_THE_DEADLINE = Duration.ofSeconds(10);

	private static Person anna;

	/** An agent account without a responsible person. */
	private static Person robot;

	private AgentExecutionStore _store;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-is-asked");
			robot = TestPerson.createPerson("robot-without-responsible-person");
			inOwnTransaction(() -> robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true));
		}
		_store = AgentExecutionStore.getInstance();
	}

	/**
	 * When the run announces an approval, its row is stored, pending and addressed: a channel that
	 * hears the announcement may answer at once, and the answer goes through the row.
	 */
	public void testTheApprovalIsStoredBeforeItIsAnnounced() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "stored-before-announced");
		List<Boolean> storedWhenAnnounced = new CopyOnWriteArrayList<>();
		AgentEventListener listener = event -> {
			if (event instanceof AgentEvent.ApprovalRequired required) {
				storedWhenAnnounced.add(Boolean.valueOf(WaitingRun.isPendingFor(anna, required.approvalRequestId())));
			}
		};

		try (WaitingRun run =
			WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), SHORT_WAIT), listener)) {
			run.await(LONG_WAIT);
		}

		assertEquals("The request must be stored for its person when it is announced.",
			List.of(Boolean.TRUE), storedWhenAnnounced);
	}

	/**
	 * The row of an approval holds the mode of the tool, and says that a person answers it: a channel
	 * that does not hold the waiting run draws the card from the row alone.
	 */
	public void testTheApprovalRowHoldsItsShape() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "approval-shape");
		String requestId;
		try (WaitingRun run =
			WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), SHORT_WAIT), null)) {
			requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			run.await(LONG_WAIT);
		}

		InteractionRequest row = WaitingRun.rowById(requestId);
		assertNotNull(row);
		assertEquals(anna, row.getResponder());
		assertEquals("DATA_WRITE", row.getToolMode());
		assertEquals("PERSON", row.getResponderKind().getName());
	}

	/**
	 * A run whose conversation has no owner has nobody to ask: it does not announce the approval and
	 * does not wait, and the call is denied at once.
	 */
	public void testARunWithoutOwnerDoesNotWaitForAnApproval() throws Exception {
		AgentSession session = _store.createSession(SessionKind.BACKGROUND, null, "nobody-to-ask");

		try (WaitingRun run =
			WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), LONG_WAIT), null)) {
			boolean ended = awaitEnd(run, SHORT_WAIT);
			assertEquals("Nobody may be asked for the approval.", List.of(),
				run.events(AgentEvent.ApprovalRequired.class));
			assertTrue("The run must not wait for an answer nobody can give.", ended);
			assertEquals("The call must not run without an approval.", 0, run.toolCalls());
			assertEquals(1, run.events(AgentEvent.ToolCallDenied.class).size());
			assertEquals(StopReason.COMPLETE, run.await(SHORT_WAIT).result().stopReason());
		}
	}

	/**
	 * A run of an agent account without a responsible person has nobody to ask: nobody signs in as
	 * the agent account, so its approval is declined at once and nothing is stored for the account.
	 */
	public void testARunOfAnAgentAccountWithoutResponsiblePersonDoesNotWait() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, robot, "agent-account-alone");

		try (WaitingRun run =
			WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), LONG_WAIT), null)) {
			boolean ended = awaitEnd(run, SHORT_WAIT);
			assertTrue("The run must not wait for an answer nobody can give.", ended);
			assertEquals("Nobody may be asked for the approval.", List.of(),
				run.events(AgentEvent.ApprovalRequired.class));
			assertEquals("The call must not run without an approval.", 0, run.toolCalls());
			assertEquals(Set.of(), WaitingRun.pendingIdsFor(robot));
		}
	}

	/** Whether the run ended within the given time. */
	private static boolean awaitEnd(WaitingRun run, Duration within) throws InterruptedException {
		long deadline = System.currentTimeMillis() + within.toMillis();
		while (!run.isDone() && System.currentTimeMillis() < deadline) {
			Thread.sleep(20);
		}
		return run.isDone();
	}

	/**
	 * A request without responder is nobody's request: it is not listed as waiting for a person.
	 */
	public void testARequestWithoutResponderIsNotListedForAPerson() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "no-responder");
		AgentExecution execution = _store.beginExecution(session, "run-no-responder", "worker", null, null, null);
		_store.createInteraction(execution, new NewInteraction(InteractionType.QUESTION,
			"request-without-responder", "Asked", "Which one?", null, null, false, null, null));
		InteractionRequest row = WaitingRun.rowById("request-without-responder");
		ThreadContext.inSystemContext(TestAddressedInteractionRequests.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				row.setResponder(null);
				tx.commit();
			}
		});
		HistoryUtils.updateSessionRevision();

		for (InteractionRequest pending : _store.pendingInteractionsFor(anna)) {
			assertFalse("A request without responder waits for nobody.",
				"request-without-responder".equals(pending.getRequestId()));
		}
	}

	/**
	 * A request that a person answered on another node lets the run go on: the node of the run sees
	 * the answered row although nothing of this node took the answer.
	 *
	 * <p>
	 * The row is answered as another node answers it: through the checked compare and set of
	 * {@link com.top_logic.ai.core.interaction.Interactions#answer}, without the delivery to the wait
	 * of this node, which another node does not have.
	 * </p>
	 */
	public void testARequestAnsweredOnAnotherNodeLetsTheRunGoOn() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "answered-elsewhere");
		try (WaitingRun run =
			WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), LONG_WAIT), null)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			awaitPendingFor(anna, requestId);

			assertTrue(answerAsAnotherNode(requestId, "APPROVED"));

			assertTrue("The run must go on long before its deadline.", awaitEnd(run, BEFORE_THE_DEADLINE));
			assertEquals(StopReason.COMPLETE, run.await(SHORT_WAIT).result().stopReason());
			assertEquals("The approved call must have run.", 1, run.toolCalls());
		}
	}

	/**
	 * A request of a synchronous delegate that a person answered on another node lets the run go on:
	 * the delegate waits on an execution of its own, and the observer of that execution hands the
	 * answer to its wait.
	 */
	public void testARequestOfADelegateAnsweredOnAnotherNodeLetsTheRunGoOn() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "delegate-answered-elsewhere");
		Set<String> before = WaitingRun.pendingIdsFor(anna);
		try (WaitingRun run = WaitingRun.startDelegating(session,
			WaitingRun.waitingIn(new UserInteractionStore(), LONG_WAIT))) {
			String requestId = awaitNewRequestFor(anna, before);
			assertNotNull("Precondition: the delegate asks on its own execution.",
				WaitingRun.rowById(requestId).getExecution().getParentExecution());

			assertTrue(answerAsAnotherNode(requestId, "APPROVED"));

			assertTrue("The run must go on long before its deadline.", awaitEnd(run, BEFORE_THE_DEADLINE));
			assertEquals(StopReason.COMPLETE, run.await(SHORT_WAIT).result().stopReason());
			assertEquals("The approved call of the delegate must have run.", 1, run.toolCalls());
		}
	}

	/**
	 * The start of a node leaves a request of a run that runs alone: in a cluster the run can wait on
	 * another node. It cancels a request of a run that ended, and the requests of each run that it
	 * ends as cut off by the end of a previous process.
	 */
	public void testTheStartupSweepLeavesTheRequestsOfARunningRun() throws Exception {
		AgentSession session = _store.createSession(SessionKind.CHAT, anna, "startup-sweep");
		AgentExecution running = _store.beginExecution(session, "run-sweep-running", "worker", null, null, null);
		AgentExecution ended = _store.beginExecution(session, "run-sweep-ended", "worker", null, null, null);
		_store.createInteraction(running, question("sweep-running"));
		_store.createInteraction(ended, question("sweep-ended"));
		// The run ended without the cancel of its requests that the end of a run brings.
		inOwnTransaction(() -> ended.setStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier()));

		_store.cancelOrphanedPendingInteractions();

		assertEquals(InteractionState.PENDING.name(), WaitingRun.rowById("sweep-running").getState().getName());
		assertEquals(InteractionState.CANCELLED.name(), WaitingRun.rowById("sweep-ended").getState().getName());

		HistoryUtils.updateSessionRevision();
		_store.failOrphanedRunningExecutions(new Date(running.getStartedAt().getTime() + 1));

		assertEquals(InteractionState.CANCELLED.name(), WaitingRun.rowById("sweep-running").getState().getName());
	}

	private static NewInteraction question(String requestId) {
		return new NewInteraction(InteractionType.QUESTION, requestId, "Asked", "Which one?", null, null, false,
			InteractionResponderKind.PERSON, null);
	}

	/** Runs the given change in a transaction of a system interaction at the current state. */
	private static void inOwnTransaction(Runnable change) {
		ThreadContext.inSystemContext(TestAddressedInteractionRequests.class, () -> {
			HistoryUtils.updateSessionRevision();
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				change.run();
				tx.commit();
			}
		});
	}

	/** The id of a request that is stored for the given person and was not stored before. */
	private static String awaitNewRequestFor(Person responder, Set<String> before) throws Exception {
		long deadline = System.currentTimeMillis() + LONG_WAIT.toMillis();
		while (true) {
			for (String id : WaitingRun.pendingIdsFor(responder)) {
				if (!before.contains(id)) {
					return id;
				}
			}
			assertTrue("No new request was stored for " + responder.getName() + ".",
				System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** Stores the answer of anna as another node does: without the delivery to a wait of this node. */
	private boolean answerAsAnotherNode(String requestId, String resolution) {
		return _store.answerInteraction(requestId, anna, type -> resolution, () -> {
			// Another node has no wait of this run.
		});
	}

	/** Waits until the given request is stored, pending, for the given person. */
	private static void awaitPendingFor(Person responder, String requestId) throws Exception {
		long deadline = System.currentTimeMillis() + LONG_WAIT.toMillis();
		while (!WaitingRun.isPendingFor(responder, requestId)) {
			assertTrue("The request was never stored for " + responder.getName() + ".",
				System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/**
	 * The suite, on a knowledge base with persons, the execution store and the scheduler that polls the
	 * rows of a waiting run.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAddressedInteractionRequests.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
