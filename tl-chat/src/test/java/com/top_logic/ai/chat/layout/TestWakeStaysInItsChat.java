/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A lead turn started for chat A's subagents runs in chat A, whatever chat the window of the last
 * message shows by then.
 */
public class TestWakeStaysInItsChat extends BasicTestCase {

	private static Person owner;

	private static String chatA;

	private static String chatB;

	private TaskProgressTracker _window;

	private Handler _handler;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("wake-stays-in-its-chat");
			chatA = idOf(ChatHistoryService.createSession("A", owner));
			chatB = idOf(ChatHistoryService.createSession("B", owner));
			HistoryUtils.updateSessionRevision();
		}
		_window = new TaskProgressTracker();
		_window.claim(owner);
		ConversationRuntimes.of(chatA).setLastSend(new ChatProcessor.LastSend(
			new WeakReference<>(TLContextManager.getSubSession()), new WeakReference<>(_window), owner,
			ChatProcessor.ChatRunOptions.DEFAULT, List.of(), chatA, null));
		_handler = new Handler(_window);
		Observers.register(_handler);
	}

	@Override
	protected void tearDown() throws Exception {
		Observers.unregister(_handler);
		for (ChatProcessor.AIProcessingState run : ConversationRuntimes.of(chatA).runs()) {
			CountDownLatch ended = new CountDownLatch(1);
			run.onEnded(ended::countDown);
			run.getCancellationToken().cancel();
			assertTrue("The lead turn did not end.", ended.await(10, TimeUnit.SECONDS));
			ConversationRuntimes.of(chatA).removeRun(run.getCurrentTaskId());
		}
		super.tearDown();
	}

	/**
	 * The window of the last message has opened chat B when chat A's news arrives: nobody shows chat
	 * A, so no turn is started for it, and chat B gets none either - the news waits for A.
	 */
	public void testNoTurnForAChatNobodyShows() {
		ChatSessionManager chats = _window.getSessionManager();
		assertTrue(chats.switchSession(chatB, owner));
		ConversationLog logB = chats.getOrCreateConversationLog();
		int turnsOfB = logB.turns().size();

		boolean started = ChatProcessor.sendWake(ConversationRuntimes.of(chatA));

		assertFalse("A turn of chat A is not started while no window shows it.", started);
		assertNull("Nothing runs for chat A.", _window.getProcessingStateForSession(chatA));
		assertEquals("Chat B got no turn.", turnsOfB, logB.turns().size());
	}

	/** While the window shows the chat, the turn starts in it, in the log the window shows. */
	public void testTheTurnRunsInItsChat() {
		ChatSessionManager chats = _window.getSessionManager();
		assertTrue(chats.switchSession(chatA, owner));
		ConversationLog logA = chats.getOrCreateConversationLog();

		assertTrue(ChatProcessor.sendWake(ConversationRuntimes.of(chatA)));

		ChatProcessor.AIProcessingState wake = _window.getProcessingStateForSession(chatA);
		assertNotNull(wake);
		assertSame(logA, wake.getConversationLog());
		assertSame(ConversationRuntimes.of(chatA), wake.getRuntime());
	}

	/** A run of chat A reads chat A's subagents, also after the window switched to chat B. */
	public void testARunReadsTheSubagentsOfItsOwnChat() {
		ChatSessionManager chats = _window.getSessionManager();
		assertTrue(chats.switchSession(chatA, owner));
		SubagentJobRegistry ofA = chats.getActiveSubagentRegistry();
		assertTrue(chats.switchSession(chatB, owner));
		SubagentJobRegistry ofB = chats.getActiveSubagentRegistry();
		assertNotSame(ofA, ofB);

		assertSame(ofA, ConversationRuntimes.of(chatA).subagentRegistry(owner));
		assertSame(ofB, ConversationRuntimes.of(chatB).subagentRegistry(owner));
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	/** The window's open event stream; a lead turn is started only for a window somebody watches. */
	private static final class Handler implements ChatEventHandler {

		private final TaskProgressTracker _window;

		Handler(TaskProgressTracker window) {
			_window = window;
		}

		@Override
		public TaskProgressTracker getTracker() {
			return _window;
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

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestWakeStaysInItsChat.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
