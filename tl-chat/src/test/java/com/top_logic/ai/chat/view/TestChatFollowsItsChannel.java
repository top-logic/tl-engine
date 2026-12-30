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
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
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
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A {@code <chat-conversation>} shows the chat its {@code input} channel holds, and nothing else:
 * an element built later on another channel shows that channel's chat; the first send of a new chat
 * shows the chat it created by writing it onto the channel.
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

	/** The conversation a test sent into, waited for in {@link #tearDown()}. */
	private ConversationRuntime _sending;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-follows-her-chats");
			ben = TestPerson.createPerson("ben-has-chats-too");
		}
		_driver = new ChatCommandDriver("followWindow");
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
	 * An element built while the channel of its view holds another chat than an element shown before
	 * showed: it shows the chat of its channel, and writes nothing.
	 */
	public void testARebuiltConversationShowsTheChatOfItsChannel() throws Exception {
		TLObject before = chat(anna, "shown before");
		TLObject chosen = chat(anna, "chosen by the view");
		_channel.set(before);
		_driver.conversation(anna, WITH_INPUT, "").cleanupTree();

		ViewChannel other = otherChannel();
		other.set(chosen);
		_writes.set(0);
		Conversation rebuilt = _driver.conversation(anna, input(OTHER_SELECTION), "");
		try {
			assertSame(chosen, other.get());
			assertEquals(0, _writes.get());
			assertEquals(idOf(chosen), shown(rebuilt));
			assertSame(ConversationRuntimes.of(chosen), ChatCommandDriver.runtime(rebuilt));
		} finally {
			rebuilt.cleanupTree();
		}
	}

	/**
	 * An element built while the channel of its view is empty shows no conversation, whatever an
	 * element shown before showed.
	 */
	public void testARebuiltConversationWithAnEmptyChannelShowsNone() throws Exception {
		TLObject before = chat(anna, "shown before");
		_channel.set(before);
		_driver.conversation(anna, WITH_INPUT, "").cleanupTree();

		ViewChannel other = otherChannel();
		_writes.set(0);
		Conversation rebuilt = _driver.conversation(anna, input(OTHER_SELECTION), "");
		try {
			assertNull(other.get());
			assertEquals(0, _writes.get());
			assertEquals("", shown(rebuilt));
			assertNull(ChatCommandDriver.runtime(rebuilt));
			assertEquals(Boolean.TRUE, rebuilt.state(ChatConversationControl.STATE_NONE_CHOSEN));
		} finally {
			rebuilt.cleanupTree();
		}
	}

	/**
	 * A chat started on the server is opened by writing it onto the channel - what a
	 * {@code <show-object/>} of the command that started it does -, while displayed and while hidden.
	 */
	public void testAStartedChatIsOpenedByWritingTheChannel() throws Exception {
		TLObject open = chat(anna, "open in the view");
		TLObject started = chat(anna, "started while displayed");
		TLObject startedHidden = chat(anna, "started while hidden");
		_channel.set(open);
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertEquals(idOf(open), shown(conversation));

			_channel.set(started);
			assertEquals(idOf(started), shown(conversation));
			assertSame(ConversationRuntimes.of(started), ChatCommandDriver.runtime(conversation));
			assertTrue("The displayed control observes what it shows.",
				ConversationRuntimes.of(started).isShownTo(anna));
			assertFalse(ConversationRuntimes.of(open).isShownTo(anna));

			conversation.detach();
			_channel.set(startedHidden);
			assertFalse("A hidden control observes nothing.", ConversationRuntimes.of(startedHidden).isShownTo(anna));
			conversation.attach();
			assertEquals(idOf(startedHidden), shown(conversation));
			assertTrue(ConversationRuntimes.of(startedHidden).isShownTo(anna));
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * The first send of a new chat creates the chat and writes it onto the channel, so that every
	 * element of the page showing the channel follows, before its run starts.
	 */
	public void testTheFirstSendShowsTheCreatedChat() throws Exception {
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
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));

			TLObject created = (TLObject) _channel.get();
			assertFalse("The channel holds the stored chat.", created.tTransient());
			_sending = ConversationRuntimes.of(created);
			assertEquals(reply.get(ChatSendReply.SESSION_ID__PROP), idOf(created));
			assertEquals(1, _writes.get());
			assertEquals(idOf(created), shown(conversation));
			assertSame(_sending, ChatCommandDriver.runtime(conversation));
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
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_NONE_CHOSEN));
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
			_sending = ChatCommandDriver.runtime(conversation);

			HistoryUtils.updateSessionRevision();
			Set<? extends TLObject> about =
				subject.tReferers(TlAiExecutionFactory.getSubjectAgentSessionAttr());
			assertEquals(1, about.size());
			AgentSession stored = (AgentSession) about.iterator().next();
			assertEquals(_sending.sessionId(), idOf(stored));
			assertEquals("Prepared", stored.getTitle());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A chat deleted past the store, e.g. with TL-Script or with the object it is a part of, is shown
	 * no more: the place shows no chat, takes no message, and goes on with the next chat it is given.
	 */
	public void testAChatDeletedPastTheStoreIsShownNoMore() throws Exception {
		TLObject open = chat(anna, "deleted by a script");
		TLObject next = chat(anna, "opened afterwards");
		String deletedId = idOf(open);
		DefaultViewChannel channel = (DefaultViewChannel) _channel;
		channel.set(open);
		// Observes the model, as a channel of a displayed view does.
		channel.attach(_driver.modelScope());
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertEquals(deletedId, shown(conversation));

			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				open.tDelete();
				tx.commit();
			}
			_driver.deliverCommits();

			assertNull(channel.get());
			assertEquals("", shown(conversation));
			assertNull(ChatCommandDriver.runtime(conversation));
			assertEquals(Boolean.TRUE, conversation.state(ChatConversationControl.STATE_NONE_CHOSEN));
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, deletedId));
			assertFalse(reply.toString(),
				ChatControl.STATUS_PROCESSING.equals(reply.get(ChatSendReply.STATUS__PROP)));

			channel.set(next);
			assertEquals(idOf(next), shown(conversation));
			assertEquals(Boolean.FALSE, conversation.state(ChatConversationControl.STATE_NONE_CHOSEN));
		} finally {
			conversation.cleanupTree();
			channel.detach();
		}
	}

	/** Without a chosen chat, not even a new one, nothing can be sent. */
	public void testNothingIsSentWithoutAChosenChat() throws Exception {
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Hello", ChatControl.ARG_SESSION_ID, ""));
			assertEquals(ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
			assertNull(_channel.get());
			assertNull(ChatCommandDriver.runtime(conversation));
		} finally {
			conversation.cleanupTree();
		}
	}

	/** Displayed on an empty channel, the element writes nothing onto it. */
	public void testTheFirstDisplayWithoutAChatWritesNothing() throws Exception {
		Conversation conversation = _driver.conversation(anna, WITH_INPUT, "");
		try {
			assertNull(_channel.get());
			assertEquals(0, _writes.get());
			assertEquals("", shown(conversation));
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

	/** Waits until no run of the given conversation is in flight, so that none outlives its test. */
	private static void awaitIdle(ConversationRuntime runtime) throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (runtime.isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	/** Declares the {@link #OTHER_SELECTION} channel; its writes count as {@link #_writes} as well. */
	private ViewChannel otherChannel() {
		ViewChannel result = new DefaultViewChannel(OTHER_SELECTION);
		result.addListener((sender, oldValue, newValue) -> _writes.incrementAndGet());
		_driver.registerChannel(OTHER_SELECTION, result);
		return result;
	}

	/** The id of the stored chat the conversation shows to its browser, empty for none. */
	private static String shown(Conversation conversation) {
		return conversation.snapshot().getSessionId();
	}

	private static String input(String channel) {
		return ChatConversationElement.Config.INPUT + "='" + channel + "'";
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
