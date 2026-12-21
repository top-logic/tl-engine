/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
import com.top_logic.ai.chat.history.ChatScriptFunctions;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentResult;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.ExecutionStatus;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.util.model.ModelService;

/**
 * A background subagent ends long after the lead's turn that started it, and that turn was written
 * to the database when it ended - with the subagent still at work. Every window showing the
 * conversation sees the end: they share the conversation's log in memory
 * ({@link ConversationRuntime}), and a window opened later reads it from there or from the
 * database.
 *
 * <p>
 * The run is set up the way {@code ChatProcessor} sets one up and the subagent's end is recorded the
 * way {@code SubagentSpawner} records it: starting a real agent would need a provider and a model to
 * ask about something the log and the store decide on their own.
 * </p>
 */
public class TestSubagentEndInEveryWindow extends BasicTestCase {

	private static Person owner;

	/** The conversation, shared by every window that shows it. */
	private ConversationRuntime _runtime;

	private ConversationLogListener _listener;

	private String _chat;

	private Watcher _watcherB;

	private AgentExecution _lead;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("mia-with-two-windows");
		}
		TLObject chat = ChatHistoryService.createSession("Zwei Fenster", owner);
		HistoryUtils.updateSessionRevision();
		_chat = chat.tHandle().getObjectName().toExternalForm();

		_runtime = ConversationRuntimes.of(_chat);
		ConversationLog log = _runtime.chatState(owner).log();
		_listener = new ConversationLogListener(log);
		_listener.setParentListener(ChatProcessor.streamForwarder(_runtime, _runtime.chatState(owner), owner, _listener));

		// The lead's run: it starts a subagent and ends, writing its transcript, while the subagent
		// works on.
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution lead = store.beginExecution((AgentSession) chat, "lead-run-" + UUID.randomUUID(),
			"Albert", "model", null, null);
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(),
			"Zähle die Anmeldungen im Hintergrund.")));
		_listener.recordSubagentStarted("sa-1", "Counter", "Anmeldungen zählen", "call-1", false, lead);
		_lead = lead;
		log.completeTurn();
		store.finishExecution(lead, ExecutionStatus.COMPLETE, StopReason.COMPLETE, null, TokenUsage.EMPTY,
			ConversationLogSerializer.toDtos(List.of(turn)));
		HistoryUtils.updateSessionRevision();

		assertEquals(Part.SubagentStatus.RUNNING, subagentPart(storedLog()).status());
		_watcherB = new Watcher(owner);
		Observers.register(_runtime, _watcherB);
	}

	@Override
	protected void tearDown() throws Exception {
		Observers.unregister(_watcherB);
		super.tearDown();
	}

	/** The end is stored: a conversation read anew from the database shows it. */
	public void testTheEndIsStored() {
		subagentFinished();

		Part.SubagentPart part = subagentPart(storedLog());
		assertEquals(Part.SubagentStatus.DONE, part.status());
		assertEquals("Anmeldungen: 12", part.summary());
		assertEquals("Its transcript can be opened.", "child-run-1", part.childRunId());
	}

	/** The conversation in memory, which every window showing it reads, shows the end. */
	public void testTheConversationInMemorySeesTheEnd() {
		ConversationLog before = _runtime.chatState(owner).log();

		subagentFinished();

		assertSame(before, _runtime.chatState(owner).log());
		assertEquals(Part.SubagentStatus.DONE, subagentPart(before).status());
	}

	/** A window showing the chat is told at once, with where the subagent's card stands. */
	public void testAnOpenWindowIsToldWhereTheCardIs() {
		subagentFinished();

		assertEquals(1, _watcherB._ended.size());
		AgentEvent.SubagentCompleted end = _watcherB._ended.get(0);
		assertEquals("sa-1", end.subagentId());
		assertEquals("call-1", end.parentToolCallId());
		assertEquals("child-run-1", end.childRunId());
	}

	/**
	 * A window showing the chat is told when a queued subagent starts, though it receives none of the
	 * subagent's steps.
	 */
	public void testAnOpenWindowIsToldThatAQueuedSubagentStarted() {
		_listener.recordSubagentStarted("sa-2", "Counter", "Abmeldungen zählen", "call-2", true, _lead);

		_listener.recordSubagentRunning("sa-2");

		assertEquals(1, _watcherB._running.size());
		assertEquals("sa-2", _watcherB._running.get(0).subagentId());
	}

	/**
	 * A window shows the chat as the subagent ends: the chat list does not report the end as news,
	 * because the user saw it.
	 */
	public void testAWindowShowingTheChatSeesTheEnd() throws Exception {
		childRunEnded();
		subagentFinished();

		assertNull(ChatScriptFunctions.activity(chat()));
	}

	/** No window shows the chat as the subagent ends: the chat list reports it until it is opened. */
	public void testNoWindowShowingTheChatMakesTheEndNews() throws Exception {
		Observers.unregister(_watcherB);
		childRunEnded();
		subagentFinished();

		assertEquals(ChatScriptFunctions.NEWS, ChatScriptFunctions.activity(chat()));
	}

	/** The subagent's own run, recorded under the lead's, ended - a moment after the chat was shown. */
	private void childRunEnded() throws InterruptedException {
		Thread.sleep(5);
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentExecution child = store.beginExecution(chat(), "child-run-1", "Counter", "model", null, _lead);
		store.finishExecution(child, ExecutionStatus.COMPLETE, StopReason.COMPLETE, null, TokenUsage.EMPTY, null,
			null);
		HistoryUtils.updateSessionRevision();
	}

	private AgentSession chat() {
		return (AgentSession) ChatHistoryService.findAnySessionById(_chat);
	}

	private void subagentFinished() {
		_listener.recordSubagentCompleted("sa-1",
			new SubagentResult("Anmeldungen: 12", TokenUsage.EMPTY, 1000L, 2, StopReason.COMPLETE),
			"child-run-1");
		// The next request of a window moves its view to the newest commit, as the servlet does.
		HistoryUtils.updateSessionRevision();
	}

	/** The log of the lead's run as the database holds it. */
	private ConversationLog storedLog() {
		return ConversationLogSerializer.fromDtos(AgentExecutionStore.getInstance().readTurns(_lead));
	}

	private static Part.SubagentPart subagentPart(ConversationLog log) {
		List<Part.SubagentPart> found = new ArrayList<>();
		for (Turn turn : log.turns()) {
			for (Part part : turn.assistantParts()) {
				if (part instanceof Part.SubagentPart subagent) {
					found.add(subagent);
				}
			}
		}
		assertEquals(1, found.size());
		return found.get(0);
	}

	/** A chat UI of a window, noting the subagent ends it is told about. */
	private static final class Watcher implements ChatEventHandler {



		private final Person _account;

		final List<AgentEvent.SubagentCompleted> _ended = new ArrayList<>();

		final List<AgentEvent.SubagentRunning> _running = new ArrayList<>();

		Watcher(Person account) {
			_account = account;
		}

		@Override
		public Person getAccount() {
			return _account;
		}

		@Override
		public boolean isActive() {
			return true;
		}

		@Override
		public void onEvent(AgentEvent event) {
			if (event instanceof AgentEvent.SubagentCompleted completed) {
				_ended.add(completed);
			} else if (event instanceof AgentEvent.SubagentRunning running) {
				_running.add(running);
			}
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
				new TestSuite(TestSubagentEndInEveryWindow.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE));
	}
}
