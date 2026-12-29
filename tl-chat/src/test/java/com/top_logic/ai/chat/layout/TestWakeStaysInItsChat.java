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
		ConversationRuntimes.of(chatA).setLastSend(new ChatProcessor.LastSend(
			new WeakReference<>(TLContextManager.getSubSession()), owner,
			ChatProcessor.ChatRunOptions.DEFAULT, List.of(), chatA, null));
		_handler = new Handler();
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
		ConversationRuntime b = ConversationRuntimes.of(chatB);
		Observers.register(b, _handler);
		ConversationLog logB = b.chatState(owner).log();
		int turnsOfB = logB.turns().size();

		boolean started = ChatProcessor.sendWake(ConversationRuntimes.of(chatA));
		assertFalse("A turn of chat A is not started while no window shows it.", started);
		assertNull("Nothing runs for chat A.", ConversationRuntimes.of(chatA).run());
		assertEquals("Chat B got no turn.", turnsOfB, logB.turns().size());
	}

	/** While a window shows the chat, the turn starts in it, in the log of the chat. */
	public void testTheTurnRunsInItsChat() {
		ConversationRuntime a = ConversationRuntimes.of(chatA);
		Observers.register(a, _handler);
		ConversationLog logA = a.chatState(owner).log();

		assertTrue(ChatProcessor.sendWake(a));
		ChatProcessor.AIProcessingState wake = a.run();
		assertNotNull(wake);
		assertSame(logA, wake.getConversationLog());
		assertSame(a, wake.getRuntime());
	}

	/** A lead turn stopped while it waits for a worker ends while the other run goes on. */
	public void testStopWhileItWaits() throws Exception {
		ConversationRuntime a = ConversationRuntimes.of(chatA);
		Observers.register(a, _handler);
		try (BusyWorker worker = new BusyWorker()) {
			assertTrue(ChatProcessor.sendWake(a));
			ChatProcessor.AIProcessingState wake = a.run();
			CountDownLatch ended = new CountDownLatch(1);
			wake.onEnded(ended::countDown);
			assertEquals("The turn waits.", 1, ended.getCount());

			wake.getCancellationToken().cancel();
			assertTrue("The lead turn did not end.", ended.await(10, TimeUnit.SECONDS));
			assertFalse(a.isBusy());
			worker.assertBusy();
		}
	}

	/** A run of chat A reads chat A's subagents, whatever else a window shows. */
	public void testARunReadsTheSubagentsOfItsOwnChat() {
		SubagentJobRegistry ofA = ConversationRuntimes.of(chatA).subagentRegistry(owner);
		SubagentJobRegistry ofB = ConversationRuntimes.of(chatB).subagentRegistry(owner);
		assertNotSame(ofA, ofB);
		assertSame(ofA, ConversationRuntimes.of(chatA).subagentRegistry(owner));
	}

	private static String idOf(TLObject session) {
		return session.tHandle().getObjectName().toExternalForm();
	}

	/** The window's open event stream; a lead turn is started only for a window somebody watches. */
	private static final class Handler implements ChatEventHandler {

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
