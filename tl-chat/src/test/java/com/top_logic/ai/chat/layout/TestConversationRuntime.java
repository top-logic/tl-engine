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

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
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
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);

		assertSame(runtime, ConversationRuntimes.of(_chatA));
		assertSame(runtime.chatState(owner), ConversationRuntimes.of(_chatA).chatState(owner));
		assertNotSame(runtime, ConversationRuntimes.of(_chatB));
	}

	/**
	 * A run makes its chat busy for everybody, and only that chat: a run of another chat blocks
	 * nothing here.
	 */
	public void testARunMakesTheChatBusy() {
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);
		AIProcessingState run = ChatRuns.start(runtime, owner);
		try {
			assertTrue(runtime.isBusy());
			assertSame(run, runtime.run());
			assertFalse("Another chat is idle.", ConversationRuntimes.of(_chatB).isBusy());
		} finally {
			runtime.removeRun(run.getCurrentTaskId());
		}
		assertFalse(runtime.isBusy());
	}

	/**
	 * Every active chat UI is told, an inactive one none; what a run asks goes only to the windows of
	 * the given account.
	 */
	public void testWhoIsTold() {
		Handler earlier = new Handler(owner);
		Handler newer = new Handler(owner);
		Handler inactive = new Handler(owner);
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
		assertEquals(List.of(), runtime.handlers());
	}

	/** A runtime that is in use stays, however many idle ones go. */
	public void testAnObservedRuntimeIsNotLetGo() {
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);
		Registration observation = runtime.addHandler(new Handler(owner));
		try {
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

	/**
	 * The unsent text belongs to the conversation and the account: every place of the account reads
	 * it, another account has its own, and the places of the account are told of a change - except
	 * the one it was written in.
	 */
	public void testTheDraftBelongsToTheAccount() {
		ConversationRuntime runtime = ConversationRuntimes.of(_chatA);
		Handler writing = new Handler(owner);
		Handler reading = new Handler(owner);
		Handler foreign = new Handler(other);
		Registration r1 = runtime.addHandler(writing);
		Registration r2 = runtime.addHandler(reading);
		Registration r3 = runtime.addHandler(foreign);
		try {
			runtime.setDraft(owner, "Owner's question", writing);
			runtime.setDraft(other, "Other's question", null);

			assertEquals("Owner's question", runtime.draft(owner));
			assertEquals("Other's question", runtime.draft(other));
			assertEquals("Owner's question", runtime.draftEvent(owner).getText());
			assertEquals(List.of(), writing._drafts);
			assertEquals(List.of("Owner's question"), reading._drafts);
			assertEquals(List.of("Other's question"), foreign._drafts);

			runtime.setDraft(owner, "Owner's question", null);
			assertEquals("The same text again tells nobody.", List.of("Owner's question"), reading._drafts);

			runtime.setDraft(owner, null, null);
			assertEquals("", runtime.draft(owner));
			assertEquals("Other's question", runtime.draft(other));
		} finally {
			r1.dispose();
			r2.dispose();
			r3.dispose();
		}
	}

	/**
	 * A new conversation has a runtime per session object; its first message hands the unsent text
	 * and files of every account and its settings to the runtime of the chat it stored.
	 */
	public void testTheFirstMessageHandsTheDraftOver() {
		TLObject draft = ChatHistoryService.newDraft(owner, null);
		ConversationRuntime transientRuntime = ConversationRuntimes.of(draft);
		assertSame("One runtime per session object.", transientRuntime, ConversationRuntimes.of(draft));
		assertNotSame(transientRuntime, ConversationRuntimes.of(ChatHistoryService.newDraft(owner, null)));
		assertNull(transientRuntime.sessionId());
		assertTrue(transientRuntime.key().startsWith(ConversationRuntime.TRANSIENT_KEY_PREFIX));

		transientRuntime.setDraft(owner, "Unsent", null);
		transientRuntime.setDraft(other, "Other's", null);
		transientRuntime.attachments(owner).add("a.pdf", AttachmentPolicy.PDF_MEDIA_TYPE, new byte[] { 1 },
			AttachmentPolicy.MODEL_READABLE);
		transientRuntime.chatState(owner).setEffort("high");

		ConversationRuntime stored = ConversationRuntimes.of(_chatB);
		ConversationRuntimes.promote(transientRuntime, stored, owner);

		assertEquals(_chatB, stored.key());
		assertEquals("Unsent", stored.draft(owner));
		assertEquals("Other's", stored.draft(other));
		assertEquals(1, stored.attachments(owner).entries().size());
		assertEquals("high", stored.chatState(owner).effort());
		stored.chatState(owner).setEffort("enormous");
		assertNull("No turn runs with a value outside the scale.", stored.chatState(owner).effort());
		assertEquals("", transientRuntime.draft(owner));
		assertEquals(List.of(), transientRuntime.attachments(owner).entries());
	}

	/**
	 * A chat is created with the mode its first send names. The conversation it was before says
	 * nothing about the mode, so its default does not switch the approval off again.
	 */
	public void testTheFirstMessageKeepsTheModeOfTheStoredChat() {
		TLObject created = ChatHistoryService.createSession("Automatisch", owner, ApprovalMode.AUTO_APPROVE, null);
		HistoryUtils.updateSessionRevision();
		ConversationRuntime transientRuntime = ConversationRuntimes.of(ChatHistoryService.newDraft(owner, null));
		transientRuntime.chatState(owner).setEffort("high");

		ConversationRuntime stored = ConversationRuntimes.of(created);
		ConversationRuntimes.promote(transientRuntime, stored, owner);

		assertEquals(ApprovalMode.AUTO_APPROVE, stored.chatState(owner).approvalMode());
	}

	/** A chat UI of a window. */
	private static final class Handler implements ChatEventHandler {



		private final Person _account;

		boolean _active = true;

		final List<String> _drafts = new ArrayList<>();

		Handler(Person account) {
			_account = account;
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

		@Override
		public void sendDraft(DraftEvent event, boolean textChanged) {
			if (textChanged) {
				_drafts.add(event.getText());
			}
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
