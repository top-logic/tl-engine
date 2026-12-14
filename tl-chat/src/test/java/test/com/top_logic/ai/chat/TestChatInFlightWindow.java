/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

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
import com.top_logic.ai.chat.api.ChatEventHandlerRegistry;
import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.RunStateFrame;
import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.RunRecording;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * What a window sees when it opens a conversation whose run is still going (issues #512, #544).
 *
 * <p>
 * A turn is written to the database when its run ends. Until then the whole of it - the user's
 * message, what the agent has said so far, the tool it is about to call, the approval it is parked
 * on - lives in the {@link ConversationLog} of the window the run was started in. A second tab, a
 * reloaded page and a new login each load the conversation from what is persisted, so the transcript
 * they were handed stopped at the <em>previous</em> turn: the approval card floated above the
 * composer with no question above it, and once answered the decision was stitched under an
 * unrelated turn.
 * </p>
 *
 * <p>
 * The other half of the same defect is what happens when that run finishes. Its answer was sent to
 * the handler captured at run start, so a run whose window had closed logged "SSE handler closed, no
 * replacement found - dropping message_complete" and every window that did have the conversation
 * open went on showing a turn that had ended.
 * </p>
 *
 * <p>
 * The run is set up the way {@code ChatProcessor} sets one up: starting a real agent would need a
 * provider, a model and a tool catalog to ask about something the chat decides on its own.
 * </p>
 */
public class TestChatInFlightWindow extends BasicTestCase {

	private static Person nina;

	private static Person otto;

	private static TLObject ninasChat;


	/** The window the run was started in - the one that is gone by the time the tests look. */
	private TaskProgressTracker _windowA;

	/** The run of window A, as {@code ChatProcessor} would have left it while it works. */
	private AIProcessingState _run;

	/** The log the run records into: the previous turn, plus the one it is working on. */
	private ConversationLog _log;

	/** The listener holding the paragraph the run has streamed but not yet recorded. */
	private ConversationLogListener _listener;

	/** The run's task id, the key it is registered under. */
	private String _taskId;

	/** The correlation id of the approval the run is parked on. */
	private String _approvalId;

	/** The window the tests ask from: a second tab, a reloaded page, a new login. */
	private TaskProgressTracker _restored;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (nina == null) {
			nina = TestPerson.createPerson("nina-with-a-running-chat");
			otto = TestPerson.createPerson("otto-who-is-not-nina");
			ninasChat = ChatHistoryService.createSession("Ninas Chat", nina);
			// Created on the store's writer thread: this thread would otherwise not see the chat
			// until something else moved its revision on, and whichever test ran first could not
			// open it.
			HistoryUtils.updateSessionRevision();
		}

		_log = new ConversationLog();
		_listener = new ConversationLogListener(_log);
		recordFinishedTurn();
		_approvalId = recordOpenTurn();

		_run = new AIProcessingState();
		_taskId = UUID.randomUUID().toString();
		_run.setCurrentTaskId(_taskId);
		_run.setSessionId(chatId());
		_run.setConversationLog(_log);
		_run.setLogListener(_listener);
		_run.startProcessing();

		_windowA = new TaskProgressTracker();
		// The run's window showed the chat when the message was sent.
		assertTrue(_windowA.getSessionManager().switchSession(chatId(), nina));
		_windowA.addProcessingState(_taskId, _run);
		PendingInteractionRegistry.register(_taskId, nina, _windowA, _run);

		// Every test here asks from a window that has no run of its own, which is what a second tab,
		// a reloaded page and a new login all are to the server.
		_restored = new TaskProgressTracker();
		inWindow(_restored);
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		super.tearDown();
	}

	/**
	 * The defect itself: the restored transcript ends at the previous turn.
	 *
	 * <p>
	 * Everything the running turn has produced has to be in it, and the user's own message first of
	 * all - it is the question the approval card is about, and without it the card belongs to
	 * nothing.
	 * </p>
	 */
	public void testTheRunningTurnIsPartOfTheRestoredTranscript() throws Exception {
		String body = restore();

		assertTrue("The message that started the running turn must be restored: " + body,
			body.contains("Bitte aendere die Beschreibung"));
		assertTrue("What the agent has already said must be restored: " + body,
			body.contains("Dafuer brauche ich eine Freigabe."));
		assertTrue("The approval the run is parked on must be restored: " + body,
			body.contains(_approvalId));
	}

	/**
	 * In order, and inside the turn it belongs to.
	 *
	 * <p>
	 * This is what decides where the recorded decision ends up: a card the client appends because
	 * the turn was missing lands under whatever turn happens to be last.
	 * </p>
	 */
	public void testTheOpenTurnComesLastAndHoldsItsApproval() throws Exception {
		String body = restore();

		int previousTurn = body.indexOf("Was war letzte Woche");
		int userMessage = body.indexOf("Bitte aendere die Beschreibung");
		int answer = body.indexOf("Dafuer brauche ich eine Freigabe.");
		int approval = body.indexOf(_approvalId);

		assertTrue("The finished turn must still come first: " + body,
			previousTurn >= 0 && previousTurn < userMessage);
		assertTrue("The answer belongs after the message it answers: " + body,
			userMessage < answer);
		assertTrue("The approval belongs after the answer that announced it: " + body,
			answer < approval);
	}

	/**
	 * The paragraph the run is in the middle of writing is part of what is restored.
	 *
	 * <p>
	 * Streamed text is recorded at message boundaries, so between them the log is one unfinished
	 * sentence short of what the reader was watching. It is added to the snapshot and to nothing
	 * else - recording it stays the agent's own business.
	 * </p>
	 */
	public void testTheUnrecordedStreamIsRestoredToo() throws Exception {
		_listener.onEvent(new AgentEvent.TextDelta("run-1", 7, Instant.now(), "Ich pruefe das "));
		_listener.onEvent(new AgentEvent.TextDelta("run-1", 8, Instant.now(), "gerade"));

		String body = restore();

		assertTrue("What has streamed since the last recorded part must be shown: " + body,
			body.contains("Ich pruefe das gerade"));
		assertEquals("The snapshot must not have written it into the log.",
			"Ich pruefe das gerade", _listener.bufferedText());
	}

	/** While the run waits for the approval, the restored transcript says so. */
	public void testTheApprovalOfTheRunningTurnStillWaits() throws Exception {
		String turns = turnsOf(_restored);

		assertTrue("The approval the run is parked on must be restored: " + turns, turns.contains(_approvalId));
		assertFalse("The run still waits for the answer: " + turns, turns.contains("INTERRUPTED"));
	}

	/**
	 * An approval of a run that has ended waits for nobody: the transcript says it lapsed, so that no
	 * window offers a card whose answer reaches no run.
	 */
	public void testAnApprovalOfARunThatEndedLapses() throws Exception {
		TaskProgressTracker windowB = new TaskProgressTracker();
		assertTrue(windowB.getSessionManager().switchSession(chatId(), nina));
		String approvalId = UUID.randomUUID().toString();
		// The window's copy of the conversation shows the approval as it was announced.
		Turn copy = windowB.getSessionManager().getOrCreateConversationLog().startTurn();
		copy.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Bitte loesche den Beleg")));
		copy.addAssistantPart(Part.ApprovalPart.pending(approvalId, Instant.now(), "call-2",
			"deleteObject", "{\"id\":\"Invoice:2\"}", "Modifies shared application data.",
			ToolMode.DATA_WRITE));
		runEnded();

		String turns = turnsOf(windowB);

		assertTrue("The approval must still be shown: " + turns, turns.contains(approvalId));
		assertTrue("Nobody waits for its answer any more: " + turns,
			turns.contains("\"decision\":\"INTERRUPTED\""));
	}

	/** A run that has ended leaves the persisted transcript to answer, as it always did. */
	public void testAFinishedRunIsNotRestoredFromMemory() throws Exception {
		runEnded();

		String body = restore();

		assertFalse("A run nobody is working on must not be read out of a stale log: " + body,
			body.contains("Bitte aendere die Beschreibung"));
	}

	/** Another account's window reaches none of this. */
	public void testAnotherAccountSeesNothingOfTheRun() throws Exception {
		assertFalse("A chat that is not yours is not yours to open.",
			_restored.getSessionManager().switchSession(chatId(), otto));
		assertNull("A chat that is not yours is not yours to read.",
			ChatTranscripts.sessionDetail(_restored, otto, chatId()));
	}

	/**
	 * Whether the chat is working is a fact about the chat, not about the window asking.
	 *
	 * <p>
	 * A window told the conversation is idle offers a composer for a turn that is already under way,
	 * and no way to stop it.
	 * </p>
	 */
	public void testTheRestoredWindowIsToldTheChatIsWorking() throws Exception {
		restore();

		String body = runState();

		assertTrue("The run of another window must still make this chat busy: " + body,
			body.contains("\"processing\":true"));
	}

	/** A chat with no run is not reported as working. */
	public void testAnIdleChatStaysIdle() throws Exception {
		restore();
		runEnded();

		String body = runState();

		assertFalse("Nothing is running here: " + body, body.contains("\"processing\":true"));
	}

	/**
	 * The completion goes to whoever has the conversation open, not to the tab that started the run.
	 *
	 * <p>
	 * The "dropping message_complete" half of #512: window A is gone, window B has the chat open,
	 * and the answer has to reach B.
	 * </p>
	 */
	public void testTheCompletionReachesTheWindowThatIsAttached() {
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		try (Watcher b = watch(windowB, nina)) {
			assertEquals("The window showing the chat is what the answer is addressed to.",
				List.of(b), ChatEventHandlerRegistry.findViewers(chatId(), null));
		}
	}

	/** A window of the same account that has moved on to another chat is none of its business. */
	public void testAWindowShowingAnotherChatIsNotAddressed() {
		try (Watcher elsewhere = watch(new TaskProgressTracker(), nina)) {
			assertEquals("A window showing no chat of this run must not be told: ",
				List.of(), ChatEventHandlerRegistry.findForSession(nina, chatId()));
		}
	}

	/** And another account's window never is, whatever it is showing. */
	public void testAnotherAccountsWindowIsNotAddressed() {
		TaskProgressTracker ottosWindow = new TaskProgressTracker();
		ottosWindow.getSessionManager().switchSession(chatId(), nina);
		try (Watcher ottos = watch(ottosWindow, otto)) {
			assertEquals("The chat belongs to Nina, and so does what is said about it.",
				List.of(), ChatEventHandlerRegistry.findForSession(nina, chatId()));
		}
	}

	/**
	 * With nobody watching, the window the run was started in is the address - which is what every
	 * run had before this. The turn is recorded either way, so a dropped frame loses nothing.
	 */
	public void testWithNobodyAttachedTheRunsOwnWindowIsTheAddress() {
		Watcher own = new Watcher(_windowA, nina);

		assertEquals(List.of(own), ChatEventHandlerRegistry.findViewers(chatId(), own));
		assertEquals(List.of(), ChatEventHandlerRegistry.findViewers(chatId(), null));
	}

	/**
	 * The run streams to every window showing its conversation, not only to the one it was started
	 * in (issue #544).
	 *
	 * <p>
	 * Before, the second window was shown the snapshot and the completion, and nothing in between:
	 * it looked frozen for as long as the run wrote.
	 * </p>
	 */
	public void testTheRunStreamsToEveryWindowShowingTheChat() {
		_windowA.getSessionManager().switchSession(chatId(), nina);
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		try (Watcher a = watch(_windowA, nina); Watcher b = watch(windowB, nina)) {
			stream(new AgentEvent.TurnStarted("run-1", 2, Instant.now()));
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "Ich pruefe das "));
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "gerade"));

			List<String> expected = List.of("TurnStarted", "Ich pruefe das @15", "gerade@21");
			assertEquals("The window that started the run.", expected, a._seen);
			assertEquals("The window that opened the chat later.", expected, b._seen);
		}
	}

	/**
	 * A window that is gone, or that shows another chat, is told nothing - and nothing is left
	 * registered for it.
	 */
	public void testAWindowThatIsGoneGetsNothing() {
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		Watcher closed = watch(windowB, nina);
		closed.close();
		TaskProgressTracker windowC = new TaskProgressTracker();
		windowC.getSessionManager().switchSession(chatId(), nina);
		Watcher reloading = watch(windowC, nina);
		reloading._active = false;
		try (Watcher elsewhere = watch(new TaskProgressTracker(), nina); Watcher inactive = reloading) {
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "Ich pruefe das "));

			assertEquals("A window whose stream was closed.", List.of(), closed._seen);
			assertEquals("A window whose stream is no longer active.", List.of(), inactive._seen);
			assertEquals("A window showing no chat of this run.", List.of(), elsewhere._seen);
		}
		assertEquals("A closed window is not addressed any more.",
			List.of(), ChatEventHandlerRegistry.findStreamTargets(_windowA, chatId()));
	}

	/**
	 * A window that has just reconnected is one window: its newest stream gets the delta, once.
	 */
	public void testAReconnectedWindowGetsEachDeltaOnce() {
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		try (Watcher old = watch(windowB, nina); Watcher current = watch(windowB, nina)) {
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "gerade"));

			assertEquals(List.of(), old._seen);
			assertEquals(List.of("gerade@6"), current._seen);
		}
	}

	/**
	 * The snapshot says where in the run's text it ends, and the deltas say where they end: a window
	 * joining mid-run takes every delta beyond its snapshot and none within it.
	 */
	public void testTheSnapshotAndTheStreamJoinWithoutAGapOrAnOverlap() throws Exception {
		_listener.onEvent(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "Ich pruefe das "));

		String body = restore();
		assertTrue("The snapshot holds the text so far: " + body, body.contains("Ich pruefe das "));
		assertTrue("The snapshot says where it ends: " + body,
			body.contains("\"inFlight\":{\"streamedChars\":15}"));

		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		try (Watcher b = watch(windowB, nina)) {
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "gerade"));

			assertEquals("The first delta after the snapshot starts where the snapshot ends.",
				List.of("gerade@21"), b._seen);
		}
	}

	/** A conversation with no run in flight has no stream to join. */
	public void testAnIdleChatHasNoStreamPosition() throws Exception {
		runEnded();

		assertFalse(restore().contains("inFlight"));
	}

	/**
	 * What a run spent is counted once, in the window it belongs to, however many windows show it.
	 */
	public void testTheRunsTokensAreCountedOnce() {
		_windowA.getSessionManager().switchSession(chatId(), nina);
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		long before = _windowA.getCumulativeUsage().outputTokens();
		try (Watcher a = watch(_windowA, nina); Watcher b = watch(windowB, nina)) {
			stream(new AgentEvent.RunCompleted("run-1", 2, Instant.now(), StopReason.COMPLETE,
				new TokenUsage(100, 40, 0, 0, 0), Money.zero(Money.USD)));

			assertEquals(before + 40, _windowA.getCumulativeUsage().outputTokens());
			assertEquals(0, windowB.getCumulativeUsage().outputTokens());
			assertEquals(List.of("RunCompleted"), b._seen);
		}
	}

	/**
	 * A window that only watched the run reads the conversation back when it ends.
	 *
	 * <p>
	 * It loaded the conversation before the run's turn was recorded, and the turn is written to the
	 * database and to the run's own window, not to it. Reading the chat back served that old copy,
	 * and the finished turn vanished from the window that had just watched it being written.
	 * </p>
	 */
	public void testAWatchingWindowDropsItsOldCopyOfTheChat() {
		TaskProgressTracker windowB = new TaskProgressTracker();
		windowB.getSessionManager().switchSession(chatId(), nina);
		int recorded = windowB.getSessionManager().getOrCreateConversationLog().turnCount();
		Turn stale = windowB.getSessionManager().getOrCreateConversationLog().startTurn();
		stale.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Nur in diesem Fenster")));

		windowB.getSessionManager().markChangedElsewhere(chatId());
		// The window's next request - reading the chat back - switches to it again.
		windowB.getSessionManager().switchSession(chatId(), nina);

		assertEquals("The chat is what the database holds, not what this window had.",
			recorded, windowB.getSessionManager().getOrCreateConversationLog().turnCount());
		assertEquals("It is still the chat this window is showing.",
			chatId(), windowB.getActiveSessionId());
	}

	/**
	 * A second tab shows the chat while the first one's run streams its answer into both. When the run
	 * ends, the second tab reads the chat back - and must find the turn the run recorded, not its own
	 * copy from before the run.
	 */
	public void testAWindowShowingTheChatReadsTheRunAnotherWindowRecorded() throws Exception {
		AgentSession chat = (AgentSession) ChatHistoryService.createSession("Zwei Tabs", nina);
		String chatId = chat.tHandle().getObjectName().toExternalForm();
		ConversationLog runs = new ConversationLog();
		recordRun(chat, runs, "Was war gestern?", "Gestern war Ruhe.");
		HistoryUtils.updateSessionRevision();
		TaskProgressTracker windowB = new TaskProgressTracker();
		assertTrue(windowB.getSessionManager().switchSession(chatId, nina));

		recordRun(chat, runs, "Und heute?", "Heute kamen zwei Belege.");
		HistoryUtils.updateSessionRevision();
		windowB.getSessionManager().markChangedElsewhere(chatId);

		String turns = ChatTranscripts.sessionDetail(windowB, nina, chatId).getTurnsJson();
		assertTrue("The run of the other window must be shown: " + turns, turns.contains("Heute kamen zwei Belege."));
		assertTrue("The window still shows the chat.", chatId.equals(windowB.getActiveSessionId()));
	}

	/**
	 * The window whose own run works keeps the copy of the chat that run writes into, even when the
	 * copy is marked as changed elsewhere; the mark waits for a read after the run.
	 */
	public void testTheWindowOfTheRunningRunKeepsItsCopyOfTheChat() throws Exception {
		ConversationLog copy = _windowA.getSessionManager().getOrCreateConversationLog();
		_windowA.getSessionManager().markChangedElsewhere(chatId());

		ChatTranscripts.sessionDetail(_windowA, nina, chatId());

		assertSame("The copy the run writes into is not replaced while the run works.",
			copy, _windowA.getSessionManager().getOrCreateConversationLog());

		_run.completeSuccessfully();
		ChatTranscripts.sessionDetail(_windowA, nina, chatId());

		assertNotSame("After the run the copy marked as changed elsewhere is read afresh.",
			copy, _windowA.getSessionManager().getOrCreateConversationLog());
	}

	/** Records one finished run of the given chat, as a run of another window leaves it behind. */
	private static void recordRun(AgentSession chat, ConversationLog log, String question, String answer) {
		Turn turn = log.startTurn();
		turn.setUserParts(List.of(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), question)));
		RunRecording recording = RunRecording.open("TL_SingleAgent", chat, null, null, log, null);
		String runId = UUID.randomUUID().toString();
		Instant now = Instant.now();
		TokenUsage usage = new TokenUsage(100, 20, 0, 0, 0);
		recording.onEvent(new AgentEvent.RunStarted(runId, 0, now, "claude-opus-5-5"));
		recording.onEvent(new AgentEvent.TurnStarted(runId, 1, now));
		recording.onEvent(new AgentEvent.TextDelta(runId, 1, now, answer));
		recording.onEvent(new AgentEvent.TurnCompleted(runId, 1, now, usage, List.of()));
		recording.onEvent(new AgentEvent.RunCompleted(runId, 1, now, StopReason.COMPLETE, usage,
			new Money(0.002, Money.USD)));
		recording.finish(answer);
	}

	/** Passes an event through the run's listeners in the order {@code ChatProcessor} chains them. */
	private void stream(AgentEvent event) {
		_listener.onEvent(event);
		ChatProcessor.streamForwarder(_windowA, _windowA.getSessionManager().getChatState(chatId()), nina,
			_listener).onEvent(event);
	}

	/** The finished turn of the conversation, as a previous run left it behind. */
	private void recordFinishedTurn() {
		Turn done = _log.startTurn();
		done.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Was war letzte Woche?")));
		done.addAssistantPart(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Drei Belege sind eingegangen."));
		_log.completeTurn();
	}

	/**
	 * The turn the run is working on: the user's message, the answer so far, and the approval the
	 * agent thread is parked on.
	 *
	 * @return The approval's correlation id.
	 */
	private String recordOpenTurn() {
		Turn open = _log.startTurn();
		open.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Bitte aendere die Beschreibung")));
		open.addAssistantPart(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Dafuer brauche ich eine Freigabe."));
		String approvalId = UUID.randomUUID().toString();
		open.addAssistantPart(Part.ApprovalPart.pending(approvalId, Instant.now(), "call-1",
			"editText", "{\"objectId\":\"Invoice:1\"}", "Modifies shared application data.",
			ToolMode.DATA_WRITE));
		return approvalId;
	}

	/** Tears the run down the way {@code ChatProcessor} tears a finished one down. */
	private void runEnded() {
		_run.completeSuccessfully();
		PendingInteractionRegistry.unregister(_taskId);
		_windowA.removeProcessingState(_taskId);
	}

	/**
	 * What the restored window reads when Nina opens the chat there, as JSON: the open (the
	 * {@code selectSession} command of a chat control), then the transcript.
	 */
	private String restore() throws Exception {
		assertTrue(_restored.getSessionManager().switchSession(chatId(), nina));
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_restored, nina, chatId());
		assertNotNull("Nina's chat must be found.", detail);
		return DtoMapper.toJson(detail);
	}

	/** The turns the given window reads when Nina opens the chat there, as JSON. */
	private String turnsOf(TaskProgressTracker window) throws Exception {
		assertTrue(window.getSessionManager().switchSession(chatId(), nina));
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(window, nina, chatId());
		assertNotNull("Nina's chat must be found.", detail);
		return detail.getTurnsJson();
	}

	/**
	 * The {@code run_state} frame the restored window sends Nina once the chat is open, as JSON - what
	 * the chat's stream says when it is attached or asked again ({@link RunStateFrame}).
	 */
	private String runState() {
		return DtoMapper.toJson(RunStateFrame.of(_restored, nina));
	}

	/** Registers a chat UI of the given account for the given window. */
	private static Watcher watch(TaskProgressTracker window, Person account) {
		Watcher watcher = new Watcher(window, account);
		ChatEventHandlerRegistry.register(watcher);
		return watcher;
	}

	/** A chat UI that notes what a run shows it. */
	private static final class Watcher implements ChatEventHandler, AutoCloseable {

		private final TaskProgressTracker _window;

		private final Person _account;

		/** The events received: a delta as its text and end position, anything else by its kind. */
		final List<String> _seen = new ArrayList<>();

		boolean _active = true;

		Watcher(TaskProgressTracker window, Person account) {
			_window = window;
			_account = account;
		}

		@Override
		public TaskProgressTracker getTracker() {
			return _window;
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
			_seen.add(event.getClass().getSimpleName());
		}

		@Override
		public void onTextDelta(AgentEvent.TextDelta delta, long end) {
			_seen.add(delta.text() + "@" + end);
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
		public void sendInteractionResolved(InteractionResolvedEvent event) {
			// Not what this test asks about.
		}

		@Override
		public void close() {
			ChatEventHandlerRegistry.unregister(this);
		}
	}

	/** Makes the given window the one the next request arrives from. */
	private static void inWindow(TaskProgressTracker window) {
		TLSubSessionContext subSession = TLContextManager.getSubSession();
		assertNotNull("The test needs a sub-session to hang the tracker on.", subSession);
		ChatSessionRegistry.register(subSession, null, window);
	}

	private static String chatId() {
		return ninasChat.tHandle().getObjectName().toExternalForm();
	}

	/** */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatInFlightWindow.class),
				ModelService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE));
	}
}
