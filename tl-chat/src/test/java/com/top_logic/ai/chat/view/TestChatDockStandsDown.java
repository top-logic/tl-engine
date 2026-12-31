/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A {@code <chat-dock>} stands down ({@link ChatDockControl#STATE_SHOWN_OUTSIDE}) while a
 * {@code <chat-conversation>} outside a dock shows the dock's conversation in the same browser
 * window, so the user meets the conversation in one place only.
 */
public class TestChatDockStandsDown extends BasicTestCase {

	/** The channel the dock and the conversation share in a window. */
	private static final String SHARED = "shared";

	private static Person mia;

	private TLObject _chat;

	private ChatCommandDriver _window;

	private ChatCommandDriver _otherWindow;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (mia == null) {
			mia = TestPerson.createPerson("mia-with-a-dock");
		}
		_chat = ChatHistoryService.createSession("Im Dock", mia);
		HistoryUtils.updateSessionRevision();
		_window = new ChatCommandDriver("dockWindow-" + getName());
		_window.registerChannel(SHARED, channelWithTheChat());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_otherWindow != null) {
			_otherWindow.close();
		}
		_window.close();
		super.tearDown();
	}

	/**
	 * A conversation outside the dock in the same window makes the dock stand down while it is
	 * displayed; detached, it gives the conversation back to the dock.
	 */
	public void testTheDockStandsDownWhileThePageShowsItsConversation() throws Exception {
		ChatDockControl dock = _window.dock(mia, "input='" + SHARED + "'");
		try {
			assertEquals("Nothing else shows the conversation.", Boolean.FALSE, shownOutside(dock));

			ChatCommandDriver.Conversation page = _window.conversation(mia, "input='" + SHARED + "'", "");
			try {
				assertEquals("The page shows the conversation.", Boolean.TRUE, shownOutside(dock));

				_window.inWindow(() -> {
					page.detach();
					return null;
				});
				assertEquals("The page no longer shows it.", Boolean.FALSE, shownOutside(dock));
			} finally {
				page.cleanupTree();
			}
		} finally {
			dock.cleanupTree();
		}
	}

	/**
	 * The conversation in the dock is displayed only while the dock stands by: displayed again, it
	 * tells the browser the conversation as it is then, not as it was when the page took over.
	 */
	public void testTheConversationInTheDockIsToldAnew() throws Exception {
		ChatDockControl dock = _window.dock(mia, "input='" + SHARED + "'",
			"<chat-conversation input='" + SHARED + "'/>");
		try {
			ReactControl content = dock.displayedChildren().get(0);
			assertTrue(content.isAttached());

			ChatCommandDriver.Conversation page = _window.conversation(mia, "input='" + SHARED + "'", "");
			try {
				assertFalse("Displayed on the page, not in the dock.", content.isAttached());
				assertEquals(List.of(), dock.displayedChildren());

				_window.inWindow(() -> {
					page.detach();
					return null;
				});
				assertTrue(content.isAttached());
				assertEquals("The same conversation, displayed again.", List.of(content), dock.displayedChildren());
			} finally {
				page.cleanupTree();
			}
		} finally {
			dock.cleanupTree();
		}
	}

	/** A dock disposed while it stands down disposes its conversation with it. */
	public void testDisposedWhileStandingDown() throws Exception {
		ChatDockControl dock = _window.dock(mia, "input='" + SHARED + "'",
			"<chat-conversation input='" + SHARED + "'/>");
		ReactControl content = dock.displayedChildren().get(0);
		ChatCommandDriver.Conversation page = _window.conversation(mia, "input='" + SHARED + "'", "");
		try {
			assertFalse(content.isDisposed());
			dock.cleanupTree();
			assertTrue(content.isDisposed());
		} finally {
			page.cleanupTree();
		}
	}

	/** The conversation shown in another window leaves the dock as it is. */
	public void testAnotherWindowLeavesTheDockAlone() throws Exception {
		ChatDockControl dock = _window.dock(mia, "input='" + SHARED + "'");
		_otherWindow = ChatCommandDriver.ownWindow("otherDockWindow-" + getName());
		_otherWindow.registerChannel(SHARED, channelWithTheChat());
		try {
			ChatCommandDriver.Conversation elsewhere = _otherWindow.conversation(mia, "input='" + SHARED + "'", "");
			try {
				assertSame("Both show one conversation.", ChatCommandDriver.runtime(dock),
					ChatCommandDriver.runtime(elsewhere));
				assertEquals(Boolean.FALSE, shownOutside(dock));
			} finally {
				elsewhere.cleanupTree();
			}
		} finally {
			dock.cleanupTree();
		}
	}

	private ViewChannel channelWithTheChat() {
		ViewChannel channel = new DefaultViewChannel(SHARED);
		channel.set(_chat);
		return channel;
	}

	private static Object shownOutside(ChatDockControl dock) throws Exception {
		return ((Map<?, ?>) JSON.fromString(dock.stateAsJSON())).get(ChatDockControl.STATE_SHOWN_OUTSIDE);
	}

	/** The model, a login and the services a chat control reads. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatDockStandsDown.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
