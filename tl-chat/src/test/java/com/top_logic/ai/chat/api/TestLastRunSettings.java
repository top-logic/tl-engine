/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.RunOrigin;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The agent and the model an opened chat is said to have last run with
 * ({@link ChatSessionDetailResponse#getLastAgent()}, {@link ChatSessionDetailResponse#getLastModel()}),
 * apart from the model its context figures were measured with
 * ({@link ChatSessionDetailResponse#getPromptModel()}).
 */
public class TestLastRunSettings extends BasicTestCase {

	private static final long TIMEOUT_SECONDS = 60;

	private static final String AGENT = "TestChatPlanner";

	private static final String MODEL = "test-scripted-model";

	private static final TokenUsage USAGE = new TokenUsage(100, 5, 0, 0, 0);

	private Person _owner;

	private Person _previousPerson;

	private AgentSession _session;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
		_session = (AgentSession) ChatHistoryService.createSession("Settings", _owner);
		HistoryUtils.updateSessionRevision();
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/** A chat that never ran names nothing. */
	public void testAChatWithoutARun() throws Exception {
		assertSettings("", "", "", detail(null));
	}

	/** The last run counts, whatever became of its agent and its model. */
	public void testTheLastRunCounts() throws Exception {
		record("FirstAgent", "first-model", USAGE, null);
		record("RemovedAgent", "removed-model", USAGE, null);

		assertSettings("RemovedAgent", "removed-model", "removed-model", detail(null));
	}

	/** The run of a subagent is none of the chat's own runs. */
	public void testASubagentDoesNotCount() throws Exception {
		AgentExecution lead = record("LeadAgent", "lead-model", USAGE, null);
		record("WorkerAgent", "worker-model", USAGE, lead);

		assertSettings("LeadAgent", "lead-model", "lead-model", detail(null));
	}

	/**
	 * A run that failed before it consumed anything is the last run, and the context figures stay the
	 * ones of the measured run.
	 */
	public void testARunWithoutUsageCounts() throws Exception {
		record("FirstAgent", MODEL, USAGE, null);
		record("SecondAgent", "failed-model", null, null);

		ChatSessionDetailResponse detail = detail(null);
		assertSettings("SecondAgent", "failed-model", MODEL, detail);
		assertEquals(100, detail.getLastPromptUsage().getInputTokens());
	}

	/** The first run of a chat names its agent before any turn of the chat exists. */
	public void testTheFirstRunInFlight() throws Exception {
		ConversationRuntime runtime = ConversationRuntimes.of(_session);
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent("Done.")));
		ChatProcessor.SendResult sent = ChatProcessor.sendMessage(runtime,
			RunOrigin.window(TLContextManager.getSubSession(), _owner), _owner.getName(), "Begin.", null,
			new ChatProcessor.ChatRunOptions(AGENT, null, false, List.of()));
		assertNotNull("The send was refused.", sent.getTaskId());
		assertEquals("Known from the send on.", AGENT, detail(runtime).getLastAgent());
		awaitEnd(runtime);
	}

	/** While a run works, and after it ended, the chat names what it was sent with. */
	public void testARunInFlight() throws Exception {
		record("FirstAgent", "first-model", USAGE, null);
		ConversationRuntime runtime = ConversationRuntimes.of(_session);
		CountDownLatch working = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ScriptedModel.install((request, turn) -> {
			working.countDown();
			await(release);
			return List.<ContentPart> of(new TextContent("Done."));
		});
		try {
			ChatProcessor.SendResult sent = ChatProcessor.sendMessage(runtime,
				RunOrigin.window(TLContextManager.getSubSession(), _owner), _owner.getName(), "Go on.", null,
				new ChatProcessor.ChatRunOptions(AGENT, null, false, List.of()));
			assertNotNull("The send was refused.", sent.getTaskId());

			assertTrue("The run did not reach the model.", working.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
			assertSettings(AGENT, MODEL, "first-model", detail(runtime));
		} finally {
			release.countDown();
		}
		awaitEnd(runtime);
		ChatSessionDetailResponse ended = detail(runtime);
		assertEquals(AGENT, ended.getLastAgent());
		assertEquals(MODEL, ended.getLastModel());
	}

	private static void awaitEnd(ConversationRuntime runtime) throws InterruptedException {
		long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS);
		while (runtime.isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			TimeUnit.MILLISECONDS.sleep(20);
		}
		HistoryUtils.updateSessionRevision();
	}

	private static void await(CountDownLatch latch) {
		try {
			assertTrue("The test did not release the model.", latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
		} catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void assertSettings(String agent, String model, String promptModel,
			ChatSessionDetailResponse detail) {
		assertEquals("The agent of the last run", agent, detail.getLastAgent());
		assertEquals("The model of the last run", model, detail.getLastModel());
		assertEquals("The model of the measured request", promptModel, detail.getPromptModel());
	}

	private ChatSessionDetailResponse detail(ConversationRuntime shown) throws Exception {
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(shown, _owner,
			_session.tHandle().getObjectName().toExternalForm());
		assertNotNull("The chat cannot be read.", detail);
		return detail;
	}

	/**
	 * Records a run of one turn.
	 *
	 * @param usage
	 *        What its last request consumed; <code>null</code> for a run that failed before.
	 * @param parent
	 *        The run that started this one as its subagent; <code>null</code> for a run of the chat.
	 */
	private AgentExecution record(String agent, String model, TokenUsage usage, AgentExecution parent)
			throws InterruptedException {
		// The runs of a chat are ordered by their start, which is recorded in milliseconds.
		TimeUnit.MILLISECONDS.sleep(5);
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		// The model of the run is where a failover leaves its target.
		AgentExecution run = store.beginExecution(_session, "run-" + UUID.randomUUID(), agent, "failover-model",
			null, parent);
		ConversationLog log = new ConversationLog();
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), "Question")));
		turn.setModel(model);
		if (usage != null) {
			turn.setLastIterationUsage(usage);
		}
		log.completeTurn();
		store.finishExecution(run, usage == null ? ExecutionStatus.ERROR : ExecutionStatus.COMPLETE,
			usage == null ? StopReason.ERROR : StopReason.COMPLETE, null,
			usage == null ? TokenUsage.EMPTY : usage, ConversationLogSerializer.toDtos(log.turns()));
		HistoryUtils.updateSessionRevision();
		return run;
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestLastRunSettings.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ConversationBackendService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
