/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.WelcomeName;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContextManager;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A login in a window keeps the window's sub-session and changes its person; the chat of that
 * window follows the person.
 *
 * <p>
 * A page opened by a visitor, signed in to through the header's login dialog in the same window,
 * kept the chat's sign-in note, and the user's names were missing, because the window's binding of
 * the conversation held what the first render had found. And the conversation of one person must
 * not be the next one's after a change of the account in the window - neither its run, which goes
 * on in its conversation, nor its waiting approvals, its frames or its presentations.
 * </p>
 */
public class TestChatLoginInWindow extends BasicTestCase {

	private static final String PANE = "paneObject";

	private static Person alice;

	private static Person bob;

	private ChatCommandDriver _driver;

	private String _taskId;

	/** The run {@link #runIn(String, Person)} started, ended by {@link #tearDown()}. */
	private AIProcessingState _run;

	/** How the parked agent thread's wait ended. */
	private final AtomicReference<InteractionAnswer> _agentEnded = new AtomicReference<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (alice == null) {
			alice = TestPerson.createPerson("login-in-window-alice");
			bob = TestPerson.createPerson("login-in-window-bob");
		}
		_driver = new ChatCommandDriver("login-window-" + getName());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_taskId != null) {
			PendingInteractionRegistry.unregister(_taskId);
			_run.getCancellationToken().cancel();
			_run.completeSuccessfully();
			ConversationRuntimes.of(_run.getSessionId()).removeRun(_taskId);
		}
		_driver.close();
		super.tearDown();
	}

	/** The render after the login states the user, also of the controls the visitor was shown. */
	public void testTheRenderAfterALoginStatesTheUser() throws Exception {
		Conversation visitor = _driver.window(null);
		assertEquals(Boolean.FALSE, visitor.state(ChatControl.STATE_AUTHENTICATED));

		_driver.actAs(alice);
		visitor.render();
		assertEquals("A reload of the visitor's tree shows the composer.", Boolean.TRUE,
			visitor.state(ChatControl.STATE_AUTHENTICATED));
		assertEquals(alice.getName(), visitor.state(ChatControl.STATE_USER_NAME));

		Conversation signedIn = _driver.window(alice);
		assertEquals("The tree built for the user shows the composer.", Boolean.TRUE,
			signedIn.state(ChatControl.STATE_AUTHENTICATED));
		assertEquals(alice.getName(), signedIn.state(ChatControl.STATE_USER_NAME));
		assertEquals(WelcomeName.of(alice), signedIn.state(ChatControl.STATE_WELCOME_NAME));
		visitor.cleanupTree();
		signedIn.cleanupTree();
	}

	/**
	 * After a change of the account in the window, the tree built for the next account does not show
	 * the chat the account before had open, which it may not read, and its commands cannot reach it.
	 */
	public void testTheNextAccountDoesNotSeeTheChatBefore() throws Exception {
		Conversation first = _driver.window(alice);
		String chatId = openChat(alice, "Alice's");
		assertEquals(chatId, ChatCommandDriver.shownSessionId(first));

		Conversation second = _driver.window(bob);
		assertNull("Bob is not shown Alice's chat.", ChatCommandDriver.runtime(second));
		assertEquals("", second.snapshot().getSessionId());
		assertTrue("Bob observes nothing of Alice's chat.", ConversationRuntimes.of(chatId).handlersOf(bob).isEmpty());
		assertEquals(bob.getName(), second.state(ChatControl.STATE_USER_NAME));
		Map<String, Object> sent = _driver.command(second, ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Hallo", ChatControl.ARG_SESSION_ID, chatId));
		assertEquals("Bob cannot write into Alice's chat.", ChatControl.STATUS_NOT_FOUND,
			sent.get(ChatSendReply.STATUS__PROP));
		first.cleanupTree();
		second.cleanupTree();
	}

	/**
	 * A run of the account before goes on when another person takes the window over: it belongs to
	 * its conversation, which the new person does not see. Its approval still waits for the account
	 * before, its frames reach none of the new person's controls, and its presentations none of the
	 * new person's channels.
	 */
	public void testTheRunOfTheAccountBeforeGoesOn() throws Exception {
		Conversation first = _driver.window(alice);
		String chatId = openChat(alice, "Alice's run");
		AIProcessingState run = runIn(chatId, alice);
		UserInteractionStore store = run.getUserInteractionStore();
		String requestId = UUID.randomUUID().toString();
		store.registerApproval(new ApprovalRequest(requestId, "createObject",
			"call-1", Map.of(), ToolMode.DATA_WRITE, "Creates a contract.", Duration.ofMinutes(30)));
		Thread agent = waitForApproval(run, store, requestId);
		ViewChannel alicesPane = new DefaultViewChannel(PANE);
		first.offers().allowPresenting(PANE, alicesPane);
		first.cleanupTree();

		Conversation second = _driver.window(bob);
		ViewChannel bobsPane = new DefaultViewChannel(PANE);
		second.offers().allowPresenting(PANE, bobsPane);

		assertFalse("Alice's run goes on.", run.getCancellationToken().isCancelled());
		assertTrue("The run still waits for Alice's approval.", agent.isAlive());
		assertFalse("The approval still waits.", store.getPendingApprovals().isEmpty());
		assertTrue("The conversation is still busy.", ConversationRuntimes.of(chatId).isBusy());
		assertNull("Bob's control shows nothing of it.", ChatCommandDriver.runtime(second));
		for (ChatEventHandler target : ConversationRuntimes.of(chatId).handlers()) {
			assertNotSame("Alice's frames do not reach Bob's controls.", bob, target.getAccount());
		}
		assertNull("Alice's run presents nothing on Bob's page.",
			ChatWindowOffers.presentable(TLContextManager.getSubSession(), PANE, alice));
		assertSame(bobsPane, ChatWindowOffers.presentable(TLContextManager.getSubSession(), PANE, bob));

		run.getCancellationToken().cancel();
		agent.join(TimeUnit.SECONDS.toMillis(10));
		assertFalse("The parked agent thread is woken by the stop.", agent.isAlive());
		assertEquals(InteractionState.CANCELLED, _agentEnded.get().state());
		second.cleanupTree();
	}

	/** The same person rendering the window again keeps the run going and shows it. */
	public void testTheSamePersonKeepsTheRun() throws Exception {
		Conversation first = _driver.window(alice);
		String chatId = openChat(alice, "Alice's long run");
		AIProcessingState run = runIn(chatId, alice);

		Conversation again = _driver.window(alice);

		assertFalse("A render for the same person stops nothing.", run.getCancellationToken().isCancelled());
		assertSame(ChatCommandDriver.runtime(first), ChatCommandDriver.runtime(again));
		assertSame(run, ChatCommandDriver.runtime(again).run());
		first.cleanupTree();
		again.cleanupTree();
	}

	/** A chat of the given account, shown in the window's conversation. */
	private String openChat(Person owner, String title) {
		TLObject chat = ChatHistoryService.createSession(title, owner);
		HistoryUtils.updateSessionRevision();
		_driver.windowInput().set(chat);
		return ChatSessionIds.idOf(chat);
	}

	/** A run of the given chat, registered as {@code ChatProcessor} does. */
	private AIProcessingState runIn(String chatId, Person account) {
		AIProcessingState state = ChatRuns.start(ConversationRuntimes.of(chatId), account);
		_taskId = state.getCurrentTaskId();
		_run = state;
		PendingInteractionRegistry.register(_taskId, account, ConversationRuntimes.of(chatId), state);
		return state;
	}

	/**
	 * The run's agent thread, parked on an approval as the chat's approval callback parks it: the
	 * run's cancellation ends the wait and with it the approval.
	 */
	private Thread waitForApproval(AIProcessingState run, UserInteractionStore store, String requestId) {
		Thread agent = new Thread(() -> {
			try (RunCancellationBinding.Binding binding = RunCancellationBinding.bind(run.getCancellationToken())) {
				_agentEnded.set(store.await(requestId, Duration.ofSeconds(30)));
			}
		}, "agent-waiting-for-approval");
		agent.setDaemon(true);
		agent.start();
		return agent;
	}

	/** Test suite. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatLoginInWindow.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
