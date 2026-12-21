/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.model.ModelService;

/**
 * One conversation is one {@link ConversationRuntime} in the process, whatever window shows it: one
 * state, one answer to "does it run", and the chat UIs of the windows that show it as its observers.
 */
public class TestConversationRuntime extends BasicTestCase {

	private static Person owner;

	private static Person other;

	private String _chatA;

	private String _chatB;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("one-runtime-per-chat");
			other = TestPerson.createPerson("one-runtime-other");
		}
		_chatA = ChatHistoryService.createSession("A", owner).tHandle().getObjectName().toExternalForm();
		_chatB = ChatHistoryService.createSession("B", owner).tHandle().getObjectName().toExternalForm();
		HistoryUtils.updateSessionRevision();
	}

	@Override
	protected void tearDown() throws Exception {
		ConversationRuntimes.deleted(_chatA);
		ConversationRuntimes.deleted(_chatB);
		super.tearDown();
	}

	/** Two windows showing one chat show one state of it. */
	public void testTwoWindowsShareTheChatsState() {
		TaskProgressTracker windowA = window(owner, _chatA);
		TaskProgressTracker windowB = window(owner, _chatA);

		assertSame(ConversationRuntimes.of(_chatA), windowA.runtime());
		assertSame(windowA.runtime(), windowB.runtime());
		assertSame(windowA.activeChat(), windowB.activeChat());
		assertSame(windowA.getSessionManager().getOrCreateConversationLog(),
			windowB.getSessionManager().getOrCreateConversationLog());
	}

	/**
	 * A run started in one window makes the chat busy in every window, and only that chat: a run of
	 * another chat blocks nothing here.
	 */
	public void testARunMakesTheChatBusyInEveryWindow() {
		TaskProgressTracker windowA = window(owner, _chatA);
		TaskProgressTracker windowB = window(owner, _chatA);
		String taskId = UUID.randomUUID().toString();
		AIProcessingState run = new AIProcessingState();
		run.setSessionId(_chatA);
		run.startProcessing();
		windowA.addProcessingState(taskId, run);
		try {
			assertTrue(ConversationRuntimes.of(_chatA).isBusy());
			assertTrue("The window that did not start the run sees the chat busy.",
				windowB.hasActiveProcessingStateFor(_chatA));
			assertSame(run, windowB.getProcessingStateForSession(_chatA));
			assertNull("The run is not the other window's own.", windowB.getAnyActiveProcessingState());
			assertFalse("Another chat is idle.", windowB.hasActiveProcessingStateFor(_chatB));
		} finally {
			windowA.removeProcessingState(taskId);
		}
		assertFalse(ConversationRuntimes.of(_chatA).isBusy());
	}

	/** A chat UI observes the chat its window shows, and follows the window to the next one. */
	public void testAnObserverFollowsItsWindow() {
		TaskProgressTracker window = window(owner, _chatA);
		Handler handler = new Handler(window, owner);
		Registration observation = window.observe(handler);
		try {
			assertEquals(List.of(handler), ConversationRuntimes.of(_chatA).handlers());

			assertTrue(window.setActiveSessionId(_chatB, owner));

			assertEquals(List.of(), ConversationRuntimes.of(_chatA).handlers());
			assertEquals(List.of(handler), ConversationRuntimes.of(_chatB).handlers());
		} finally {
			observation.dispose();
		}
		assertEquals(List.of(), ConversationRuntimes.of(_chatB).handlers());
	}

	/**
	 * Every active chat UI of a window is told, an inactive one none; what a run asks goes only to
	 * the windows of the given account.
	 */
	public void testWhoIsTold() {
		TaskProgressTracker windowA = window(owner, _chatA);
		TaskProgressTracker windowB = window(owner, _chatA);
		Handler earlier = new Handler(windowA, owner);
		Handler newer = new Handler(windowA, owner);
		Handler inactive = new Handler(windowB, owner);
		inactive._active = false;
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);
		Registration r1 = runtime.addHandler(earlier);
		Registration r2 = runtime.addHandler(newer);
		Registration r3 = runtime.addHandler(inactive);
		try {
			assertEquals(List.of(earlier, newer), runtime.handlers());
			assertEquals(List.of(earlier, newer), runtime.handlersOf(owner));
			assertEquals(List.of(), runtime.handlersOf(other));
			assertTrue(runtime.isShownTo(owner));
			assertFalse(runtime.isShownTo(other));
		} finally {
			r1.dispose();
			r2.dispose();
			r3.dispose();
		}
	}

	/** A chat UI of an account other than the one the chat was opened for observes nothing. */
	public void testAnotherAccountsUiObservesNothing() {
		TaskProgressTracker window = window(owner, _chatA);
		Handler foreign = new Handler(window, other);
		Registration observation = window.observe(foreign);
		try {
			assertEquals(List.of(), ConversationRuntimes.of(_chatA).handlers());
		} finally {
			observation.dispose();
		}
	}

	/** A runtime that is in use stays, however many idle ones go. */
	public void testAnObservedRuntimeIsNotLetGo() {
		TaskProgressTracker window = window(owner, _chatA);
		Registration observation = window.observe(new Handler(window, owner));
		try {
			ConversationRuntime runtime = ConversationRuntimes.of(_chatA);
			for (int i = 0; i <= ConversationRuntimes.getInstance().maxIdle(); i++) {
				ConversationRuntimes.of("idle-" + getName() + "-" + i);
			}
			assertSame(runtime, ConversationRuntimes.find(_chatA));
		} finally {
			observation.dispose();
		}
	}

	/** A deleted chat is dropped out of the process. */
	public void testADeletedChatIsDropped() {
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);

		ConversationRuntimes.deleted(_chatA);

		assertNull(ConversationRuntimes.find(_chatA));
		assertNotSame(runtime, ConversationRuntimes.of(_chatA));
	}

	private static TaskProgressTracker window(Person account, String chat) {
		TaskProgressTracker window = new TaskProgressTracker();
		window.claim(account);
		assertTrue(window.setActiveSessionId(chat, account));
		return window;
	}

	/** A chat UI of a window. */
	private static final class Handler implements ChatEventHandler {

		private final TaskProgressTracker _window;

		private final Person _account;

		boolean _active = true;

		Handler(TaskProgressTracker window, Person account) {
			_window = window;
			_account = account;
		}

		@Override
		public TaskProgressTracker getTracker() {
			return _window;
		}

		@Override
		public Person getAccount() {
			return _account;
		}

		@Override
		public boolean isActive() {
			return _active;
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
				new TestSuite(TestConversationRuntime.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
