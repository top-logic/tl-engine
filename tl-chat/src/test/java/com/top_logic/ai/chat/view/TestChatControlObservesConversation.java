/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Instant;
import java.util.Map;
import java.util.function.BooleanSupplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * A chat control observes the conversation of its window while it is displayed, and delivers what
 * the runs do as its own transient state ({@link ChatControl#STATE_FRAMES}); its full state carries
 * a snapshot of the conversation ({@link ChatControl#STATE_CONVERSATION}).
 *
 * <p>
 * Every chat control of the conversation observes it on its own: the page's conversation and the
 * dock beside it each get the frames they show, and each stops when it is no longer displayed.
 * </p>
 */
public class TestChatControlObservesConversation extends BasicTestCase {

	private static final String WINDOW = "observeWindow";

	/** Generous enough for the 50 ms flush cycle of the frames on a loaded machine. */
	private static final long PATIENCE_MS = 5000;

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private DefaultViewContext _view;

	/** The channel of the conversation the controls of a test show. */
	private static final String INPUT = "observedSession";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLContextManager.getSubSession().getSessionContext().setIfAbsent(WINDOW, TLContextManager.getSubSession());
		_registry = new ReactWindowRegistry("observe-session");
		_queue = _registry.getOrCreateQueue(WINDOW);
		_view = new DefaultViewContext(new DefaultReactContext("/app", WINDOW, _queue, _registry));
		ViewChannel input = new DefaultViewChannel(INPUT);
		input.set(ChatHistoryService.newDraft(null, null));
		_view.registerChannel(INPUT, input);
	}

	/**
	 * A displayed control observes its conversation and delivers a run's frames as numbered
	 * batches, each a patch of its own.
	 */
	public void testADisplayedControlDeliversTheFrames() throws Exception {
		ChatConversationControl conversation = conversation();
		conversation.write(new TagWriter());
		conversation.attach();
		try {
			ChatEventHandler observer = observer(ChatCommandDriver.runtime(conversation));
			int before = _queue.pendingEventCount();

			observer.onEvent(new AgentEvent.RunStarted("run1", 0, Instant.now(), "model"));
			await("The first batch is delivered.", () -> conversation.snapshot().getSeq() == 1);
			assertEquals("The batch is a patch of its own.", before + 1, _queue.pendingEventCount());

			observer.onEvent(new AgentEvent.TurnStarted("run1", 1, Instant.now()));
			await("The next batch has the next number.", () -> conversation.snapshot().getSeq() == 2);
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A control observes while it is displayed: detached it stops, attached again it observes
	 * again, and disposed - a closed window - it stops for good.
	 */
	public void testObservesWhileDisplayed() throws Exception {
		ChatConversationControl conversation = conversation();
		conversation.attach();
		ConversationRuntime runtime = ChatCommandDriver.runtime(conversation);
		try {
			assertNotNull(observer(runtime));

			conversation.detach();
			assertNull("A control that is not displayed observes nothing.", Observers.find(runtime));

			conversation.attach();
			assertNotNull("Displayed again, it observes again.", Observers.find(runtime));
		} finally {
			conversation.cleanupTree();
		}
		assertNull("A disposed control observes nothing.", Observers.find(runtime));
	}

	/** A control that was never written has no element in the browser: its frames are kept back. */
	public void testNothingBeforeTheControlIsWritten() throws Exception {
		ChatConversationControl conversation = conversation();
		conversation.attach();
		try {
			int before = _queue.pendingEventCount();
			observer(ChatCommandDriver.runtime(conversation))
				.onEvent(new AgentEvent.RunStarted("run1", 0, Instant.now(), "model"));
			Thread.sleep(3 * 50);
			assertEquals(before, _queue.pendingEventCount());
			assertEquals("A batch that did not go counts nothing.", 0, conversation.snapshot().getSeq());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * Two chat controls of one conversation - a page and a dock beside it - observe it each: the
	 * one that leaves does not take the other's frames with it.
	 */
	public void testEveryControlOfTheConversationObserves() throws Exception {
		ChatConversationControl page = conversation();
		ChatDockControl dock = dock();
		page.attach();
		dock.attach();
		try {
			assertSame("Both show one conversation.", ChatCommandDriver.runtime(page), ChatCommandDriver.runtime(dock));
			ConversationRuntime runtime = ChatCommandDriver.runtime(page);
			assertEquals(2, observers(runtime));

			page.detach();
			assertEquals("The dock still observes.", 1, observers(runtime));
		} finally {
			page.cleanupTree();
			dock.cleanupTree();
		}
	}

	/**
	 * The full state of a control carries the conversation: the chat it shows, the number of the
	 * last batch, and the run. The dock's launcher shows no transcript, so its snapshot has none.
	 */
	@SuppressWarnings("unchecked")
	public void testTheFullStateCarriesTheConversation() throws Exception {
		ChatConversationControl page = conversation();
		ChatDockControl dock = dock();
		try {
			Map<String, Object> pageConversation =
				(Map<String, Object>) ((Map<String, Object>) JSON.fromString(page.stateAsJSON()))
					.get(ChatControl.STATE_CONVERSATION);
			assertNotNull(pageConversation);
			assertEquals(0, ((Number) pageConversation.get("seq")).intValue());
			assertNotNull("The run comes along.", pageConversation.get("runState"));

			Map<String, Object> dockConversation =
				(Map<String, Object>) ((Map<String, Object>) JSON.fromString(dock.stateAsJSON()))
					.get(ChatControl.STATE_CONVERSATION);
			assertNotNull(dockConversation);
			assertNull("The launcher shows no transcript.", dockConversation.get("transcript"));
		} finally {
			page.cleanupTree();
			dock.cleanupTree();
		}
	}

	/** The dock's launcher shows whether the conversation works, and is delivered nothing else. */
	public void testTheDockReadsOnlyWhetherTheConversationWorks() throws Exception {
		ChatDockControl dock = dock();
		dock.write(new TagWriter());
		dock.attach();
		try {
			ChatEventHandler observer = observer(ChatCommandDriver.runtime(dock));
			observer.onEvent(new AgentEvent.TurnStarted("run1", 1, Instant.now()));
			Thread.sleep(3 * 50);
			assertEquals("A turn is nothing the launcher shows.", 0, dock.snapshot().getSeq());

			observer.onEvent(new AgentEvent.RunStarted("run1", 0, Instant.now(), "model"));
			await("The start of a run is.", () -> dock.snapshot().getSeq() == 1);
		} finally {
			dock.cleanupTree();
		}
	}

	private static ChatEventHandler observer(ConversationRuntime runtime) {
		ChatEventHandler handler = Observers.find(runtime);
		assertTrue("The control observes its conversation: " + handler, handler instanceof ConversationFrames);
		return handler;
	}

	private static int observers(ConversationRuntime runtime) {
		int result = 0;
		for (ChatEventHandler handler : runtime.handlers()) {
			if (handler instanceof ConversationFrames) {
				result++;
			}
		}
		return result;
	}

	private static void await(String message, BooleanSupplier condition) throws InterruptedException {
		long deadline = System.currentTimeMillis() + PATIENCE_MS;
		while (!condition.getAsBoolean()) {
			assertTrue(message, System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	private ChatConversationControl conversation() throws Exception {
		return new ChatConversationControl(_view, (ChatConversationElement.Config) TypedConfiguration.parse(
			CharacterContents.newContent("<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatConversationElement.Config.class.getName() + "'"
				+ " input='" + INPUT + "'/>")));
	}

	private ChatDockControl dock() throws Exception {
		ChatDockElement.Config config = (ChatDockElement.Config) TypedConfiguration.parse(
			CharacterContents.newContent("<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + ChatDockElement.Config.class.getName() + "'"
				+ " input='" + INPUT + "'/>"));
		return (ChatDockControl) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config)
			.createControl(_view);
	}

	/** The model, a login and the services a chat control reads. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatControlObservesConversation.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
