/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.RecordedRunDto;
import com.top_logic.ai.chat.api.messages.TokenUsageDto;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.history.ChatHistoryService.RecordedRun;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.RunOrigin;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The figures the chat shows about a run answered by a {@link ConversationBackend}: the context
 * window is the one the backend reports, not the one of the framework's agent, and the cost, the
 * tokens and the start the run reported are found again when the conversation is read back.
 */
public class TestBackendRunFigures extends BasicTestCase {

	private static final long TIMEOUT_MILLIS = 60_000;

	/** How long the backend prepares before its run starts, as a process start does. */
	private static final long PREPARATION_MILLIS = 300;

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	private static final Money COST = new Money(0.0025, Money.USD);

	private Person _owner;

	private Person _previousPerson;

	private TLObject _subject;

	private AgentSession _session;

	private ConversationRuntime _runtime;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
		_subject = ChatHistoryService.createSession("What the figures are about", _owner);
		_session = (AgentSession) ChatHistoryService.createSession("Figures", _owner, ApprovalMode.MANUAL, _subject);
		HistoryUtils.updateSessionRevision();
		_runtime = ConversationRuntimes.of(_session);
	}

	@Override
	protected void tearDown() throws Exception {
		ScriptedBackend.reset();
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/**
	 * A chat a backend answers is measured against the window the backend reports, zero while it
	 * reports none; a chat of the framework's agent against its memory.
	 */
	public void testContextWindowOfABackend() {
		assertNull("The framework's agent answers.", ConversationFrames.backendContextWindow(_runtime, _owner));

		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(0, USAGE, COST) : null);
		assertEquals(Integer.valueOf(0), ConversationFrames.backendContextWindow(_runtime, _owner));

		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(200_000, USAGE, COST) : null);
		assertEquals(Integer.valueOf(200_000), ConversationFrames.backendContextWindow(_runtime, _owner));
	}

	/** The cost a run reported is read back with the turn the run ended with. */
	public void testCostIsReadBack() throws Exception {
		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(0, USAGE, COST) : null);
		Map<String, RecordedRun> runs = sendAndReadBack();
		assertEquals(1, runs.size());
		Money cost = runs.values().iterator().next().cost();
		assertEquals(0.0025, cost.amount(), 1e-9);
		assertEquals(Money.USD, cost.currency());
		assertTrue("The cost belongs to a recorded turn.",
			ChatHistoryService.loadConversationJson(_session).contains(runs.keySet().iterator().next()));
	}

	/**
	 * A run is read back with the moment it reported its start, not the moment its turn started:
	 * what the backend did before - starting a process - is no part of the run's duration.
	 */
	public void testStartIsReadBack() throws Exception {
		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(0, USAGE, COST) : null);
		long sentAt = System.currentTimeMillis();
		Map<String, RecordedRun> runs = sendAndReadBack();
		assertEquals(1, runs.size());
		RecordedRun run = runs.values().iterator().next();
		assertNotNull("No start was recorded.", run.startedAt());
		assertNotNull("No end was recorded.", run.endedAt());
		assertTrue("The run started before the backend reported its start.",
			run.startedAt().getTime() >= sentAt + PREPARATION_MILLIS);
		assertTrue("The run ended before it started.", run.endedAt().getTime() >= run.startedAt().getTime());
	}

	/**
	 * A run without a price is read back with the tokens it consumed: the answer to opening the
	 * chat names the five counts of the run and no cost.
	 */
	public void testUsageWithoutPriceIsReadBack() throws Exception {
		TokenUsage usage = new TokenUsage(109, 9, 3, 200, 65);
		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(0, usage, null) : null);
		sendAndReadBack();

		RecordedRunDto run = onlyRun(sessionDetail());
		assertTrue("The run's tokens are missing.", run.hasUsage());
		TokenUsageDto dto = run.getUsage();
		assertEquals(109, dto.getInputTokens());
		assertEquals(9, dto.getOutputTokens());
		assertEquals(3, dto.getThinkingTokens());
		assertEquals(200, dto.getCacheReadTokens());
		assertEquals(65, dto.getCacheWriteTokens());
		assertEquals("A run without a price has no currency.", "", run.getCurrency());
		assertEquals(0.0, run.getCost(), 0.0);
	}

	/** A run that reported no consumption is read back without tokens. */
	public void testNoUsageWithoutTokens() throws Exception {
		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(0, TokenUsage.EMPTY, null) : null);
		Map<String, RecordedRun> runs = sendAndReadBack();
		assertNull(runs.values().iterator().next().usage());

		assertFalse("A run without consumption has tokens.", onlyRun(sessionDetail()).hasUsage());
	}

	/**
	 * A chat a backend answers names neither an agent nor a model nor an effort to select: what its
	 * runs recorded are names of the backend.
	 */
	public void testABackendNamesNoSettings() throws Exception {
		ScriptedBackend.install(subject -> subject.equals(_subject) ? backend(200_000, USAGE, COST) : null);
		sendAndReadBack();
		_runtime.chatState(_owner).setEffort("high");

		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_runtime, _owner,
			_session.tHandle().getObjectName().toExternalForm());
		assertEquals("", detail.getLastAgent());
		assertEquals("", detail.getLastModel());
		assertEquals("", detail.getLastEffort());
		assertEquals("test-model", detail.getPromptModel());
		assertEquals(200_000, detail.getContextWindow());
	}

	private ChatSessionDetailResponse sessionDetail() throws Exception {
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(null, _owner,
			_session.tHandle().getObjectName().toExternalForm());
		assertNotNull("The chat cannot be read.", detail);
		return detail;
	}

	private static RecordedRunDto onlyRun(ChatSessionDetailResponse detail) {
		List<RecordedRunDto> runs = detail.getRuns();
		assertEquals(1, runs.size());
		return runs.get(0);
	}

	private Map<String, RecordedRun> sendAndReadBack() throws InterruptedException {
		ChatProcessor.SendResult sent = ChatProcessor.sendMessage(_runtime,
			RunOrigin.window(TLContextManager.getSubSession(), _owner),
			_owner.getName(), "What does it cost?", null, ChatProcessor.ChatRunOptions.DEFAULT);
		assertNotNull("The send was refused.", sent.getTaskId());
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (true) {
			HistoryUtils.updateSessionRevision();
			Map<String, RecordedRun> runs = ChatHistoryService.recordedRuns(_session);
			if (!runs.isEmpty() && runs.values().iterator().next().endedAt() != null
				&& !_runtime.isBusy()) {
				return runs;
			}
			assertTrue("No run was recorded.", System.currentTimeMillis() < deadline);
			TimeUnit.MILLISECONDS.sleep(20);
		}
	}

	private static ConversationBackend backend(int contextWindow, TokenUsage usage, Money cost) {
		return new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-figures-backend";
			}

			@Override
			public BackendFeatures features() {
				return BackendFeatures.NONE;
			}

			@Override
			public int contextWindow() {
				return contextWindow;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				String runId = "figures-" + System.nanoTime();
				try {
					Thread.sleep(PREPARATION_MILLIS);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					return null;
				}
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), "test-model"));
				sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
				sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), "Little."));
				sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage,
					List.of(new TextContent("Little."))));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
					cost));
				return "Little.";
			}
		};
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestBackendRunFigures.class),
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
