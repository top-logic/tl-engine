/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.run.HeadlessChatOutcome.Status;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A {@link HeadlessChatRun} sends its message as its account, records the run in a chat session
 * if asked to, and tells how the run ended.
 *
 * <p>
 * The runs go the whole way through the chat to the scripted model.
 * </p>
 */
public class TestHeadlessChatRun extends BasicTestCase {

	/** An agent on the scripted model without a limit of its own. */
	private static final String AGENT = "TestChatPlanner";

	/** An agent on the scripted model that may take one turn only. */
	private static final String TURN_LIMITED_AGENT = "TestTurnLimitedAgent";

	private static final long TIMEOUT_SECONDS = 60;

	private static final String ANSWER = "Done.";

	private static final String FAILURE = "Scripted provider failure.";

	private static Person account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("headless-run-account");
		}
	}

	/** A recorded run creates a session of its account, with the requested title and subject. */
	public void testRecordedRun() throws Exception {
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent(ANSWER)));
		AgentSession subject = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, account,
			"headless-run-subject");
		HistoryUtils.updateSessionRevision();
		int before = ChatHistoryService.getSessionsForUser(account).size();

		HeadlessChatOutcome outcome =
			HeadlessChatRun.run(request(AGENT, new SessionRecord("Nightly report", subject)), new CancellationToken());

		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals(StopReason.COMPLETE, outcome.stopReason());
		assertEquals(ANSWER, outcome.answer());
		assertNull(outcome.problem());

		HistoryUtils.updateSessionRevision();
		List<TLObject> sessions = ChatHistoryService.getSessionsForUser(account);
		assertEquals("The run gets a session of its own.", before + 1, sessions.size());
		AgentSession recorded = (AgentSession) outcome.session();
		assertNotNull("The outcome does not name the recorded session.", recorded);
		assertTrue(sessions.contains(recorded));
		assertEquals(account, recorded.tValueByName("owner"));
		assertEquals("Nightly report", recorded.tValueByName("title"));
		assertEquals(subject, recorded.getSubject());
	}

	/** A run without a session record leaves no session behind. */
	public void testUnrecordedRun() throws Exception {
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent(ANSWER)));
		int before = ChatHistoryService.getSessionsForUser(account).size();

		HeadlessChatOutcome outcome = HeadlessChatRun.run(request(AGENT, null), new CancellationToken());

		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals(ANSWER, outcome.answer());
		assertNull(outcome.session());
		HistoryUtils.updateSessionRevision();
		assertEquals(before, ChatHistoryService.getSessionsForUser(account).size());
	}

	/**
	 * Cancelling the caller's token while the model works stops the run through the run's own
	 * token.
	 */
	public void testCancelStopsTheRun() throws Exception {
		CancellationToken cancel = new CancellationToken();
		CountDownLatch runStopped = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			cancel.cancel();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
			while (!RunCancellationBinding.isRunCancelled() && System.nanoTime() < deadline) {
				try {
					Thread.sleep(50);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					break;
				}
			}
			if (RunCancellationBinding.isRunCancelled()) {
				runStopped.countDown();
			}
			return List.<ContentPart> of(new TextContent(ANSWER));
		});

		HeadlessChatOutcome outcome = HeadlessChatRun.run(request(AGENT, null), cancel);

		assertEquals(Status.STOPPED, outcome.status());
		assertTrue("The run's own token was not cancelled.", runStopped.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
	}

	/**
	 * {@link HeadlessChatRun#start} returns while the run works, and what the caller attached to
	 * its stage runs at the end, in a system context and not on the run's thread.
	 */
	public void testStartReturnsBeforeTheEnd() throws Exception {
		CountDownLatch release = new CountDownLatch(1);
		AtomicReference<Thread> runThread = new AtomicReference<>();
		ScriptedModel.install((request, turn) -> {
			runThread.set(Thread.currentThread());
			await(release);
			return List.<ContentPart> of(new TextContent(ANSWER));
		});
		AtomicReference<Thread> endThread = new AtomicReference<>();
		AtomicBoolean endInSystemContext = new AtomicBoolean();

		CompletableFuture<HeadlessChatOutcome> ended = HeadlessChatRun.start(request(AGENT, null),
			new CancellationToken()).thenApply(outcome -> {
				endThread.set(Thread.currentThread());
				endInSystemContext.set(ThreadContext.isSystemContext());
				return outcome;
			}).toCompletableFuture();

		try {
			assertFalse("The start waited for the end of the run.", ended.isDone());
		} finally {
			release.countDown();
		}
		HeadlessChatOutcome outcome = ended.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals(ANSWER, outcome.answer());
		assertNotSame("The end was reported on the run's thread.", runThread.get(), endThread.get());
		assertTrue("The end was reported outside a system context.", endInSystemContext.get());
	}

	/** A token that is cancelled before the start stops the run at once. */
	public void testATokenCancelledBeforeTheStartStopsTheRun() throws Exception {
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent(ANSWER)));
		CancellationToken cancel = new CancellationToken();
		cancel.cancel();

		HeadlessChatOutcome outcome = HeadlessChatRun.start(request(AGENT, null), cancel).toCompletableFuture()
			.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

		assertEquals(Status.STOPPED, outcome.status());
	}

	/**
	 * An interrupt of the thread waiting in {@link HeadlessChatRun#run} stops the run and returns
	 * at once, keeps the interrupt, and leaves the caller's token alone, so that the run's
	 * subagents work on.
	 */
	public void testAnInterruptStopsTheRunButNotTheToken() throws Exception {
		CountDownLatch modelWorks = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			modelWorks.countDown();
			await(release);
			return List.<ContentPart> of(new TextContent(ANSWER));
		});
		CancellationToken cancel = new CancellationToken();
		AtomicReference<HeadlessChatOutcome> result = new AtomicReference<>();
		AtomicBoolean interruptKept = new AtomicBoolean();
		Thread caller = new Thread(() -> {
			result.set(HeadlessChatRun.run(request(AGENT, null), cancel));
			interruptKept.set(Thread.currentThread().isInterrupted());
		}, "TestHeadlessChatRun-caller");
		caller.setDaemon(true);

		try {
			caller.start();
			assertTrue("The run did not start.", modelWorks.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			caller.interrupt();
			caller.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
			assertFalse("The run did not return on the interrupt.", caller.isAlive());
		} finally {
			release.countDown();
		}
		assertEquals(Status.STOPPED, result.get().status());
		assertTrue("The interrupt was cleared.", interruptKept.get());
		assertFalse("The interrupt cancelled the caller's token.", cancel.isCancelled());
	}

	/** A run that reaches its limit of turns ends incomplete, and says why. */
	public void testTurnLimit() throws Exception {
		ScriptedModel.install((request, turn) -> turn == 0
			? List.<ContentPart> of(new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"tl-task-management\"}"))
			: List.<ContentPart> of(new TextContent(ANSWER)));

		HeadlessChatOutcome outcome = HeadlessChatRun.run(request(TURN_LIMITED_AGENT, null), new CancellationToken());

		assertEquals(Status.INCOMPLETE, outcome.status());
		assertEquals(StopReason.MAX_TURNS, outcome.stopReason());
	}

	/** A run whose model provider fails has failed, and names the provider's message. */
	public void testProviderFailure() throws Exception {
		ScriptedModel.install((request, turn) -> {
			throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 400, FAILURE);
		});

		HeadlessChatOutcome outcome = HeadlessChatRun.run(request(AGENT, null), new CancellationToken());

		assertEquals(Status.FAILED, outcome.status());
		assertEquals(StopReason.ERROR, outcome.stopReason());
		assertNull("A provider failure ends the run without an exception.", outcome.error());
		assertNotNull("A failed run says why.", outcome.problem());
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue("The test did not release the run.", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AssertionError(ex);
		}
	}

	private static HeadlessChatRequest request(String agent, SessionRecord session) {
		return new HeadlessChatRequest(account, "Work on it.", new ChatRunOptions(agent, null, false, List.of()),
			ApprovalMode.AUTO_APPROVE, session, null);
	}

	/** The services of a chat run on the scripted model, and of the access policy for conversations. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestHeadlessChatRun.class),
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
				AgentPolicyService.Module.INSTANCE));
	}
}
