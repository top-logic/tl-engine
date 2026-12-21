/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.TLContextManager;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A {@code <chat-conversation>} shows the chat its {@code input} channel holds, whichever chat is
 * the active one of the window's {@link TaskProgressTracker}: neither a chat activated on the server
 * nor one an element shown before left active is written onto the channel.
 */
public class TestChatFollowsItsChannel extends SecurityCheckedTestCase {

	private static final String SELECTION = "chatSession";

	private static final String WITH_INPUT = input(SELECTION);

	/** The {@link #SELECTION} of another view of the window. */
	private static final String OTHER_SELECTION = "otherChatSession";

	private static final String SUBJECT = "chatSubject";

	private static final long TIMEOUT_MILLIS = 60_000;

	private static Person anna;

	private static Person ben;

	private ChatCommandDriver _driver;

	private ViewChannel _channel;

	/** How often a channel of the test told its listeners of a write. */
	private final AtomicInteger _writes = new AtomicInteger();

	private TaskProgressTracker _sending;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-follows-her-chats");
			ben = TestPerson.createPerson("ben-has-chats-too");
		}
		_driver = new ChatCommandDriver("followWindow", "follow-" + getName());
		_channel = new DefaultViewChannel(SELECTION);
		_channel.addListener((sender, oldValue, newValue) -> _writes.incrementAndGet());
		_driver.registerChannel(SELECTION, _channel);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_sending != null) {
			awaitIdle(_sending);
		}
		ScriptedBackend.reset();
		_driver.close();
		super.tearDown();
	}

	/**
	 * An element built while the channel of its view holds another chat than the one an element shown
	 * before left active in the window: it shows the chat of its channel, and writes nothing.
	 */
	public void testARebuiltConversationShowsTheChatOfItsChannel() throws Exception {
		TLObject before = chat(anna, "shown before");
		TLObject chosen = chat(anna, "chosen by the view");
		TaskProgressTracker window = showAndLeave(before);

		ViewChannel other = otherChannel();
		other.set(chosen);
		_writes.set(0);
		Conversation rebuilt = _driver.conversation(anna, input(OTHER_SELECTION), "");
		try {
			assertSame("Both elements belong to the same chat.", window, tracker(rebuilt));
			assertEquals(idOf(before), window.getActiveSessionId());

			assertSame(chosen, other.get());
			assertEquals(0, _writes.get());
			assertEquals(idOf(chosen), rebuilt.state(SessionSelection.SELECTED));
		} finally {
			rebuilt.cleanupTree();
		}
	}

	/**
	 * An element built while the channel of its view is empty shows no conversation, although an
	 * element shown before left a chat active in the window.
	 */
	public void testARebuiltConversationWithAnEmptyChannelShowsNone() throws Exception {
		TLObject before = chat(anna, "shown before");
		TaskProgressTracker window = showAndLeave(before);

		ViewChannel other = otherChannel();
		_writes.set(0);
		Conversation rebuilt = _driver.conversation(anna, input(OTHER_SELECTION), "");
		try {
			assertSame("Both elements belong to the same chat.", window, tracker(rebuilt));
			assertEquals(idOf(before), window.getActiveSessionId());

			assertNull(other.get());
			assertEquals(0, _writes.get());
			assertEquals("", rebuilt.state(SessionSelection.SELECTED));
			assertEquals(Boolean.TRUE, rebuilt.state(SessionSelection.NONE_CHOSEN));
		} finally {
			rebuilt.cleanupTree();
		}
	}

	/**
	 * A chat activated on the server is not written onto the channel: not while the conversation is
	 * displayed, and not when it is displayed again.
	 */
	public void testAChatActivatedOnTheServerIsNotWritten() throws Exception {
		TLObject open = chat(anna, "open in the view");
		TLObject started = chat(anna, "activated while displayed");
		TLObject startedHidden = chat(anna, "activated while hidden");
		_channel.set(open);
		_writes.set(0);
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertTrue(tracker(conversation).setActiveSessionId(idOf(started), anna));
			assertShows(open, conversation);

			conversation.detach();
			assertTrue(tracker(conversation).setActiveSessionId(idOf(startedHidden), anna));
			conversation.attach();
			assertShows(open, conversation);
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A chat activated on the server before the first display is not written either, and the command
	 * that started it opens it by writing it onto the channel.
	 */
	public void testAStartedChatIsOpenedByWritingTheChannel() throws Exception {
		TLObject started = chat(anna, "started before the first display");
		TaskProgressTracker window =
			ChatSessionRegistry.tracker(TLContextManager.getSubSession(), _driver.chatId(anna), anna);
		assertTrue(window.setActiveSessionId(idOf(started), anna));

		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertNull(_channel.get());
			assertEquals("", conversation.state(SessionSelection.SELECTED));

			_channel.set(started);

			assertEquals(idOf(started), conversation.state(SessionSelection.SELECTED));
			assertSame("The run is found in the window's chat.", window, tracker(conversation));
		} finally {
			conversation.cleanupTree();
		}
	}

	/** The browser's own pick is reported by the browser: the server does not write the channel. */
	public void testThePickOfTheBrowserIsNotWritten() throws Exception {
		TLObject picked = chat(anna, "picked in the list");
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			_driver.command(conversation, ChatControl.CMD_SELECT_SESSION,
				Map.of(ChatControl.ARG_SESSION_ID, idOf(picked)));

			assertEquals(idOf(picked), tracker(conversation).getActiveSessionId());
			assertNull(_channel.get());
			assertEquals(0, _writes.get());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * The browser's first send creates a chat: the server does not write it onto the channel before
	 * the browser knows it - the browser would open it as another chat, in the middle of its turn.
	 */
	public void testTheSendOfTheBrowserIsNotWritten() throws Exception {
		TLObject subject = chat(anna, "what the sent chat is about");
		ScriptedBackend.install(about -> new AnsweringBackend());
		ViewChannel subjectChannel = new DefaultViewChannel(SUBJECT);
		subjectChannel.set(subject);
		_driver.registerChannel(SUBJECT, subjectChannel);
		TLObject draft = ChatHistoryService.newDraft(anna, null);
		_channel.set(draft);
		_writes.set(0);
		Conversation conversation =
			_driver.conversation(anna, WITH_INPUT + " subject='" + SUBJECT + "'", "");
		try {
			_sending = tracker(conversation);
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));

			assertNotNull("The send created a chat.", _sending.getActiveSessionId());
			assertSame(draft, _channel.get());
			assertEquals(0, _writes.get());
			assertEquals("", conversation.state(SessionSelection.SELECTED));
		} finally {
			conversation.cleanupTree();
		}
	}

	/** The first message of a new chat with a title and a subject of its own stores a chat with them. */
	public void testTheDraftIsStoredWithItsTitleAndSubject() throws Exception {
		TLObject subject = chat(anna, "what the draft is about");
		ScriptedBackend.install(about -> new AnsweringBackend());
		TLObject draft = ChatHistoryService.newDraft(anna, subject);
		draft.tUpdate(TlAiExecutionFactory.getTitleAgentSessionAttr(), "Prepared");
		_channel.set(draft);
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertEquals(Boolean.FALSE, conversation.state(SessionSelection.NONE_CHOSEN));
			_sending = tracker(conversation);
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));

			HistoryUtils.updateSessionRevision();
			Set<? extends TLObject> about =
				subject.tReferers(TlAiExecutionFactory.getSubjectAgentSessionAttr());
			assertEquals(1, about.size());
			AgentSession stored = (AgentSession) about.iterator().next();
			assertEquals(_sending.getActiveSessionId(), idOf(stored));
			assertEquals("Prepared", stored.getTitle());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** Without a chosen chat, not even a new one, nothing can be sent. */
	public void testNothingIsSentWithoutAChosenChat() throws Exception {
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
			assertNull(tracker(conversation).getActiveSessionId());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** In a window without an open chat, the channel stays empty. */
	public void testTheFirstDisplayWithoutActiveChatWritesNothing() throws Exception {
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertNull(tracker(conversation).getActiveSessionId());
			assertNull(_channel.get());
			assertEquals(0, _writes.get());
			assertEquals("", conversation.state(SessionSelection.SELECTED));
		} finally {
			conversation.cleanupTree();
		}
	}

	/** Answers every message at once, without a model. */
	private static final class AnsweringBackend implements ConversationBackend {

		@Override
		public String agentName() {
			return "test-backend";
		}

		@Override
		public BackendFeatures features() {
			return BackendFeatures.NONE;
		}

		@Override
		public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
			String runId = "follow-" + System.nanoTime();
			TokenUsage usage = new TokenUsage(1, 1, 0, 0, 0);
			sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
			sink.onEvent(new AgentEvent.TurnStarted(runId, 1, Instant.now()));
			sink.onEvent(new AgentEvent.TextDelta(runId, 1, Instant.now(), "Hi."));
			sink.onEvent(new AgentEvent.TurnCompleted(runId, 1, Instant.now(), usage, List.of()));
			sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
				new Money(0, Money.USD)));
			return "Hi.";
		}
	}

	/** Waits until no run of the window's chat is in flight, so that none outlives its test. */
	private static void awaitIdle(TaskProgressTracker window) throws InterruptedException {
		String id = window.getActiveSessionId();
		if (id == null) {
			return;
		}
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (window.hasActiveProcessingStateFor(id)) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/**
	 * Shows the given chat as the browser does - the channel holds it, and the browser opened it -
	 * and leaves the view, so that the chat stays the active one of the returned window's chat.
	 */
	private TaskProgressTracker showAndLeave(TLObject chat) throws Exception {
		_channel.set(chat);
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			_driver.command(conversation, ChatControl.CMD_SELECT_SESSION,
				Map.of(ChatControl.ARG_SESSION_ID, idOf(chat)));
			return tracker(conversation);
		} finally {
			conversation.cleanupTree();
		}
	}

	/** Declares the {@link #OTHER_SELECTION} channel; its writes count as {@link #_writes} as well. */
	private ViewChannel otherChannel() {
		ViewChannel result = new DefaultViewChannel(OTHER_SELECTION);
		result.addListener((sender, oldValue, newValue) -> _writes.incrementAndGet());
		_driver.registerChannel(OTHER_SELECTION, result);
		return result;
	}

	/** Checks that the channel still holds the given chat, unwritten, and that the browser shows it. */
	private void assertShows(TLObject chat, Conversation conversation) {
		assertSame(chat, _channel.get());
		assertEquals(0, _writes.get());
		assertEquals(idOf(chat), conversation.state(SessionSelection.SELECTED));
	}

	private static String input(String channel) {
		return ChatConversationElement.Config.INPUT + "='" + channel + "'";
	}

	private static TaskProgressTracker tracker(ChatControl control) {
		return ChatCommandDriver.tracker(control);
	}

	private static TLObject chat(Person owner, String title) {
		TLObject session = ChatHistoryService.createSession(title, owner);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	private static String idOf(TLObject session) {
		return ChatSessionIds.idOf(session);
	}

	/** The suite, on the services a chat request and a backend's run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatFollowsItsChannel.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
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
