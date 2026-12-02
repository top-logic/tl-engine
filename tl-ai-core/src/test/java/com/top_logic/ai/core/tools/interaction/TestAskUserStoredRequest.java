/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.interaction;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.InteractionAsker;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.util.model.ModelService;

/**
 * A question of {@code askUser} is stored and addressed before anybody can see it, and its row holds
 * the shape of the question (#30609).
 */
public class TestAskUserStoredRequest extends BasicTestCase {

	/** Nobody answers in these tests; the question ends in time. */
	private static final Duration WAIT = Duration.ofSeconds(2);

	private static final String OPTIONS = "[\"Monthly\", \"Yearly\"]";

	private static Person anna;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-is-asked-a-question");
		}
	}

	/**
	 * When a channel can see the question in the store of the run, its row is stored: an answer that
	 * comes at once finds it.
	 */
	public void testTheQuestionIsStoredBeforeItIsShown() throws Exception {
		List<Boolean> storedWhenShown = new CopyOnWriteArrayList<>();
		UserInteractionStore store = new UserInteractionStore() {
			@Override
			public UserInteractionRequest createRequest(String requestId, String question, String header,
					String type, String options, boolean multiSelect) {
				UserInteractionRequest request =
					super.createRequest(requestId, question, header, type, options, multiSelect);
				storedWhenShown.add(Boolean.valueOf(WaitingRun.isPendingFor(anna, request.getId())));
				return request;
			}
		};

		ask(executionOf(anna), store, "text", null, false);

		assertEquals("The question must be stored for its person when it can be seen.",
			List.of(Boolean.TRUE), storedWhenShown);
	}

	/**
	 * The row of a choice holds its options, whether it takes several answers, who asks, and that a
	 * person answers it: a channel that does not hold the waiting run draws the card from the row
	 * alone.
	 */
	public void testAChoiceRowHoldsItsShape() throws Exception {
		AgentExecution execution = executionOf(anna);

		ask(execution, new UserInteractionStore(new InteractionAsker("sa-1", "researcher")), "choice", OPTIONS,
			true);

		List<InteractionRequest> rows = WaitingRun.rowsOf(execution);
		assertEquals(1, rows.size());
		InteractionRequest row = rows.get(0);
		assertEquals(anna, row.getResponder());
		assertEquals(OPTIONS, row.getPayload());
		assertEquals(Boolean.TRUE, row.tValueByName("multiSelect"));
		assertEquals("sa-1", row.tValueByName("askedBySubagent"));
		assertEquals("researcher", row.tValueByName("askedByAgent"));
		assertEquals("PERSON", ((TLClassifier) row.tValueByName("responderKind")).getName());
	}

	/**
	 * A run whose conversation has no owner has nobody to ask: the question is answered at once with
	 * what an unattended run is told, and nothing is stored.
	 */
	public void testARunWithoutOwnerIsNotAsked() throws Exception {
		AgentExecution execution = executionOf(null);
		UserInteractionStore store = new UserInteractionStore();

		long started = System.currentTimeMillis();
		String answer = ask(execution, store, "text", null, false);

		assertEquals(AskUserTool.NOBODY_TO_ASK, answer);
		assertTrue("The question must not wait for an answer nobody can give.",
			System.currentTimeMillis() - started < WAIT.toMillis());
		assertEquals(List.of(), WaitingRun.rowsOf(execution));
	}

	/**
	 * A reply that is stored before the deadline of the question, but reaches the waiting question only
	 * after it, is what {@code askUser} returns: the stored request and the run tell the same.
	 *
	 * <p>
	 * The test thread stores the reply through the store, as a reply on another node is stored, and
	 * does not give it to the wait of this node. The question is asked without a run around it, so no
	 * observer of a run reads the stored reply either.
	 * </p>
	 */
	public void testAReplyStoredBeforeTheDeadlineIsUsed() throws Exception {
		AgentExecution execution = executionOf(anna);
		CompletableFuture<String> asked = startAsking(execution, new UserInteractionStore(), "text", null, false);
		String requestId = awaitRow(execution).getRequestId();

		assertTrue("The pending question must take the reply.",
			AgentExecutionStore.getInstance().answerInteraction(requestId, anna, type -> "Every month."));
		assertFalse("Precondition: the stored reply has not reached the wait.", asked.isDone());

		assertEquals("Every month.", answerOf(asked));
		InteractionRequest row = WaitingRun.rowById(requestId);
		assertEquals(InteractionState.RESOLVED.name(), row.getState().getName());
		assertEquals("Every month.", row.getResolution());
	}

	/** A recorded run in a conversation of the given owner. */
	private static AgentExecution executionOf(Person owner) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(owner == null ? SessionKind.BACKGROUND : SessionKind.CHAT,
			owner, "askuser-stored");
		return store.beginExecution(session, "run-" + UUID.randomUUID(), "worker", null, null, null);
	}

	/**
	 * Asks on a thread of its own, as a tool call of the run does, with the given store bound, and
	 * returns what the model is told.
	 */
	private static String ask(AgentExecution execution, UserInteractionStore store, String type, String options,
			boolean multiSelect) throws Exception {
		return answerOf(startAsking(execution, store, type, options, multiSelect));
	}

	/**
	 * Asks as {@link #ask(AgentExecution, UserInteractionStore, String, String, boolean)} does,
	 * without waiting for the answer.
	 */
	private static CompletableFuture<String> startAsking(AgentExecution execution, UserInteractionStore store,
			String type, String options, boolean multiSelect) {
		ToolContext context = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE);
		context.executionHandle().set(execution);
		AskUserTool tool = new AskUserTool(() -> WAIT);
		CompletableFuture<String> answer = new CompletableFuture<>();
		Thread asking = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(TestAskUserStoredRequest.class, () -> {
					try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
						answer.complete(tool.askUser("How often?", "Schedule", type, options,
							Boolean.valueOf(multiSelect), context));
					}
				});
			} catch (Throwable ex) {
				answer.completeExceptionally(ex);
			}
		}, "TestAskUserStoredRequest-agent");
		asking.setDaemon(true);
		asking.start();
		return answer;
	}

	/** What the model is told, once the question ended. */
	private static String answerOf(CompletableFuture<String> asked) throws Exception {
		return asked.get(WAIT.toMillis() + TimeUnit.SECONDS.toMillis(20), TimeUnit.MILLISECONDS);
	}

	/** The one stored request of the given run, once it is stored. */
	private static InteractionRequest awaitRow(AgentExecution execution) throws InterruptedException {
		long deadline = System.currentTimeMillis() + WAIT.toMillis();
		while (System.currentTimeMillis() < deadline) {
			List<InteractionRequest> rows = WaitingRun.rowsOf(execution);
			if (!rows.isEmpty()) {
				return rows.get(0);
			}
			Thread.sleep(20);
		}
		throw new AssertionError("The question was never stored.");
	}

	/** The suite, on a knowledge base with persons and the execution store. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestAskUserStoredRequest.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
