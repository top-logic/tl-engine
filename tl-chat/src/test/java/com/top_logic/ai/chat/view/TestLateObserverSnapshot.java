/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.UUID;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.ConversationSnapshot;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.view.ChatCommandDriver.Conversation;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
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
 * A chat control that starts to observe a conversation while a run of it is going - a dock opened
 * mid-run, a page reloaded - gets what it missed in the snapshot of its full state: the chat, the
 * run in flight, the transcript, and the number of the last batch it was delivered.
 *
 * <p>
 * Frames replay nothing, so without the snapshot such a control would show an idle composer until
 * the next frame and no card for the approval the run is parked on.
 * </p>
 */
public class TestLateObserverSnapshot extends BasicTestCase {

	private static Person alice;

	private ChatCommandDriver _driver;

	private String _taskId;

	private AIProcessingState _run;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (alice == null) {
			alice = TestPerson.createPerson("late-observer-alice");
		}
		_driver = new ChatCommandDriver("late-window-" + getName());
	}

	@Override
	protected void tearDown() throws Exception {
		if (_taskId != null) {
			_run.getCancellationToken().cancel();
			_run.completeSuccessfully();
			ConversationRuntimes.of(_run.getSessionId()).removeRun(_taskId);
		}
		_driver.close();
		super.tearDown();
	}

	/** A control added while a run works finds the chat, the run and the transcript in its full state. */
	public void testALateControlFindsTheRunInItsSnapshot() throws Exception {
		Conversation first = _driver.window(alice);
		String chatId = openChat(first, "Läuft gerade");
		runIn(chatId);

		Conversation late = _driver.window(alice);
		assertSame("Both show one conversation.", ChatCommandDriver.runtime(first), ChatCommandDriver.runtime(late));
		ConversationSnapshot snapshot = late.snapshot();

		assertEquals(chatId, snapshot.getSessionId());
		assertEquals("Nothing was delivered to it yet.", 0L, snapshot.getSeq());
		assertTrue("The run in flight is in the snapshot.", snapshot.getRunState().isProcessing());
		assertNotNull("The transcript is in the snapshot.", snapshot.getTranscript());
		assertEquals(chatId, snapshot.getTranscript().getId());
		first.cleanupTree();
		late.cleanupTree();
	}

	/** A render after the run ended - the full state after a reconnect - says so. */
	public void testASnapshotTakenLaterShowsTheRunEnded() throws Exception {
		Conversation conversation = _driver.window(alice);
		String chatId = openChat(conversation, "Fertig");
		AIProcessingState run = runIn(chatId);
		assertTrue(conversation.snapshot().getRunState().isProcessing());

		run.completeSuccessfully();
		ConversationRuntimes.of(chatId).removeRun(_taskId);
		_taskId = null;

		assertFalse(conversation.snapshot().getRunState().isProcessing());
		conversation.cleanupTree();
	}

	private String openChat(Conversation conversation, String title) {
		TLObject chat = ChatHistoryService.createSession(title, conversation.account());
		HistoryUtils.updateSessionRevision();
		_driver.open(conversation, chat);
		String chatId = chat.tHandle().getObjectName().toExternalForm();
		assertEquals(chatId, ChatCommandDriver.shownSessionId(conversation));
		return chatId;
	}

	/** A run of the given chat, registered as {@code ChatProcessor} does. */
	private AIProcessingState runIn(String chatId) {
		_taskId = UUID.randomUUID().toString();
		AIProcessingState state = new AIProcessingState();
		state.setCurrentTaskId(_taskId);
		state.setSessionId(chatId);
		state.setUserInteractionStore(new UserInteractionStore());
		state.startProcessing();
		ChatRuns.add(ConversationRuntimes.of(chatId), state);
		_run = state;
		return state;
	}

	/** Test suite. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestLateObserverSnapshot.class),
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
