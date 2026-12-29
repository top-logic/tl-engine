/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.model.ModelService;

/**
 * An answer given again and a message sent in another wording reach the model with the turns that
 * are left, and with nothing of the turns they take the place of.
 *
 * <p>
 * The commands are the ones the browser sends, the runs are real ones on a {@link ScriptedModel};
 * what is compared is the request the model receives.
 * </p>
 */
public class TestChatRemovedTurns extends BasicTestCase {

	private static final String AGENT = "TestChatPlanner";

	private static final String SKILL = "tl-task-management";

	private static final long TIMEOUT_MILLIS = 60_000;

	private ChatCommandDriver _driver;

	private ChatCommandDriver.Conversation _conversation;

	private ConversationRuntime _window;

	private String _chat;

	/** The messages of every request the model received, in order. */
	private final List<List<Message>> _requests = new CopyOnWriteArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		Person owner = PersonManager.getManager().getRoot();
		TLObject chat = ChatHistoryService.createSession("Removed turns " + getName(), owner);
		HistoryUtils.updateSessionRevision();
		_chat = chat.tHandle().getObjectName().toExternalForm();
		_driver = new ChatCommandDriver("removedTurnsWindow");
		_conversation = _driver.conversation(owner);
		_driver.open(_conversation, chat);
		_window = ConversationRuntimes.of(_chat);
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			return List.<ContentPart> of(new TextContent("Answer " + _requests.size()));
		});
	}

	@Override
	protected void tearDown() throws Exception {
		awaitIdle();
		_conversation.cleanupTree();
		_driver.close();
		super.tearDown();
	}

	/** The question answered again follows the turns before it, once. */
	public void testRegenerate() throws Exception {
		send("First");
		send("Second");

		run(ChatControl.CMD_REGENERATE, Map.of());

		assertEquals(List.of("First", "Answer 1", "Second"), lastRequest());
	}

	/** The message sent in another wording follows the turns before it, once. */
	public void testEdit() throws Exception {
		send("First");
		send("Second");
		send("Third");

		run(ChatControl.CMD_EDIT_SEND,
			Map.of(ChatControl.ARG_TEXT, "Other", ChatControl.ARG_FROM_TURN, Integer.valueOf(1)));
		assertEquals(List.of("First", "Answer 1", "Other"), lastRequest());

		run(ChatControl.CMD_EDIT_SEND,
			Map.of(ChatControl.ARG_TEXT, "From scratch", ChatControl.ARG_FROM_TURN, Integer.valueOf(0)));
		assertEquals(List.of("From scratch"), lastRequest());
	}

	/**
	 * A message sent in another wording is recorded as edited and numbered after the turns that are
	 * left; answering it again keeps the mark, and answering another message again sets none.
	 */
	public void testEditedMark() throws Exception {
		send("First");
		send("Second");
		send("Third");
		run(ChatControl.CMD_REGENERATE, Map.of());
		assertTurns("1 false", "2 false", "3 false");

		run(ChatControl.CMD_EDIT_SEND,
			Map.of(ChatControl.ARG_TEXT, "Other", ChatControl.ARG_FROM_TURN, Integer.valueOf(1)));
		assertTurns("1 false", "2 true");

		run(ChatControl.CMD_REGENERATE, Map.of());
		assertTurns("1 false", "2 true");

		send("Next");
		assertTurns("1 false", "2 true", "3 false");
	}

	/**
	 * Another window showing the chat is told with the start of a run which turn it answers and
	 * whether the message is an edited one, so that it can drop the turns that were removed.
	 */
	public void testAnotherWindowIsToldTheTurn() throws Exception {
		Person account = PersonManager.getManager().getRoot();
		List<ChatEventHandler.AnsweredTurn> answered = new CopyOnWriteArrayList<>();
		ChatEventHandler watching = new ChatEventHandler() {
			@Override
			public Person getAccount() {
				return account;
			}

			@Override
			public boolean isActive() {
				return true;
			}

			@Override
			public void onEvent(AgentEvent event) {
				// Only the start of a run is of interest.
			}

			@Override
			public void onRunStarted(AgentEvent.RunStarted started, AnsweredTurn turn) {
				answered.add(turn);
			}

			@Override
			public void sendMessageComplete(MessageCompleteEvent event) {
				// Only the start of a run is of interest.
			}

			@Override
			public void sendProviderError(ProviderErrorEvent event) {
				// Only the start of a run is of interest.
			}
		};
		Observers.register(_window, watching);
		try {
			send("First");
			send("Second");
			run(ChatControl.CMD_REGENERATE, Map.of());
			run(ChatControl.CMD_EDIT_SEND,
				Map.of(ChatControl.ARG_TEXT, "Other", ChatControl.ARG_FROM_TURN, Integer.valueOf(0)));
		} finally {
			Observers.unregister(watching);
		}

		List<String> ids = answered.stream().map(ChatEventHandler.AnsweredTurn::turnId).toList();
		assertEquals("A message sent in another wording or answered again opens a turn with an ID of its own: " + ids,
			4, Set.copyOf(ids).size());
		assertEquals(List.of(
			new ChatEventHandler.AnsweredTurn(ids.get(0), "First", 1, false, true, List.of()),
			new ChatEventHandler.AnsweredTurn(ids.get(1), "Second", 2, false, true, List.of()),
			new ChatEventHandler.AnsweredTurn(ids.get(2), "Second", 2, false, true, List.of()),
			new ChatEventHandler.AnsweredTurn(ids.get(3), "Other", 1, true, true, List.of())), answered);
	}

	/** Checks number and mark of the turns, in the open chat and as recorded. */
	private void assertTurns(String... expected) {
		assertEquals(List.of(expected),
			numbersAndMarks(_window.chatState(PersonManager.getManager().getRoot()).log()));
		TLObject session = ChatHistoryService.findAccessibleSession(_chat, PersonManager.getManager().getRoot(),
			SimpleBoundCommandGroup.READ);
		List<PersistedTurn> recorded = AgentExecutionStore.getInstance().executionsOf((AgentSession) session).stream()
			.flatMap(run -> AgentExecutionStore.getInstance().readTurns(run).stream()).toList();
		assertEquals(List.of(expected),
			recorded.stream().map(turn -> turn.getTurnNumber() + " " + turn.isEdited()).toList());
	}

	private static List<String> numbersAndMarks(ConversationLog log) {
		return log.turns().stream().map(turn -> turn.turnNumber() + " " + turn.edited()).toList();
	}

	/**
	 * A skill loaded in a turn that stays is still loaded; one loaded in a removed turn hands out its
	 * instructions again, because the model has lost them with the turn.
	 */
	public void testSkillOfARemovedTurn() throws Exception {
		ScriptedModel.install((request, turn) -> {
			_requests.add(request.messages());
			return turn == 0
				? List.of(new ToolCall("call-skill", "loadSkill", "{\"skillId\": \"" + SKILL + "\"}"))
				: List.<ContentPart> of(new TextContent("Loaded."));
		});
		send("Load it.");
		String instructions = lastResult();
		send("Second");

		run(ChatControl.CMD_REGENERATE, Map.of());
		assertEquals(Set.of(SKILL), _window.chatState(PersonManager.getManager().getRoot()).loadedSkills());

		run(ChatControl.CMD_EDIT_SEND,
			Map.of(ChatControl.ARG_TEXT, "Load it again.", ChatControl.ARG_FROM_TURN, Integer.valueOf(0)));
		assertEquals(instructions, lastResult());
	}

	/**
	 * A message that went clears the unsent text of the account, and every other place showing the
	 * conversation is told so.
	 */
	public void testASendClearsTheUnsentText() throws Exception {
		Person owner = PersonManager.getManager().getRoot();
		_driver.command(_conversation, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "First"));
		List<String> told = new CopyOnWriteArrayList<>();
		ChatEventHandler elsewhere = new ChatEventHandler() {
			@Override
			public Person getAccount() {
				return owner;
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

			@Override
			public void sendDraft(DraftEvent event, boolean textChanged) {
				if (textChanged) {
					told.add(event.getText());
				}
			}
		};
		Observers.register(_window, elsewhere);
		try {
			send("First");
		} finally {
			Observers.unregister(elsewhere);
		}

		assertEquals("", _window.draft(owner));
		assertEquals("", _conversation.snapshot().getDraft());
		assertEquals(List.of(""), told);
	}

	private void send(String text) throws Exception {
		run(ChatControl.CMD_SEND, Map.of(ChatControl.ARG_TEXT, text));
	}

	/** Runs a command that starts a run, and waits for the run to end. */
	private void run(String command, Map<String, Object> arguments) throws Exception {
		Map<String, Object> all = new HashMap<>(arguments);
		all.put(ChatControl.ARG_SESSION_ID, _chat);
		all.put(ChatControl.ARG_AGENT, AGENT);
		Map<String, Object> reply = _driver.command(_conversation, command, all);
		assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
		awaitIdle();
		HistoryUtils.updateSessionRevision();
	}

	private void awaitIdle() throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (_window.isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** The texts the user and the model wrote, as the last request carried them. */
	private List<String> lastRequest() {
		List<String> texts = new ArrayList<>();
		for (Message message : _requests.get(_requests.size() - 1)) {
			List<ContentPart> content = message instanceof UserMessage user ? user.content()
				: message instanceof AssistantMessage answer ? answer.content() : List.of();
			for (ContentPart part : content) {
				if (part instanceof TextContent text) {
					texts.add(text.text());
				}
			}
		}
		return texts;
	}

	/** The only tool result the last request carried. */
	private String lastResult() {
		List<ToolResultMessage> results = _requests.get(_requests.size() - 1).stream()
			.filter(ToolResultMessage.class::isInstance).map(ToolResultMessage.class::cast).toList();
		assertEquals(1, results.size());
		return ((ToolState.Completed) results.get(0).state()).result();
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatRemovedTurns.class),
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
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ConversationBackendService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
