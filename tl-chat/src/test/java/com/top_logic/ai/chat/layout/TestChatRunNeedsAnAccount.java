/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.lang.ref.WeakReference;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A chat run acts as the account its tracker serves: a tracker that serves no account starts no run,
 * neither for a message nor for a lead turn.
 */
public class TestChatRunNeedsAnAccount extends BasicTestCase {

	private static Person owner;

	private static String chat;

	/** A tracker that shows the chat of {@link #owner}, but serves no account. */
	private TaskProgressTracker _window;

	private Handler _handler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("chat-run-needs-an-account");
			chat = ChatHistoryService.createSession("Needs an account", owner).tHandle().getObjectName()
				.toExternalForm();
			HistoryUtils.updateSessionRevision();
		}
		_window = new TaskProgressTracker();
		assertTrue(_window.setActiveSessionId(chat, owner));
		_handler = new Handler(_window);
		Observers.register(_handler);
	}

	@Override
	protected void tearDown() throws Exception {
		Observers.unregister(_handler);
		super.tearDown();
	}

	/** A message sent through a tracker that serves no account is refused, and nothing is recorded. */
	public void testSendIsRefused() {
		int messages = _window.getChat().getMessages().size();
		ConversationLog log = _window.getSessionManager().getOrCreateConversationLog();
		int turns = log.turns().size();

		try {
			ChatProcessor.sendMessage(_window, TLContextManager.getSubSession(), owner.getName(), "Go.", null,
				ChatProcessor.ChatRunOptions.DEFAULT);
			fail("A send through a tracker that serves no account must be refused.");
		} catch (IllegalStateException ex) {
			// Expected.
		}

		assertNull("No run was started.", _window.getProcessingStateForSession(chat));
		assertEquals("The message was not recorded.", messages, _window.getChat().getMessages().size());
		assertEquals("No turn was recorded.", turns, log.turns().size());
	}

	/** A lead turn for subagent news is not started for a last message that was sent as no account. */
	public void testWakeIsRefused() {
		ConversationRuntimes.of(chat).setLastSend(new ChatProcessor.LastSend(
			new WeakReference<>(TLContextManager.getSubSession()), new WeakReference<>(_window), null,
			ChatProcessor.ChatRunOptions.DEFAULT, List.of(), chat, null));
		ConversationLog log = _window.getSessionManager().getOrCreateConversationLog();
		int turns = log.turns().size();

		assertFalse("No lead turn is started without an account.", ChatProcessor.sendWake(ConversationRuntimes.of(chat)));

		assertNull("No run was started.", _window.getProcessingStateForSession(chat));
		assertEquals("No turn was recorded.", turns, log.turns().size());
	}

	/** The window's open event stream; a lead turn is started only for a window somebody watches. */
	private static final class Handler implements ChatEventHandler {

		private final TaskProgressTracker _tracker;

		Handler(TaskProgressTracker tracker) {
			_tracker = tracker;
		}

		@Override
		public TaskProgressTracker getTracker() {
			return _tracker;
		}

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
	}

	/** The services a chat of a window needs, without a model: no run is to start. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatRunNeedsAnAccount.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}
}
