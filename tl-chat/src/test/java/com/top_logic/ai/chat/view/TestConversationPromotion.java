/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * A chat control that shows a conversation not stored yet observes it all the same, and goes along
 * when the first message stores it: the send creates the chat and makes it the active one of the
 * window before the run starts, so the run's frames reach the control that showed the empty chat.
 */
public class TestConversationPromotion extends BasicTestCase {

	private static Person alice;

	private ChatCommandDriver _driver;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (alice == null) {
			alice = TestPerson.createPerson("promotion-alice");
		}
		_driver = new ChatCommandDriver("promotion-window-" + getName(), "promotion-" + getName());
	}

	@Override
	protected void tearDown() throws Exception {
		_driver.close();
		super.tearDown();
	}

	/** The observer of the new conversation is an observer of the chat its first message creates. */
	public void testTheObserverFollowsTheChatTheFirstSendCreates() throws Exception {
		Conversation conversation = _driver.window(alice);
		TaskProgressTracker tracker = ChatCommandDriver.tracker(conversation);
		assertNull("A new conversation: no chat yet.", tracker.getActiveSessionId());
		ChatEventHandler observer = observerIn(tracker.runtime(), tracker);
		assertTrue("The control observes the conversation not stored yet.", observer instanceof ConversationFrames);

		// What the first send does before the run starts.
		String chatId = ChatHistoryService.createSession("Erste Nachricht", alice).tHandle().getObjectName()
			.toExternalForm();
		HistoryUtils.updateSessionRevision();
		assertTrue(tracker.adoptActiveSessionId(chatId, alice));

		ConversationRuntime stored = ConversationRuntimes.of(chatId);
		assertSame("The observer went along with the conversation.", observer, observerIn(stored, tracker));
		conversation.cleanupTree();
		assertNull("A disposed control observes nothing.", observerIn(stored, tracker));
	}

	private static ChatEventHandler observerIn(ConversationRuntime runtime, TaskProgressTracker tracker) {
		for (ChatEventHandler handler : runtime.handlers()) {
			if (handler.getTracker() == tracker) {
				return handler;
			}
		}
		return null;
	}

	/** Test suite. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestConversationPromotion.class),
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
