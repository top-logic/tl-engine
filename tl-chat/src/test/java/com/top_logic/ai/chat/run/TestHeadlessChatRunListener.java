/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.run.HeadlessChatOutcome.Status;
import com.top_logic.ai.chat.run.Recorder.Ended;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentWorkers;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * The listener of an application on a {@link HeadlessChatRun} hears every approval and question
 * the run and its subagents wait for, also after the run has returned, and every end of one; the
 * application answers through {@link AccountRuns#respond}, and the caller's token stops the run's
 * subagents after the return.
 *
 * <p>
 * The runs go the whole way through the chat to the scripted model. The lead
 * ({@code TestHeadlessLead}) writes a note, which needs an approval, asks a question, or starts the
 * subagent {@code TestHeadlessWorker}, which asks a question.
 * </p>
 */
public class TestHeadlessChatRunListener extends BasicTestCase {

	private static final String LEAD = "TestHeadlessLead";

	private static final String WORKER = "TestHeadlessWorker";

	private static final String VIA = "messenger";

	private static final long TIMEOUT_SECONDS = 30;

	private static Person account;

	private static Person stranger;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("headless-listener-account");
			stranger = TestPerson.createPerson("headless-listener-stranger");
		}
	}

	/**
	 * An approval and a question of the run reach the listener, in order and in a system context;
	 * the first answer counts, from whatever way it comes, and another account answers nothing.
	 */
	public void testApprovalAndQuestionReachTheListener() throws Exception {
		AtomicReference<Thread> runThread = new AtomicReference<>();
		ScriptedModel.install((request, turn) -> {
			runThread.set(Thread.currentThread());
			return switch (turn) {
				case 0 -> List.of(writeNote());
				case 1 -> List.of(askUser());
				default -> List.<ContentPart> of(new TextContent("Done."));
			};
		});
		Recorder recorder = new Recorder();

		CompletableFuture<HeadlessChatOutcome> run = start(request(recorder), new CancellationToken());

		PendingApproval approval = recorder.next(PendingApproval.class);
		assertEquals(NoteTool.WRITE_NOTE, approval.request().toolName());
		assertNull("The run asks itself.", approval.askedBy());
		assertFalse("A request that does not exist is answered.",
			AccountRuns.respond(account, approval.id() + "-unknown", AccountRuns.APPROVED, null, null, VIA));
		assertFalse("Another account answers the request.",
			AccountRuns.respond(stranger, approval.id(), AccountRuns.APPROVED, null, null, VIA));
		assertTrue(AccountRuns.respond(account, approval.id(), AccountRuns.REJECTED, "Not now.", null, VIA));
		assertFalse("A second answer counts.",
			AccountRuns.respond(account, approval.id(), AccountRuns.APPROVED, null, null, VIA));

		Ended rejected = recorder.next(Ended.class);
		assertEquals(approval.id(), rejected.requestId());
		assertEquals(InteractionState.RESOLVED, rejected.answer().state());
		assertEquals(AccountRuns.REJECTED, rejected.answer().response());
		assertEquals("Not now.", rejected.answer().comment());
		assertEquals(VIA, rejected.answer().answeredVia());

		UserInteractionRequest question = recorder.next(UserInteractionRequest.class);
		assertEquals("Which colour?", question.getQuestion());
		assertNull("The run asks itself.", question.getAskedBy());
		assertTrue(AccountRuns.respond(account, question.getId(), "Blue", null, null, AccountRuns.ANSWERED_IN_CHAT));

		Ended answered = recorder.next(Ended.class);
		assertEquals(question.getId(), answered.requestId());
		assertEquals(InteractionState.RESOLVED, answered.answer().state());
		assertEquals("Blue", answered.answer().response());
		assertEquals(AccountRuns.ANSWERED_IN_CHAT, answered.answer().answeredVia());

		assertEquals(Status.COMPLETED, run.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).status());
		recorder.assertCalledOffAndInSystemContext(runThread.get());
	}

	/** A listener that throws changes nothing in the run, and its later calls still arrive. */
	public void testAThrowingListenerChangesNothing() throws Exception {
		ScriptedModel.install((request, turn) -> turn == 0
			? List.of(writeNote())
			: List.<ContentPart> of(new TextContent("Done.")));
		Recorder recorder = new Recorder() {
			@Override
			public void approvalAsked(PendingApproval approval) {
				super.approvalAsked(approval);
				throw new IllegalStateException("The way to the person is down.");
			}
		};

		CompletableFuture<HeadlessChatOutcome> run = start(request(recorder), new CancellationToken());

		PendingApproval approval = recorder.next(PendingApproval.class);
		assertTrue(AccountRuns.respond(account, approval.id(), AccountRuns.APPROVED, null, null, VIA));
		assertEquals(approval.id(), recorder.next(Ended.class).requestId());
		HeadlessChatOutcome outcome = run.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals("Done.", outcome.answer());
	}

	/** Stopping the run through the token while it waits ends the request as cancelled. */
	public void testAStopEndsTheRequestAsCancelled() throws Exception {
		ScriptedModel.install((request, turn) -> List.of(writeNote()));
		Recorder recorder = new Recorder();
		CancellationToken cancel = new CancellationToken();

		CompletableFuture<HeadlessChatOutcome> run = start(request(recorder), cancel);

		PendingApproval approval = recorder.next(PendingApproval.class);
		cancel.cancel();

		Ended stopped = recorder.next(Ended.class);
		assertEquals(approval.id(), stopped.requestId());
		assertEquals(InteractionState.CANCELLED, stopped.answer().state());
		assertEquals(Status.STOPPED, run.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).status());
	}

	/**
	 * A subagent that asks after the run has returned reaches the listener, and the application's
	 * answer reaches the subagent.
	 */
	public void testASubagentAsksAfterTheReturn() throws Exception {
		CountDownLatch returned = new CountDownLatch(1);
		installLeadWithWorker(returned);
		Recorder recorder = new Recorder();

		HeadlessChatOutcome outcome =
			start(request(recorder), new CancellationToken()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		returned.countDown();

		UserInteractionRequest question = recorder.next(UserInteractionRequest.class);
		assertNotNull("The subagent does not say that it asks.", question.getAskedBy());
		assertEquals(WORKER, question.getAskedBy().agentName());
		assertTrue(AccountRuns.respond(account, question.getId(), "Blue", null, null, VIA));

		Ended answered = recorder.next(Ended.class);
		assertEquals(question.getId(), answered.requestId());
		assertEquals(InteractionState.RESOLVED, answered.answer().state());
		assertEquals(VIA, answered.answer().answeredVia());
	}

	/**
	 * A subagent that waits in the queue of its registry until after the run has returned is heard
	 * and answerable like the others.
	 */
	public void testASubagentThatStartsAfterTheReturnIsAnswerable() throws Exception {
		int subagents = SubagentJobRegistry.DEFAULT_MAX_CONCURRENT + 1;
		CountDownLatch returned = new CountDownLatch(1);
		installLeadWithWorker(returned, subagents);
		Recorder recorder = new Recorder();

		HeadlessChatOutcome outcome =
			start(request(recorder), new CancellationToken()).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		// The first subagents wait for this before they ask, so the last one cannot start before.
		returned.countDown();

		Set<String> asked = new HashSet<>();
		int ended = 0;
		while (ended < subagents) {
			Object call = recorder.next(Object.class);
			if (call instanceof UserInteractionRequest question) {
				asked.add(question.getId());
				assertTrue("The question of " + question.getAskedBy() + " cannot be answered.",
					AccountRuns.respond(account, question.getId(), "Blue", null, null, VIA));
			} else {
				Ended end = (Ended) call;
				assertTrue("An end before its request: " + end, asked.contains(end.requestId()));
				assertEquals(InteractionState.RESOLVED, end.answer().state());
				ended++;
			}
		}
		assertEquals(subagents, asked.size());
	}

	/** The token, cancelled after the run has returned, stops a subagent that waits for an answer. */
	public void testTheTokenAfterTheReturnStopsTheSubagent() throws Exception {
		CountDownLatch returned = new CountDownLatch(1);
		installLeadWithWorker(returned);
		Recorder recorder = new Recorder();
		CancellationToken cancel = new CancellationToken();

		HeadlessChatOutcome outcome = start(request(recorder), cancel).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		returned.countDown();
		UserInteractionRequest question = recorder.next(UserInteractionRequest.class);
		cancel.cancel();

		Ended stopped = recorder.next(Ended.class);
		assertEquals(question.getId(), stopped.requestId());
		assertEquals(InteractionState.CANCELLED, stopped.answer().state());
		assertFalse("A stopped request is answered.",
			AccountRuns.respond(account, question.getId(), "Blue", null, null, VIA));
	}

	/** The token stops a subagent after the return also for a run without a listener. */
	public void testTheTokenAfterTheReturnStopsTheSubagentWithoutListener() throws Exception {
		CountDownLatch returned = new CountDownLatch(1);
		installLeadWithWorker(returned);
		CancellationToken cancel = new CancellationToken();

		HeadlessChatOutcome outcome = start(request(null), cancel).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		returned.countDown();
		String sessionId = outcome.session().tHandle().getObjectName().toExternalForm();
		UserInteractionStore store = waitForQuestion(sessionId);
		Recorder recorder = new Recorder();
		store.addListener(recorder);
		String questionId = store.getPendingRequests().get(0).getId();
		cancel.cancel();

		Ended stopped = recorder.next(Ended.class);
		assertEquals(questionId, stopped.requestId());
		assertEquals(InteractionState.CANCELLED, stopped.answer().state());
	}

	/** A listener needs a run that asks the person. */
	public void testAListenerRejectsAutoApprove() {
		try {
			new HeadlessChatRequest(account, "Work on it.", options(), ApprovalMode.AUTO_APPROVE,
				new SessionRecord("Listened", null), new Recorder());
			fail("A listener of a run that asks nobody is accepted.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	/** A listener needs a run recorded in a chat of the person. */
	public void testAListenerRejectsAMissingSession() {
		try {
			new HeadlessChatRequest(account, "Work on it.", options(), ApprovalMode.MANUAL, null, new Recorder());
			fail("A listener of a run without a session is accepted.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	/**
	 * The lead starts the worker and ends; the worker asks its question once the given latch says
	 * that the run has returned.
	 */
	private static void installLeadWithWorker(CountDownLatch returned) {
		installLeadWithWorker(returned, 1);
	}

	/**
	 * The lead starts the given number of workers in one turn and ends; each worker asks its question
	 * once the given latch says that the run has returned.
	 */
	private static void installLeadWithWorker(CountDownLatch returned, int workers) {
		List<ContentPart> spawns = new ArrayList<>();
		for (int n = 0; n < workers; n++) {
			spawns.add(new ToolCall("call-spawn-" + n, "spawn_subagent",
				"{\"agent\": \"" + WORKER + "\", \"task\": \"Ask the person, " + n + ".\"}"));
		}
		ScriptedModel.install((request, turn) -> {
			if (isWorker(request)) {
				if (turn > 0) {
					return List.<ContentPart> of(new TextContent("Answered."));
				}
				try {
					returned.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				return List.of(askUser());
			}
			return turn == 0 ? spawns : List.<ContentPart> of(new TextContent("Started."));
		});
	}

	private static boolean isWorker(ProviderRequest request) {
		return request.systemPrompt() != null && request.systemPrompt().contains("headless worker");
	}

	/** The store of the subagent of the given chat, once it waits for an answer. */
	private static UserInteractionStore waitForQuestion(String sessionId) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (System.nanoTime() < deadline) {
			for (UserInteractionStore store : PendingInteractionRegistry.subagentStores(account, sessionId)) {
				if (!store.getPendingRequests().isEmpty()) {
					return store;
				}
			}
			Thread.sleep(20);
		}
		fail("The subagent did not ask.");
		return null;
	}

	private static ToolCall writeNote() {
		return new ToolCall("call-note", NoteTool.WRITE_NOTE, "{\"text\": \"Remember the milk.\"}");
	}

	private static ToolCall askUser() {
		return new ToolCall("call-ask", "askUser",
			"{\"question\": \"Which colour?\", \"header\": \"Colour\", \"type\": \"text\"}");
	}

	private static HeadlessChatRequest request(Recorder listener) {
		return new HeadlessChatRequest(account, "Work on it.", options(), ApprovalMode.MANUAL,
			new SessionRecord("Listened", null), listener);
	}

	private static ChatRunOptions options() {
		return new ChatRunOptions(LEAD, null, false, List.of());
	}

	/** Runs the request on a thread of its own, as an application does. */
	private static CompletableFuture<HeadlessChatOutcome> start(HeadlessChatRequest request,
			CancellationToken cancel) {
		CompletableFuture<HeadlessChatOutcome> result = new CompletableFuture<>();
		Thread caller = new Thread(() -> {
			try {
				result.complete(HeadlessChatRun.run(request, cancel));
			} catch (RuntimeException | AssertionError ex) {
				result.completeExceptionally(ex);
			}
		}, "TestHeadlessChatRunListener-caller");
		caller.setDaemon(true);
		caller.start();
		return result;
	}

	/** The services of a chat run on the scripted model, with its subagents. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestHeadlessChatRunListener.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				SubagentWorkers.Module.INSTANCE));
	}
}
