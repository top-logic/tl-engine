/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.util.model.ModelService;

/**
 * A conversation whose {@link ConversationRuntime} was let go - idle while others were used - listens
 * to its subagents again as soon as a window shows it, so that one finishing or asking its lead
 * before the window sends anything still wakes the lead.
 */
public class TestSubagentWakerAfterReload extends BasicTestCase {

	private static Person owner;

	private static final List<String> CHATS = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("waker-after-reload");
			for (int i = 0; i < 2; i++) {
				TLObject chat = ChatHistoryService.createSession("Chat " + i, owner);
				CHATS.add(chat.tHandle().getObjectName().toExternalForm());
			}
			HistoryUtils.updateSessionRevision();
		}
		// The ids of the chats name other chats in an earlier test's database: their subagents
		// are not these chats'.
		for (String chat : CHATS) {
			SubagentRegistries.removeConversation(chat);
		}
	}

	/** The runtime of the chat was let go; showing the chat again listens to its subagents again. */
	public void testAChatLoadedAgainStillWakesItsLead() {
		TaskProgressTracker window = new TaskProgressTracker();
		ChatSessionManager chats = window.getSessionManager();
		String chat = CHATS.get(0);
		assertTrue(chats.switchSession(chat, owner));
		SubagentJobRegistry registry = window.getActiveSubagentRegistry();
		ConversationRuntime before = ConversationRuntimes.of(chat);
		assertNotNull("Using the registry attaches the waker.", before.subagentWaker());

		// Idle runtimes beyond the limit go, the least recently used first.
		for (int i = 0; i <= ConversationRuntimes.getInstance().maxIdle(); i++) {
			ConversationRuntimes.of("idle-" + getName() + "-" + i);
		}
		assertNull("The idle runtime was let go.", ConversationRuntimes.find(chat));
		assertNull("It no longer listens.", before.subagentWaker());

		assertTrue(chats.switchSession(CHATS.get(1), owner));
		assertTrue(chats.switchSession(chat, owner));

		ConversationRuntime again = ConversationRuntimes.of(chat);
		assertNotSame(before, again);
		assertNotNull("The chat listens to its subagents before anything else asks for them.",
			again.subagentWaker());
		assertSame(registry, window.getActiveSubagentRegistry());
	}

	/** A chat that never started a subagent gets no registry by being opened. */
	public void testOpeningAChatCreatesNoRegistry() {
		TaskProgressTracker window = new TaskProgressTracker();
		String chat = CHATS.get(1);

		assertTrue(window.getSessionManager().switchSession(chat, owner));

		assertNull(ConversationRuntimes.of(chat).subagentWaker());
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestSubagentWakerAfterReload.class),
				ModelService.Module.INSTANCE,
				SchedulerService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}
}
