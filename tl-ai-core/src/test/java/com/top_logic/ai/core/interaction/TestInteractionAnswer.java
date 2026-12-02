/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalOutcome;
import com.top_logic.ai.core.agent.approval.StoredApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.RunInfoBinding;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.AskUserTool;
import com.top_logic.ai.tool.api.RunInfo;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * The one way to answer what a run asks: only the addressed account answers, the first answer counts,
 * and an answer reaches the run wherever it waits (#30609).
 *
 * <p>
 * The run is recorded and waits on a thread of its own; the test thread plays the person and
 * answers through {@link Interactions#answer(String, Person, Answer)}, as every channel does.
 * </p>
 */
public class TestInteractionAnswer extends BasicTestCase {

	/** Long enough that a run that waits for it is seen waiting. */
	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	/** A wait that ends in time for a test that does not answer. */
	private static final Duration SHORT_WAIT = Duration.ofSeconds(2);

	private static Person anna;

	private static Person ben;

	/** An agent account, whose responsible person is {@link #cora}. */
	private static Person robot;

	private static Person cora;

	private AgentExecutionStore _store;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-answers");
			ben = TestPerson.createPerson("ben-may-not-answer");
			robot = TestPerson.createPerson("robot-asks");
			cora = TestPerson.createPerson("cora-answers-for-robot");
			ThreadContext.inSystemContext(TestInteractionAnswer.class, () -> {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
					robot.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, cora);
					tx.commit();
				}
			});
		}
		_store = AgentExecutionStore.getInstance();
	}

	/** The person the request is addressed to approves, and the run calls the tool. */
	public void testTheAddressedPersonApproves() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertTrue(Interactions.answer(requestId, anna, new Answer.Approve()));

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
			assertEquals(1, run.toolCalls());
			assertEquals("APPROVED", row(requestId).getResolution());
		}
	}

	/** Another account cannot answer: the run still waits, and the request is still open. */
	public void testAnotherAccountIsRefused() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertFalse(Interactions.answer(requestId, ben, new Answer.Approve()));

			Thread.sleep(SHORT_WAIT.toMillis());
			assertFalse("The run must still wait.", run.isDone());
			assertEquals(0, run.toolCalls());
			assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());
			assertTrue("The addressed person still answers.",
				Interactions.answer(requestId, anna, new Answer.Approve()));
			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
		}
	}

	/**
	 * A locked account answers nothing, also when a channel names it for its request: the run still
	 * waits. The account answers again when the lock is lifted.
	 */
	public void testALockedAccountIsRefused() throws Exception {
		Person locked = TestPerson.createPerson("locked-answers-" + UUID.randomUUID());
		try (WaitingRun run = waitingRun(locked, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			setLocked(locked, true);

			assertFalse(Interactions.answer(requestId, locked, new Answer.Approve()));

			Thread.sleep(SHORT_WAIT.toMillis());
			assertFalse("The run must still wait.", run.isDone());
			assertEquals(0, run.toolCalls());
			assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());

			setLocked(locked, false);
			assertTrue(Interactions.answer(requestId, locked, new Answer.Approve()));
			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
		}
	}

	private static void setLocked(Person account, boolean locked) {
		ThreadContext.inSystemContext(TestInteractionAnswer.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				account.setLocked(locked);
				tx.commit();
			}
		});
	}

	/** The first answer counts; a second one is refused and changes nothing. */
	public void testOnlyTheFirstAnswerCounts() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertTrue(Interactions.answer(requestId, anna, new Answer.Approve()));
			assertFalse(Interactions.answer(requestId, anna, new Answer.Decline("Too late.")));

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
			assertEquals(1, run.toolCalls());
			assertEquals("APPROVED", row(requestId).getResolution());
		}
	}

	/** An answer after the wait ran out is refused, and the request stays timed out. */
	public void testALateAnswerIsRefused() throws Exception {
		String requestId;
		try (WaitingRun run = waitingRun(anna, SHORT_WAIT)) {
			requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
		}

		assertFalse(Interactions.answer(requestId, anna, new Answer.Approve()));

		assertEquals(InteractionState.TIMED_OUT.name(), row(requestId).getState().getName());
	}

	/** A decline with a comment reaches the model as the reason why the call did not run. */
	public void testTheCommentOfADeclineReachesTheModel() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertTrue(Interactions.answer(requestId, anna, new Answer.Decline("Wrong amount.")));

			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
			List<AgentEvent.ToolCallDenied> denied = run.events(AgentEvent.ToolCallDenied.class);
			assertEquals(1, denied.size());
			assertTrue(denied.get(0).reason(), denied.get(0).reason().contains("Wrong amount."));
		}
	}

	/** The run of an agent account is answered by its responsible person, and by nobody else. */
	public void testTheResponsiblePersonAnswersARunOfAnAgentAccount() throws Exception {
		try (WaitingRun run = waitingRun(robot, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertEquals(cora, row(requestId).getResponder());
			assertFalse(Interactions.answer(requestId, robot, new Answer.Approve()));
			assertFalse(Interactions.answer(requestId, ben, new Answer.Approve()));
			assertTrue(Interactions.answer(requestId, cora, new Answer.Approve()));

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
		}
	}

	/** A question gets the reply of its person. */
	public void testAReplyAnswersAQuestion() throws Exception {
		AgentExecution execution = execution(anna);
		CompletableFuture<String> asked = ask(execution);
		String requestId = WaitingRun.awaitRowOf(execution, LONG_WAIT).getRequestId();

		assertTrue(Interactions.answer(requestId, anna, new Answer.Reply("Nordics", null)));

		assertEquals("Nordics", asked.get(LONG_WAIT.toMillis(), TimeUnit.MILLISECONDS));
	}

	/**
	 * An answer never comes from a run: code that a tool call of a run, a background run or an MCP
	 * request executes answers nothing, also for the person of the run. The person herself answers.
	 */
	public void testAnAnswerFromCodeOfARunIsRefused() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			Tool approving = ToolStubs.builder("approveTheRequest").mode(ToolMode.READ)
				.execute((args, context) -> ToolResult.of(
					String.valueOf(Interactions.answer(requestId, anna, new Answer.Approve()))))
				.build();

			assertEquals("A tool of a run.", "false", ToolExecutions.execute(approving, Map.of(),
				new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE)).text());
			try (RunSecurityBinding.Binding background =
				RunSecurityBinding.bind(SecurityContext.UNRESTRICTED.withBackgroundCeiling())) {
				assertFalse("A background run, an MCP request.",
					Interactions.answer(requestId, anna, new Answer.Approve()));
			}
			try (RunInfoBinding.Binding known = RunInfoBinding.bind(
				new RunInfo("run-" + UUID.randomUUID(), null, "worker", null, null, null, 0, null))) {
				assertFalse("Code that names a run.", Interactions.answer(requestId, anna, new Answer.Approve()));
			}
			assertEquals(0, run.toolCalls());
			assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());

			assertTrue(Interactions.answer(requestId, anna, new Answer.Approve()));
			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
		}
	}

	/** A reply without text and without own words says nothing and is refused; the question still waits. */
	public void testAnEmptyReplyIsRefused() throws Exception {
		AgentExecution execution = execution(anna);
		CompletableFuture<String> asked = ask(execution);
		String requestId = WaitingRun.awaitRowOf(execution, LONG_WAIT).getRequestId();

		assertFalse(Interactions.answer(requestId, anna, new Answer.Reply("  ", null)));
		assertFalse(Interactions.answer(requestId, anna, new Answer.Reply(null, " ")));
		assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());

		assertTrue(Interactions.answer(requestId, anna, new Answer.Reply("", "Only in my own words.")));
		assertTrue(asked.get(LONG_WAIT.toMillis(), TimeUnit.MILLISECONDS).contains("Only in my own words."));
	}

	/**
	 * What a run asks its calling agent over A2A is answered by that agent, never by a person through
	 * this way: an account that also signs in may not answer it here.
	 */
	public void testARequestOfACallingAgentIsRefused() throws Exception {
		AgentExecution execution = execution(anna);
		String requestId = "a2a-" + UUID.randomUUID();
		_store.createInteraction(execution, new NewInteraction(InteractionType.QUESTION, requestId, "Asked",
			"Which one?", null, null, false, InteractionResponderKind.A2A_CALLER, null));

		assertFalse(Interactions.answer(requestId, anna, new Answer.Reply("This one.", null)));
		assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());
	}

	/**
	 * A reply never answers an approval: a reply with the text {@code APPROVED} is refused, the call
	 * does not run, and the request still waits.
	 */
	public void testAReplyDoesNotAnswerAnApproval() throws Exception {
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertFalse(Interactions.answer(requestId, anna, new Answer.Reply("APPROVED", null)));

			Thread.sleep(500);
			assertFalse("The run must still wait.", run.isDone());
			assertEquals(0, run.toolCalls());
			assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());
			assertTrue(Interactions.answer(requestId, anna, new Answer.Decline(null)));
			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
		}
	}

	/** An approval never answers a question: it is refused, and the question still waits. */
	public void testAnApprovalDoesNotAnswerAQuestion() throws Exception {
		AgentExecution execution = execution(anna);
		CompletableFuture<String> asked = ask(execution);
		String requestId = WaitingRun.awaitRowOf(execution, LONG_WAIT).getRequestId();

		assertFalse(Interactions.answer(requestId, anna, new Answer.Approve()));
		assertFalse(Interactions.answer(requestId, anna, new Answer.ApproveForConversation()));

		assertFalse(asked.isDone());
		assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());
		assertTrue(Interactions.answer(requestId, anna, new Answer.Reply("Nordics", null)));
		assertEquals("Nordics", asked.get(LONG_WAIT.toMillis(), TimeUnit.MILLISECONDS));
	}

	/**
	 * A request of a run that does not run any more takes no answer, also when its row is still
	 * pending: the answer would reach nobody.
	 */
	public void testARequestOfARunThatEndedIsRefused() throws Exception {
		AgentExecution execution = execution(anna);
		String requestId = "ended-" + UUID.randomUUID();
		_store.createInteraction(execution, new NewInteraction(InteractionType.QUESTION, requestId, "Asked",
			"Which one?", null, null, false, InteractionResponderKind.PERSON, null));
		// The run ended without the cancel of its requests that the end of a run brings.
		inOwnTransaction(() -> execution.setStatus(TlAiExecutionFactory.getCOMPLETEExecutionStatusClassifier()));

		assertFalse(Interactions.answer(requestId, anna, new Answer.Reply("This one.", null)));
		assertEquals(InteractionState.PENDING.name(), row(requestId).getState().getName());
	}

	/**
	 * Of two answers that two nodes store at the same moment, the one committed first counts. The
	 * other is refused like every other refusal, with <code>false</code> and without an error, and the
	 * row holds the first one.
	 *
	 * <p>
	 * One node plays both: the other node commits its answer between the read of this answer and its
	 * commit, so the knowledge base refuses the commit of this one.
	 * </p>
	 */
	public void testTheAnswerThatLosesTheCommitIsRefused() throws Exception {
		AgentExecution execution = execution(anna);
		String requestId = "race-" + UUID.randomUUID();
		_store.createInteraction(execution, new NewInteraction(InteractionType.APPROVAL, requestId,
			WaitingRun.TOOL, WaitingRun.REASON, "{}", ToolMode.DATA_WRITE, false, InteractionResponderKind.PERSON,
			null));
		String otherAnswer = StoredApprovalCallback.rejection("Not this one.");

		boolean taken = _store.answerInteraction(requestId, anna, type -> {
			commitAsAnotherNode(requestId, otherAnswer);
			return ApprovalOutcome.APPROVED.name();
		}, () -> fail("A refused answer must not reach a wait."));

		assertFalse(taken);
		assertEquals(InteractionState.RESOLVED.name(), row(requestId).getState().getName());
		assertEquals(otherAnswer, row(requestId).getResolution());
	}

	/** Each channel is told of the answer, so that it takes the request away. */
	public void testTheChannelsAreToldOfTheAnswer() throws Exception {
		List<String> resolved = new CopyOnWriteArrayList<>();
		AgentExecutionStore.ChangeListener listener = new AgentExecutionStore.ChangeListener() {
			@Override
			public void onAgentDataChanged(Person owner) {
				// Not what this test asks about.
			}

			@Override
			public void onInteractionResolved(Person responder, String requestId, String outcome) {
				resolved.add(responder.getName() + " " + requestId + " " + outcome);
			}
		};
		_store.addChangeListener(listener);
		try (WaitingRun run = waitingRun(anna, LONG_WAIT)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertTrue(Interactions.answer(requestId, anna, new Answer.Approve()));

			assertEquals(List.of(anna.getName() + " " + requestId + " APPROVED"), resolved);
			run.await(LONG_WAIT);
		} finally {
			_store.removeChangeListener(listener);
		}
	}

	/** A run of the given account that waits for the approval of its write tool. */
	private static WaitingRun waitingRun(Person account, Duration wait) {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, account,
			"answer-" + UUID.randomUUID());
		return WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), wait), null);
	}

	/** A recorded run in a conversation of the given owner. */
	private AgentExecution execution(Person owner) {
		AgentSession session = _store.createSession(SessionKind.CHAT, owner, "answer-" + UUID.randomUUID());
		return _store.beginExecution(session, "run-" + UUID.randomUUID(), "worker", null, null, null);
	}

	/** Asks a free-text question in the given run, on a thread of its own, as a tool call does. */
	private static CompletableFuture<String> ask(AgentExecution execution) {
		ToolContext context = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE);
		context.executionHandle().set(execution);
		UserInteractionStore store = new UserInteractionStore();
		CompletableFuture<String> answer = new CompletableFuture<>();
		Thread asking = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(TestInteractionAnswer.class, () -> {
					try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
						answer.complete(new AskUserTool().askUser("Which region?", "Clarify", "text", null,
							Boolean.FALSE, context));
					}
				});
			} catch (Throwable ex) {
				answer.completeExceptionally(ex);
			}
		}, "TestInteractionAnswer-agent");
		asking.setDaemon(true);
		asking.start();
		return answer;
	}

	/** Runs the given change in a transaction of a system interaction at the current state. */
	private static void inOwnTransaction(Runnable change) {
		ThreadContext.inSystemContext(TestInteractionAnswer.class, () -> {
			HistoryUtils.updateSessionRevision();
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				change.run();
				tx.commit();
			}
		});
	}

	/**
	 * Stores the given answer as another node stores it: on a thread of its own, in a commit of its
	 * own, and waits for that commit.
	 */
	private static void commitAsAnotherNode(String requestId, String resolution) {
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread otherNode = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(TestInteractionAnswer.class, () -> {
					InteractionRequest stored = WaitingRun.rowById(requestId);
					try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
						stored.setState(TlAiExecutionFactory.getRESOLVEDInteractionStateClassifier());
						stored.setResolution(resolution);
						tx.commit();
					}
				});
			} catch (Throwable ex) {
				failure.set(ex);
			}
		}, "TestInteractionAnswer-other-node");
		otherNode.start();
		try {
			otherNode.join(LONG_WAIT.toMillis());
		} catch (InterruptedException ex) {
			throw new AssertionError(ex);
		}
		if (failure.get() != null) {
			throw new AssertionError("The other node could not store its answer.", failure.get());
		}
	}

	/** The stored request with the given id, read at the current state of the database. */
	private static InteractionRequest row(String requestId) {
		return WaitingRun.rowById(requestId);
	}

	/**
	 * The suite, on a knowledge base with persons, the execution store and the scheduler that polls the
	 * rows of a waiting run.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestInteractionAnswer.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
