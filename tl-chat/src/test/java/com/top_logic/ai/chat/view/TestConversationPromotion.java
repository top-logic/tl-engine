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

import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.api.Observers;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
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
		_driver = new ChatCommandDriver("promotion-window-" + getName());
	}

	@Override
	protected void tearDown() throws Exception {
		_driver.close();
		super.tearDown();
	}

	/**
	 * The control of a new conversation observes the chat its first message creates, and the unsent
	 * text of the account goes along with the conversation.
	 */
	public void testTheObserverFollowsTheChatTheFirstSendCreates() throws Exception {
		Conversation conversation = _driver.window(alice);
		ConversationRuntime draft = ChatCommandDriver.runtime(conversation);
		assertNull("A new conversation: no chat yet.", draft.sessionId());
		assertTrue("The control observes the conversation not stored yet.",
			Observers.find(draft) instanceof ConversationFrames);
		draft.setDraft(alice, "Erste Nachricht", null);

		// What the first send does before the run starts.
		TLObject chat = ChatHistoryService.createSession("Erste Nachricht", alice);
		HistoryUtils.updateSessionRevision();
		ConversationRuntime stored = ConversationRuntimes.of(chat);
		ConversationRuntimes.promote(draft, stored, alice);
		_driver.inWindow(() -> {
			_driver.windowInput().set(chat);
			return null;
		});

		assertSame(stored, ChatCommandDriver.runtime(conversation));
		assertNotNull("The control observes the stored chat.", Observers.find(stored));
		assertNull("It no longer observes the conversation it began as.", Observers.find(draft));
		assertEquals("The unsent text went along.", "Erste Nachricht", conversation.snapshot().getDraft());

		conversation.cleanupTree();
		assertNull("A disposed control observes nothing.", Observers.find(stored));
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
