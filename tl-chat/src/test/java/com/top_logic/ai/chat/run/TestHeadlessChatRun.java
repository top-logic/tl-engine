/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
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
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.ChatProcessor.SendResult;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.RunOrigin;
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
import com.top_logic.ai.core.scripting.AIScriptFunctions;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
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

	/** A user signed in to a window, other than {@link #account}. */
	private static Person windowUser;

	/** The person the last run of the scripted model acted as. */
	private final AtomicReference<Person> _runUser = new AtomicReference<>();

	/** The sub-session the last run of the scripted model worked in. */
	private final AtomicReference<TLSubSessionContext> _runSubSession = new AtomicReference<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("headless-run-account");
			windowUser = TestPerson.createPerson("headless-run-window-user");
		}
	}

	/**
	 * Called from a job that works for an origin without a person - as a job of the
	 * {@link com.top_logic.layout.view.job.JobRunner} started by a request without a user - the run
	 * acts as its account.
	 */
	public void testRunFromAJobWithoutAPerson() throws Exception {
		installRecordingModel();
		TLSubSessionContext origin = newOrigin(null);

		HeadlessChatOutcome outcome = inThreadWithoutInteraction(() -> ThreadContextManager.inDerivedContext(origin,
			() -> HeadlessChatRun.run(request(AGENT, null), new CancellationToken())));

		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals("The run acts as its account.", account, _runUser.get());
	}

	/**
	 * Called from a job that works for the window of another user, the run acts as its account, not
	 * as that user, and belongs to no window.
	 */
	public void testRunFromAJobOfAnotherUsersWindow() throws Exception {
		installRecordingModel();
		TLSubSessionContext origin = newOrigin(windowUser);

		HeadlessChatOutcome outcome = inThreadWithoutInteraction(() -> ThreadContextManager.inDerivedContext(origin,
			() -> HeadlessChatRun.run(request(AGENT, null), new CancellationToken())));

		assertEquals(Status.COMPLETED, outcome.status());
		assertEquals("The run acts as its account, not as the user of the window.", account, _runUser.get());
		TLSubSessionContext runOrigin = (TLSubSessionContext) _runSubSession.get().getOrigin();
		assertNotSame("The run belongs to no window.", origin, runOrigin);
		assertEquals("The run works for no sub-session of another user.", account, runOrigin.getPerson());
	}

	/**
	 * A message sent in a window runs in a sub-session derived from that window, as the user of the
	 * window, whose chat it is.
	 */
	public void testSendInAWindowRunsForTheWindow() throws Exception {
		installRecordingModel();
		TLSubSessionContext window = newOrigin(windowUser);
		ConversationRuntime runtime = ConversationRuntimes.detached();
		runtime.chatState(windowUser).setApprovalMode(ApprovalMode.AUTO_APPROVE);

		AIProcessingState state = inThreadWithoutInteraction(() -> ThreadContextManager.inContext(window, () -> {
			SendResult sent = ChatProcessor.sendMessage(runtime,
				RunOrigin.window(TLContextManager.getSubSession(), windowUser),
				windowUser.getName(), "Work on it.", null, new ChatRunOptions(AGENT, null, false, List.of()));
			assertFalse(sent.isBusy());
			assertFalse(sent.isRejected());
			return runtime.run(sent.getTaskId());
		}));
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
		while (state.isProcessing() && System.nanoTime() < deadline) {
			Thread.sleep(50);
		}
		assertFalse("The run did not end.", state.isProcessing());
		assertNull(state.getError());

		assertEquals("The run acts as the user of the window.", windowUser, _runUser.get());
		TLSubSessionContext runSubSession = _runSubSession.get();
		assertNotSame("The run does not share the window's sub-session.", window, runSubSession);
		assertSame("The run works for the window.", window, runSubSession.getOrigin());
	}

	/** A recorded run creates a session of its account, with the requested title and subject. */
	public void testRecordedRun() throws Exception {
		AtomicReference<TLObject> runSubject = new AtomicReference<>();
		ScriptedModel.install((request, turn) -> {
			runSubject.set(AIScriptFunctions.runSubject());
			return List.<ContentPart> of(new TextContent(ANSWER));
		});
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
		assertEquals("A script of the chat run reads the subject of the conversation.", subject, runSubject.get());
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

	/** Answers at once and records who the run acts as, and in which sub-session. */
	private void installRecordingModel() {
		_runUser.set(null);
		_runSubSession.set(null);
		ScriptedModel.install((request, turn) -> {
			_runUser.set(TLContext.currentUser());
			_runSubSession.set(TLContextManager.getSubSession());
			return List.<ContentPart> of(new TextContent(ANSWER));
		});
	}

	/** A sub-session of a session of its own, as the one of a window or of a request. */
	private static TLSubSessionContext newOrigin(Person person) {
		ThreadContextManager manager = TLContextManager.getManager();
		TLContext origin = (TLContext) manager.newSubSessionContext();
		origin.setSessionContext(manager.newSessionContext());
		origin.setPerson(person);
		return origin;
	}

	/**
	 * Computes the given job on a thread without an interaction, as a job of a background worker
	 * is.
	 */
	private static <T> T inThreadWithoutInteraction(Callable<T> job) throws Exception {
		FutureTask<T> task = new FutureTask<>(job);
		Thread thread = new Thread(task, "headless-run-caller");
		thread.start();
		return task.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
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
				ConversationRuntimes.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
