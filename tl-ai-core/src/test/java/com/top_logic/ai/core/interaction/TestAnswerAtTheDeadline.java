/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.StoredApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * An answer that is stored before the deadline of a request, but reaches the waiting run only after
 * it, is what the run acts on: the stored request and the run tell the same (#30609).
 *
 * <p>
 * The test thread stores the answer through the store, as an answer on another node is stored, and
 * does not give it to the wait of this node. The run has no observer that reads its stored requests
 * (see {@link WaitingRun#startUnobserved(AgentExecution, ApprovalCallback)}): it sees the answer only
 * when its wait ends at the deadline.
 * </p>
 */
public class TestAnswerAtTheDeadline extends BasicTestCase {

	/** The deadline of the approval in these tests. */
	private static final Duration DEADLINE = Duration.ofSeconds(2);

	/** Long enough for a run that is seen waiting to end. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	private static Person anna;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-answers-at-the-deadline");
		}
	}

	/** An approval that was stored before the deadline runs the call, and the row stays approved. */
	public void testAnApprovalStoredBeforeTheDeadlineRunsTheCall() throws Exception {
		try (WaitingRun run = waitingRun()) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			storeAnswer(requestId, ApprovalOutcome.APPROVED.name());
			assertFalse("Precondition: the stored answer has not reached the wait.", run.isDone());

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
			assertEquals("The run must act on the stored approval.", 1, run.toolCalls());
			assertEquals(List.of(ApprovalOutcome.APPROVED), outcomes(run));
			assertRow(requestId, InteractionState.RESOLVED, ApprovalOutcome.APPROVED.name());
		}
	}

	/** A decline that was stored before the deadline declines the call, with its comment. */
	public void testADeclineStoredBeforeTheDeadlineDeclinesTheCall() throws Exception {
		try (WaitingRun run = waitingRun()) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			storeAnswer(requestId, ApprovalOutcome.REJECTED.name() + ": Wrong amount.");
			assertFalse("Precondition: the stored answer has not reached the wait.", run.isDone());

			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
			assertEquals(List.of(ApprovalOutcome.REJECTED), outcomes(run));
			List<AgentEvent.ToolCallDenied> denied = run.events(AgentEvent.ToolCallDenied.class);
			assertEquals(1, denied.size());
			assertTrue(denied.get(0).reason(), denied.get(0).reason().contains("Wrong amount."));
			assertRow(requestId, InteractionState.RESOLVED, ApprovalOutcome.REJECTED.name() + ": Wrong amount.");
		}
	}

	/** Without a stored answer the request times out, in the row and in the run. */
	public void testWithoutAnAnswerTheRequestTimesOut() throws Exception {
		try (WaitingRun run = waitingRun()) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
			assertEquals(List.of(ApprovalOutcome.TIMED_OUT), outcomes(run));
			assertRow(requestId, InteractionState.TIMED_OUT, null);
			assertFalse("A late answer must be refused.",
				Interactions.answer(requestId, anna, new Answer.Approve()));
		}
	}

	/**
	 * Stores the answer of anna as {@link Interactions#answer(String, Person, Answer)} does, without
	 * the delivery to the wait of this node.
	 */
	private static void storeAnswer(String requestId, String resolution) {
		assertTrue("The pending request must take the answer.",
			AgentExecutionStore.getInstance().answerInteraction(requestId, anna, type -> resolution, () -> {
				// No delivery to the wait of this node.
			}));
	}

	/** What the run decided for each approval it asked for. */
	private static List<ApprovalOutcome> outcomes(WaitingRun run) {
		List<ApprovalOutcome> result = new ArrayList<>();
		for (AgentEvent.ApprovalResolved resolved : run.events(AgentEvent.ApprovalResolved.class)) {
			result.add(resolved.outcome());
		}
		return result;
	}

	private static void assertRow(String requestId, InteractionState state, String resolution) {
		InteractionRequest row = WaitingRun.rowById(requestId);
		assertEquals(state.name(), row.getState().getName());
		assertEquals(resolution, row.getResolution());
	}

	/**
	 * A run of anna that waits for the approval of its write tool through the stored approval, with
	 * the deadline of this test.
	 */
	private static WaitingRun waitingRun() {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, anna, "deadline-" + UUID.randomUUID());
		AgentExecution execution =
			store.beginExecution(session, "run-" + UUID.randomUUID(), "worker", null, null, null);
		StoredApprovalCallback stored = new StoredApprovalCallback(new UserInteractionStore());
		ApprovalCallback withDeadline = new ApprovalCallback() {
			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				try (ApprovalWait wait = open(request)) {
					return wait.await();
				}
			}

			@Override
			public ApprovalWait open(ApprovalRequest request) {
				return stored.open(new ApprovalRequest(request.approvalRequestId(), request.toolName(),
					request.toolCallId(), request.arguments(), request.mode(), request.displayReason(), DEADLINE));
			}
		};
		return WaitingRun.startUnobserved(execution, withDeadline);
	}

	/** The suite, on a knowledge base with persons and the execution store. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAnswerAtTheDeadline.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
