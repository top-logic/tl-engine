/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
import com.top_logic.ai.core.execution.model.AgentExecution;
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

	/** A person who starts a run that acts as {@link #account}. */
	private static Person caller;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (account == null) {
			account = TestPerson.createPerson("headless-run-account");
			caller = TestPerson.createPerson("headless-run-caller");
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

	/**
	 * A job in a system context that runs as a person records the script as who started the run:
	 * the person the run acts as started nothing.
	 */
	public void testAJobInASystemContextNamesTheScript() throws Exception {
		String initiator = ThreadContext.inSystemContext(TestHeadlessChatRun.class, () -> initiatorOfARun());

		assertEquals("script", initiator);
	}

	/** A person who starts a run that acts as another account is named as who started it. */
	public void testTheCallingPersonIsNamed() throws Exception {
		String initiator = TLContextManager.inPersonContext(caller, () -> initiatorOfARun());

		assertEquals("person:" + caller.getName(), initiator);
	}

	/** Runs the agent as {@link #account} on the calling thread and reads who started the run. */
	private static String initiatorOfARun() throws Exception {
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent(ANSWER)));
		HeadlessChatOutcome outcome =
			HeadlessChatRun.run(request(AGENT, new SessionRecord("Who started it", null)), new CancellationToken());
		assertEquals(Status.COMPLETED, outcome.status());

		HistoryUtils.updateSessionRevision();
		List<AgentExecution> runs = AgentExecutionStore.getInstance().executionsOf((AgentSession) outcome.session());
		assertEquals(1, runs.size());
		return runs.get(0).getInitiator();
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

	/** A run that reaches its limit of turns ends incomplete, and says why. */
	public void testTurnLimit() throws Exception {
		ScriptedModel.install((request, turn) -> turn == 0
			? List.<ContentPart> of(new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"TL_taskManagement\"}"))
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

	private static HeadlessChatRequest request(String agent, SessionRecord session) {
		return new HeadlessChatRequest(account, "Work on it.", new ChatRunOptions(agent, null, false, List.of()),
			ApprovalMode.AUTO_APPROVE, session);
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
