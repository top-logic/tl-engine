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
import com.top_logic.ai.chat.api.Observers;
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
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.ChatRuns;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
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
import com.top_logic.util.model.ModelService;

/**
 * What a window sees when it opens a conversation whose run is still going (issues #512, #544).
 *
 * <p>
 * A turn is written to the database when its run ends. Until then the whole of it - the user's
 * message, what the agent has said so far, the tool it is about to call, the approval it is parked
 * on - lives in the {@link ConversationLog} of the run, held by the conversation's
 * {@link ConversationRuntime}. A second tab, a reloaded page and a new login must be handed that
 * turn: a transcript that stopped at the <em>previous</em> turn would float the approval card above
 * the composer with no question above it, and stitch the decision under an unrelated turn.
 * </p>
 *
 * <p>
 * The other half is what happens when that run finishes: its answer goes to every chat UI observing
 * the conversation, not to one captured at run start, so a run whose window has closed still ends
 * the turn in every window that has the conversation open.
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


	/** The runtime of Nina's chat, which holds the run. */
	private ConversationRuntime _runtime;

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

		_runtime = ConversationRuntimes.of(chatId());
		ChatRuns.add(_runtime, _run);
		PendingInteractionRegistry.register(_taskId, nina, _runtime, _run);
	}

	@Override
	protected void tearDown() throws Exception {
		PendingInteractionRegistry.unregister(_taskId);
		_runtime.removeRun(_taskId);
		// Every test starts from what the database holds.
		ConversationRuntimes.deleted(chatId());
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
		String turns = turnsOf();

		assertTrue("The approval the run is parked on must be restored: " + turns, turns.contains(_approvalId));
		assertFalse("The run still waits for the answer: " + turns, turns.contains("INTERRUPTED"));
	}

	/**
	 * An approval of a run that has ended waits for nobody: the transcript says it lapsed, so that no
	 * window offers a card whose answer reaches no run.
	 */
	public void testAnApprovalOfARunThatEndedLapses() throws Exception {
		String approvalId = UUID.randomUUID().toString();
		// The live log of the chat shows the approval as it was announced.
		Turn copy = _runtime.chatState(nina).log().startTurn();
		copy.setUserParts(List.of(new Part.TextPart(
			UUID.randomUUID().toString(), Instant.now(), "Bitte loesche den Beleg")));
		copy.addAssistantPart(Part.ApprovalPart.pending(approvalId, Instant.now(), "call-2",
			"deleteObject", "{\"id\":\"Invoice:2\"}", "Modifies shared application data.",
			ToolMode.DATA_WRITE));
		runEnded();

		String turns = turnsOf();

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

	/**
	 * The run in flight says what its sender chose before anything of it is recorded, also an agent
	 * and a model this application does not have.
	 */
	public void testTheSettingsOfTheRunningTurnAreRestored() throws Exception {
		_run.setRunOptions(new ChatProcessor.ChatRunOptions("ChosenAgent", "chosen-model", false, List.of()));

		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_runtime, nina, chatId());

		assertEquals("ChosenAgent", detail.getLastAgent());
		assertEquals("chosen-model", detail.getLastModel());
	}

	/** Another account's window reaches none of this. */
	public void testAnotherAccountSeesNothingOfTheRun() throws Exception {
		assertNull("A chat that is not yours is not yours to read.",
			ChatTranscripts.sessionDetail(_runtime, otto, chatId()));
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
		try (Watcher b = watch(_runtime, nina)) {
			assertEquals("The window showing the chat is what the answer is addressed to.",
				List.of(b), ConversationRuntimes.of(chatId()).handlers());
		}
	}

	/** A window of the same account that has moved on to another chat is none of its business. */
	public void testAWindowShowingAnotherChatIsNotAddressed() {
		try (Watcher elsewhere = watch(ConversationRuntimes.detached(), nina)) {
			assertEquals("A window showing no chat of this run must not be told: ",
				List.of(), ConversationRuntimes.of(chatId()).handlersOf(nina));
		}
	}

	/** And another account's window never is, whatever it is showing. */
	public void testAnotherAccountsWindowIsNotAddressed() {
		try (Watcher ottos = watch(_runtime, otto)) {
			assertEquals("The chat belongs to Nina, and so does what is said about it.",
				List.of(), ConversationRuntimes.of(chatId()).handlersOf(nina));
		}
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
		try (Watcher a = watch(_runtime, nina); Watcher b = watch(_runtime, nina)) {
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
		Watcher closed = watch(_runtime, nina);
		closed.close();
		Watcher reloading = watch(_runtime, nina);
		reloading._active = false;
		try (Watcher elsewhere = watch(ConversationRuntimes.detached(), nina); Watcher inactive = reloading) {
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "Ich pruefe das "));

			assertEquals("A window whose stream was closed.", List.of(), closed._seen);
			assertEquals("A window whose stream is no longer active.", List.of(), inactive._seen);
			assertEquals("A window showing no chat of this run.", List.of(), elsewhere._seen);
		}
		assertEquals("A closed window is not addressed any more.",
			List.of(), ConversationRuntimes.of(chatId()).handlers());
	}

	/**
	 * Every chat control of a window - the page's conversation and the dock beside it - gets the
	 * delta, each once.
	 */
	public void testEveryControlOfAWindowGetsEachDeltaOnce() {
		try (Watcher page = watch(_runtime, nina); Watcher dock = watch(_runtime, nina)) {
			stream(new AgentEvent.TextDelta("run-1", 2, Instant.now(), "gerade"));

			assertEquals(List.of("gerade@6"), page._seen);
			assertEquals(List.of("gerade@6"), dock._seen);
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

		try (Watcher b = watch(_runtime, nina)) {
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
	 * What a run spent is counted once, in the chat it belongs to, however many windows show it.
	 */
	public void testTheRunsTokensAreCountedOnce() {
		long before = _runtime.chatState(nina).cumulativeUsage().outputTokens();
		try (Watcher a = watch(_runtime, nina); Watcher b = watch(_runtime, nina)) {
			stream(new AgentEvent.RunCompleted("run-1", 2, Instant.now(), StopReason.COMPLETE,
				new TokenUsage(100, 40, 0, 0, 0), Money.zero(Money.USD)));

			assertEquals("Counted once for the one chat both windows show.", before + 40,
				_runtime.chatState(nina).cumulativeUsage().outputTokens());
			assertEquals(List.of("RunCompleted"), a._seen);
			assertEquals(List.of("RunCompleted"), b._seen);
		}
	}

	/**
	 * A second tab shows the chat while the first one's run streams its answer into both. When the run
	 * ends, the second tab reads the chat back - and finds the turn the run recorded, because both
	 * tabs show the one log of the chat.
	 */
	public void testAWindowShowingTheChatReadsTheRunAnotherWindowRecorded() throws Exception {
		AgentSession chat = (AgentSession) ChatHistoryService.createSession("Zwei Tabs", nina);
		String chatId = chat.tHandle().getObjectName().toExternalForm();
		ConversationLog runs = new ConversationLog();
		recordRun(chat, runs, "Was war gestern?", "Gestern war Ruhe.");
		HistoryUtils.updateSessionRevision();
		ConversationRuntime shown = ConversationRuntimes.of(chatId);

		// The other tab's run writes into the log of the chat, which this tab shows as well.
		recordRun(chat, ConversationRuntimes.of(chatId).chatState(nina).log(), "Und heute?",
			"Heute kamen zwei Belege.");
		HistoryUtils.updateSessionRevision();

		String turns = ChatTranscripts.sessionDetail(shown, nina, chatId).getTurnsJson();
		assertTrue("The run of the other window must be shown: " + turns, turns.contains("Heute kamen zwei Belege."));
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
		ChatProcessor.streamForwarder(ConversationRuntimes.of(chatId()),
			ConversationRuntimes.of(chatId()).chatState(nina), nina,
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
		_runtime.removeRun(_taskId);
	}

	/**
	 * What a window without a run of its own - a second tab, a reloaded page, a new login - reads
	 * when Nina opens the chat there, as JSON.
	 */
	private String restore() throws Exception {
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_runtime, nina, chatId());
		assertNotNull("Nina's chat must be found.", detail);
		return DtoMapper.toJson(detail);
	}

	/** The turns a window reads when Nina opens the chat there, as JSON. */
	private String turnsOf() throws Exception {
		ChatSessionDetailResponse detail = ChatTranscripts.sessionDetail(_runtime, nina, chatId());
		assertNotNull("Nina's chat must be found.", detail);
		return detail.getTurnsJson();
	}

	/**
	 * The {@code run_state} frame a window without a run of its own sends Nina once the chat is open,
	 * as JSON ({@link RunStateFrame}).
	 */
	private String runState() {
		return DtoMapper.toJson(RunStateFrame.of(_runtime, nina));
	}

	/** Registers a chat UI of the given account observing the given conversation. */
	private static Watcher watch(ConversationRuntime runtime, Person account) {
		Watcher watcher = new Watcher(account);
		Observers.register(runtime, watcher);
		return watcher;
	}

	/** A chat UI that notes what a run shows it. */
	private static final class Watcher implements ChatEventHandler, AutoCloseable {

		private final Person _account;

		/** The events received: a delta as its text and end position, anything else by its kind. */
		final List<String> _seen = new ArrayList<>();

		boolean _active = true;

		Watcher(Person account) {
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
			Observers.unregister(this);
		}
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
				ConversationRuntimes.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE));
	}
}
