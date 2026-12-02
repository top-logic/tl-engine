/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.interaction;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionResponderKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionType;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.WaitingRun;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.AskUserTool;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The TL-Script functions {@code aiInteractionsWaiting()} and {@code aiInteractionAnswer(...)}: an
 * account lists and answers only the requests addressed to it, through the one way to answer.
 *
 * <p>
 * The scripts are evaluated for an account with the security checks on, as a view of the
 * application evaluates them, with the shipped access policy for conversations.
 * </p>
 */
public class TestInteractionScriptFunctions extends BasicTestCase {

	private static final String WAITING = "aiInteractionsWaiting()";

	private static final String ANSWER = "r -> a -> c -> aiInteractionAnswer($r, $a, $c)";

	private static final Duration LONG_WAIT = Duration.ofSeconds(30);

	private static final Duration SHORT_WAIT = Duration.ofSeconds(2);

	private static Person anna;

	private static Person ben;

	/** An agent account, whose responsible person is {@link #cora}. */
	private static Person robot;

	private static Person cora;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna != null) {
			return;
		}
		anna = TestPerson.createPerson("script-answers-anna");
		ben = TestPerson.createPerson("script-answers-ben");
		robot = TestPerson.createPerson("script-answers-robot");
		cora = TestPerson.createPerson("script-answers-cora");
		ThreadContext.inSystemContext(TestInteractionScriptFunctions.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				robot.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				robot.tUpdateByName(Person.RESPONSIBLE_PERSON_ATTR, cora);
				tx.commit();
			}
		});
	}

	/**
	 * Each account lists only the requests addressed to it; a request that the calling agent of an
	 * A2A run answers is not listed.
	 */
	public void testAnAccountListsOnlyItsRequests() throws Exception {
		try (WaitingRun ofAnna = waitingRun(anna); WaitingRun ofBen = waitingRun(ben)) {
			String annasRequest = ofAnna.awaitAnnouncedApproval(LONG_WAIT);
			String bensRequest = ofBen.awaitAnnouncedApproval(LONG_WAIT);
			String callerRequest = storeA2ARequest(anna);

			List<String> listed = requestIds(evalAs(anna, WAITING));
			assertTrue(listed.toString(), listed.contains(annasRequest));
			assertFalse("A request of another account.", listed.contains(bensRequest));
			assertFalse("A request that the calling agent answers.", listed.contains(callerRequest));
		}
	}

	/** The addressed account approves in a script, and the run calls the tool. */
	public void testTheAddressedAccountApproves() throws Exception {
		try (WaitingRun run = waitingRun(anna)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			InteractionRequest row = waitingRow(anna, requestId);

			assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, row, "APPROVED", null));

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
			assertEquals(1, run.toolCalls());
			assertEquals("APPROVED", WaitingRun.rowById(requestId).getResolution());
		}
	}

	/** A script of another account cannot answer: the run still waits, and the request is open. */
	public void testAnotherAccountCannotAnswer() throws Exception {
		try (WaitingRun run = waitingRun(anna)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertEquals(Boolean.FALSE, evalAs(ben, ANSWER, requestId, "APPROVED", null));

			Thread.sleep(SHORT_WAIT.toMillis());
			assertFalse("The run must still wait.", run.isDone());
			assertEquals(InteractionState.PENDING.name(), WaitingRun.rowById(requestId).getState().getName());
			assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "APPROVED", null));
			run.await(LONG_WAIT);
		}
	}

	/** A decline takes the comment as its reason, and the call does not run. */
	public void testADeclineKeepsItsReason() throws Exception {
		try (WaitingRun run = waitingRun(anna)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "REJECTED", "Not this event."));

			run.await(LONG_WAIT);
			assertEquals(0, run.toolCalls());
			assertEquals("REJECTED: Not this event.", WaitingRun.rowById(requestId).getResolution());
		}
	}

	/** An approval takes no other text: a reply to an approval is refused, and the run still waits. */
	public void testAnApprovalTakesNoReply() throws Exception {
		try (WaitingRun run = waitingRun(anna)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertEquals(Boolean.FALSE, evalAs(anna, ANSWER, requestId, "Sure, go ahead.", null));

			assertEquals(InteractionState.PENDING.name(), WaitingRun.rowById(requestId).getState().getName());
			assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "APPROVED", null));
			run.await(LONG_WAIT);
		}
	}

	/** The request decides how the text is read: a question answered with "APPROVED" gets that word. */
	public void testAQuestionTakesTheTextAsItsAnswer() throws Exception {
		AgentExecution execution = execution(anna);
		CompletableFuture<String> asked = ask(execution);
		String requestId = WaitingRun.awaitRowOf(execution, LONG_WAIT).getRequestId();

		assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "APPROVED", null));

		assertEquals("APPROVED", asked.get(LONG_WAIT.toMillis(), TimeUnit.MILLISECONDS));
	}

	/** The responsible person of an agent account lists and answers what a run of the account asks. */
	public void testTheResponsiblePersonAnswersForTheAgentAccount() throws Exception {
		try (WaitingRun run = waitingRun(robot)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);

			assertTrue(requestIds(evalAs(cora, WAITING)).contains(requestId));
			assertEquals(Boolean.TRUE, evalAs(cora, ANSWER, requestId, "APPROVED", null));

			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
			assertEquals(1, run.toolCalls());
		}
	}

	/**
	 * A script that a run executes, as the script of a tool or of {@code query} is, neither lists the
	 * requests of the person nor answers one: a run cannot approve its own calls or read the other
	 * conversations of its person. Outside the run, the person does both.
	 */
	public void testAScriptOfARunNeitherListsNorAnswers() throws Exception {
		try (WaitingRun run = waitingRun(anna)) {
			String requestId = run.awaitAnnouncedApproval(LONG_WAIT);
			Tool script = ToolStubs.builder("runScript").mode(ToolMode.READ)
				.execute((args, context) -> ToolResult.of(String.valueOf(
					TLScriptExecutor.compile((String) args.get("script")).executeWith(Args.some(requestId)))))
				.build();

			assertEquals("[]", inRunOf(anna, script, "x -> aiInteractionsWaiting().map(r -> $r.get(`tl.ai.execution:InteractionRequest#requestId`))"));
			assertEquals("false", inRunOf(anna, script, "id -> aiInteractionAnswer($id, 'APPROVED', null)"));
			assertEquals(InteractionState.PENDING.name(), WaitingRun.rowById(requestId).getState().getName());

			assertTrue(requestIds(evalAs(anna, WAITING)).contains(requestId));
			assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "APPROVED", null));
			assertEquals(StopReason.COMPLETE, run.await(LONG_WAIT).result().stopReason());
		}
	}

	/** A reply without text and without own words is refused; the question still waits. */
	public void testAnEmptyReplyIsRefused() throws Exception {
		AgentExecution execution = execution(anna);
		CompletableFuture<String> asked = ask(execution);
		String requestId = WaitingRun.awaitRowOf(execution, LONG_WAIT).getRequestId();

		assertEquals(Boolean.FALSE, evalAs(anna, ANSWER, requestId, " ", ""));
		assertEquals(InteractionState.PENDING.name(), WaitingRun.rowById(requestId).getState().getName());
		assertEquals(Boolean.TRUE, evalAs(anna, ANSWER, requestId, "Nordics", null));
		assertEquals("Nordics", asked.get(LONG_WAIT.toMillis(), TimeUnit.MILLISECONDS));
	}

	/**
	 * Executes the given tool with the given script as a tool call of a run of the given account,
	 * with the security checks on: the context of the run is bound, as for every tool call.
	 */
	private static String inRunOf(Person account, Tool tool, String script) {
		HistoryUtils.updateSessionRevision();
		return ThreadContext.<String, RuntimeException, RuntimeException> withSecurityChecks(true,
			() -> TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(account,
				() -> ToolExecutions.execute(tool, Map.of("script", script),
					new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE)).text()));
	}

	/** A run of the given account that waits for the approval of its write tool. */
	private static WaitingRun waitingRun(Person account) {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, account,
			"script-answer-" + UUID.randomUUID());
		return WaitingRun.start(session, WaitingRun.waitingIn(new UserInteractionStore(), LONG_WAIT), null);
	}

	/** A recorded run in a conversation of the given owner. */
	private static AgentExecution execution(Person owner) {
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.CHAT, owner, "script-answer-" + UUID.randomUUID());
		return store.beginExecution(session, "run-" + UUID.randomUUID(), "worker", null, null, null);
	}

	/** Stores a question that the calling agent of an A2A run answers, addressed to the given owner. */
	private static String storeA2ARequest(Person owner) {
		String requestId = "a2a-" + UUID.randomUUID();
		AgentExecutionStore.getInstance().createInteraction(execution(owner), new NewInteraction(
			InteractionType.QUESTION, requestId, "Clarify", "Which region?", null, null, false,
			InteractionResponderKind.A2A_CALLER, null));
		return requestId;
	}

	/** Asks a free-text question in the given run, on a thread of its own, as a tool call does. */
	private static CompletableFuture<String> ask(AgentExecution execution) {
		ToolContext context = new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE);
		context.executionHandle().set(execution);
		UserInteractionStore store = new UserInteractionStore();
		CompletableFuture<String> answer = new CompletableFuture<>();
		Thread asking = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(TestInteractionScriptFunctions.class, () -> {
					try (UserInteractionStoreBinding.Binding binding = UserInteractionStoreBinding.bind(store)) {
						answer.complete(new AskUserTool().askUser("Which region?", "Clarify", "text", null,
							Boolean.FALSE, context));
					}
				});
			} catch (Throwable ex) {
				answer.completeExceptionally(ex);
			}
		}, "TestInteractionScriptFunctions-agent");
		asking.setDaemon(true);
		asking.start();
		return answer;
	}

	/** The listed row of the given request, as a view holds it. */
	private static InteractionRequest waitingRow(Person account, String requestId) {
		for (Object row : asCollection(evalAs(account, WAITING))) {
			if (row instanceof InteractionRequest request && requestId.equals(request.getRequestId())) {
				return request;
			}
		}
		throw new AssertionError("The request is not listed for " + account.getName() + ".");
	}

	private static List<String> requestIds(Object rows) {
		List<String> ids = new ArrayList<>();
		for (Object row : asCollection(rows)) {
			ids.add(((InteractionRequest) row).getRequestId());
		}
		return ids;
	}

	private static Collection<?> asCollection(Object value) {
		if (value == null) {
			return List.of();
		}
		return value instanceof Collection<?> collection ? collection : List.of(value);
	}

	/** Evaluates the given script for the given account, with the security checks on. */
	private static Object evalAs(Person account, String script, Object... args) {
		HistoryUtils.updateSessionRevision();
		return ThreadContext.<Object, RuntimeException, RuntimeException> withSecurityChecks(true,
			() -> TLContextManager.<Object, RuntimeException, RuntimeException> inPersonContext(account,
				() -> TLScriptExecutor.compile(script).executeWith(Args.some(args))));
	}

	/**
	 * The suite, on a knowledge base with persons, the shipped access policy for conversations, the
	 * execution store and the scheduler that polls the rows of a waiting run.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestInteractionScriptFunctions.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE));
	}
}
