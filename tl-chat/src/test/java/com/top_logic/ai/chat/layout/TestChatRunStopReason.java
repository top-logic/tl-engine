/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.ChatProcessor.SendResult;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The state of a chat run tells why its agent loop stopped ({@link AIProcessingState#getStopReason()}).
 *
 * <p>
 * The runs go the whole way through the chat to the scripted model.
 * </p>
 */
public class TestChatRunStopReason extends BasicTestCase {

	/** An agent on the scripted model without a limit of its own. */
	private static final String AGENT = "TestChatPlanner";

	/** An agent on the scripted model that may take one turn only. */
	private static final String TURN_LIMITED_AGENT = "TestTurnLimitedAgent";

	private static final long TIMEOUT_SECONDS = 60;

	private Person _owner;

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/** A run whose model answers without calling a tool stopped because it was done. */
	public void testCompleteRun() throws Exception {
		ScriptedModel.install((request, turn) -> List.<ContentPart> of(new TextContent("Done.")));

		AIProcessingState run = runToEnd("Complete run", AGENT);

		assertNull("The run failed: " + run.getError(), run.getError());
		assertEquals(StopReason.COMPLETE, run.getStopReason());
	}

	/** A run that wants a second turn but may take only one stopped at its limit of turns. */
	public void testRunAtItsTurnLimit() throws Exception {
		ScriptedModel.install((request, turn) -> turn == 0
			? List.<ContentPart> of(new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"tl-task-management\"}"))
			: List.<ContentPart> of(new TextContent("Done.")));

		AIProcessingState run = runToEnd("Turn limit", TURN_LIMITED_AGENT);

		assertNull("The run failed: " + run.getError(), run.getError());
		assertEquals(StopReason.MAX_TURNS, run.getStopReason());
	}

	/** Sends a message to the given agent in a new chat of {@link #_owner} and waits for the run to end. */
	private AIProcessingState runToEnd(String title, String agent) throws Exception {
		AgentSession session = (AgentSession) ChatHistoryService.createSession(title, _owner);
		HistoryUtils.updateSessionRevision();
		TaskProgressTracker window = new TaskProgressTracker();
		window.claim(_owner);
		assertTrue(window.setActiveSessionId(session.tHandle().getObjectName().toExternalForm(), _owner));

		SendResult sent = ChatProcessor.sendMessage(window, TLContextManager.getSubSession(),
			_owner.getName(), "Work on it.", null, new ChatRunOptions(agent, null, false, List.of()));
		assertNotNull("The send was refused.", sent.getTaskId());
		AIProcessingState run = window.getProcessingState(sent.getTaskId());
		run._backgroundTask.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
		assertFalse("The run did not end.", run.isProcessing());
		return run;
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatRunStopReason.class),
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
				ChatThreads.Module.INSTANCE));
	}
}
