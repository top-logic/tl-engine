/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.AgentTask;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A chat run reads and writes the state of the chat it was started for - its plan, its tool
 * catalog, its loaded skills - and no other chat of the account (#844).
 *
 * <p>
 * The run is a real one, on a scripted model: it loads a skill and writes a plan, which is what a
 * chat keeps beyond its transcript.
 * </p>
 */
public class TestRunStaysInItsChat extends BasicTestCase {

	private static final String AGENT = "TestChatPlanner";

	private static final String SKILL = "tl-task-management";

	private static final String PLAN = "Plan of chat A";

	private static final long TIMEOUT_SECONDS = 60;

	private Person _owner;

	private String _chatA;

	private String _chatB;

	private Person _previousPerson;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_owner = PersonManager.getManager().getRoot();
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		_previousPerson = subSession.getPerson();
		subSession.setPerson(_owner);
		_chatA = idOf(ChatHistoryService.createSession("A", _owner));
		_chatB = idOf(ChatHistoryService.createSession("B", _owner));
		HistoryUtils.updateSessionRevision();
	}

	@Override
	protected void tearDown() throws Exception {
		TLContextManager.getSubSession().setPerson(_previousPerson);
		super.tearDown();
	}

	/**
	 * A run of chat A writes chat A's state - its tool catalog, its skills, its plan - and leaves
	 * chat B alone, which the same account has open meanwhile.
	 */
	public void testARunWritesOnlyItsChat() throws Exception {
		ConversationRuntime a = ConversationRuntimes.of(_chatA);
		ConversationRuntime b = ConversationRuntimes.of(_chatB);
		b.chatState(_owner);
		ScriptedModel.install((request, turn) -> switch (turn) {
			case 0 -> List.of(loadSkill());
			case 1 -> List.of(createTask());
			default -> List.<ContentPart> of(new TextContent("Planned."));
		});
		runIn(a);

		assertUntouched(b.chatState(_owner));
		assertKeptTheRun(a.chatState(_owner));
		assertEquals("The run's turn is chat A's.", 1, a.chatState(_owner).log().turnCount());
	}

	/** Chat B: nothing of A's run is in it, in memory or stored. */
	private void assertUntouched(ChatState chat) {
		assertNull("Chat B got the tool catalog of A's run.", chat.toolRegistry());
		assertTrue("Chat B got the skills of A's run: " + chat.loadedSkills(), chat.loadedSkills().isEmpty());
		assertTrue("Chat B got the plan of A's run.", chat.taskStore().getAllTasks().isEmpty());
		AgentSession stored = stored(_chatB);
		assertFalse("Chat B's stored skills name A's skill.",
			AgentExecutionStore.settingsOf(stored).loadedSkills().contains(SKILL));
		assertTrue("Chat B's stored plan holds A's plan.", subjectsOf(stored).isEmpty());
	}

	/** Chat A: the run's skill, plan and tool catalog are there, and stored. */
	private void assertKeptTheRun(ChatState chat) {
		assertNotNull("Chat A lost the tool catalog of its run.", chat.toolRegistry());
		assertEquals(Set.of(SKILL), chat.loadedSkills());
		TaskStore plan = chat.taskStore();
		assertEquals(1, plan.getAllTasks().size());
		assertEquals(PLAN, plan.getAllTasks().get(0).getSubject());
		AgentSession stored = stored(_chatA);
		assertEquals("Chat A's stored skills.", List.of(SKILL),
			AgentExecutionStore.settingsOf(stored).loadedSkills());
		assertEquals("Chat A's stored plan.", List.of(PLAN), subjectsOf(stored));
	}

	/** Sends a message in the given conversation and waits for the run to end. */
	private void runIn(ConversationRuntime runtime) throws Exception {
		Handler handler = new Handler(_owner);
		Observers.register(runtime, handler);
		try {
			ChatProcessor.SendResult sent = ChatProcessor.sendMessage(runtime,
				RunOrigin.window(TLContextManager.getSubSession(), _owner), _owner.getName(), "Plan it.", null,
				new ChatProcessor.ChatRunOptions(AGENT, null, false, List.of()));
			assertNotNull("The send was refused.", sent.getTaskId());
			ChatProcessor.AIProcessingState run = runtime.run(sent.getTaskId());
			run._backgroundTask.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
			assertNull("The run failed: " + run.getError(), run.getError());
			HistoryUtils.updateSessionRevision();
		} finally {
			Observers.unregister(handler);
		}
	}

	private static AgentSession stored(String chat) {
		return (AgentSession) ChatHistoryService.findAnySessionById(chat);
	}

	private static List<String> subjectsOf(AgentSession chat) {
		List<String> subjects = new ArrayList<>();
		for (AgentTask task : AgentExecutionStore.getInstance().tasksOf(chat)) {
			subjects.add(task.getSubject());
		}
		return subjects;
	}

	private static ToolCall loadSkill() {
		return new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"" + SKILL + "\"}");
	}

	private static ToolCall createTask() {
		return new ToolCall("call-plan", "createTask", "{\"subject\": \"" + PLAN
			+ "\", \"description\": \"Everything A needs.\", \"activeForm\": \"Planning A\"}");
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	private static final class Handler implements ChatEventHandler {

		private final Person _account;

		Handler(Person account) {
			_account = account;
		}

		@Override
		public Person getAccount() {
			return _account;
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public void onEvent(AgentEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void sendMessageComplete(MessageCompleteEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void sendProviderError(ProviderErrorEvent event) {
			// Not what this test asks about.
		}
	}

	/** The suite, on the services a chat run passes through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunStaysInItsChat.class),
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
