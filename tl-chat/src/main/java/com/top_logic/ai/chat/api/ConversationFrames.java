/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.chat.api.messages.ApprovalRequiredEvent;
import com.top_logic.ai.chat.api.messages.ApprovalResolvedEvent;
import com.top_logic.ai.chat.api.messages.CompactionStartedEvent;
import com.top_logic.ai.chat.api.messages.ContextCompositionEvent;
import com.top_logic.ai.chat.api.messages.DelegationEventWrapper;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.LeadWakesExhaustedEvent;
import com.top_logic.ai.chat.api.messages.LeadWokenEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ModelSwitchedEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RetryScheduledEvent;
import com.top_logic.ai.chat.api.messages.RunCompletedEvent;
import com.top_logic.ai.chat.api.messages.RunStartedEvent;
import com.top_logic.ai.chat.api.messages.MessageSentEvent;
import com.top_logic.ai.chat.api.messages.RunWaitingEvent;
import com.top_logic.ai.chat.api.messages.SubagentMessageDto;
import com.top_logic.ai.chat.api.messages.SubagentMessagesReadEvent;
import com.top_logic.ai.chat.api.messages.SubagentStatusEvent;
import com.top_logic.ai.chat.api.messages.TaskUpdateEvent;
import com.top_logic.ai.chat.api.messages.TextDeltaEvent;
import com.top_logic.ai.chat.api.messages.ThinkingDeltaEvent;
import com.top_logic.ai.chat.api.messages.ToolCompletedEvent;
import com.top_logic.ai.chat.api.messages.ToolDeniedEvent;
import com.top_logic.ai.chat.api.messages.ToolFailedEvent;
import com.top_logic.ai.chat.api.messages.ToolStartedEvent;
import com.top_logic.ai.chat.api.messages.TransactionCommittedEvent;
import com.top_logic.ai.chat.api.messages.TransactionRolledBackEvent;
import com.top_logic.ai.chat.api.messages.TurnCompletedEvent;
import com.top_logic.ai.chat.api.messages.TurnStartedEvent;
import com.top_logic.ai.chat.api.messages.WokenSubagent;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.ChatState;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.ai.tool.api.json.JsonEscape;
import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentInbox;
import com.top_logic.ai.core.agent.subagent.SubagentNews;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.model.AgentSession;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * The frames one chat control of a browser window shows of the conversation it observes: a
 * {@link ChatEventHandler} that renders what the runs of the conversation do into frames and hands
 * them to the control in batches.
 *
 * <p>
 * Receives agent events directly via {@link #onEvent(AgentEvent)}, buffers them in a
 * {@link ConcurrentLinkedQueue}, and writes them every 50ms: each event becomes a frame
 * <code>{"event": "text_delta", "data": {...}}</code>, and the frames of one cycle go to the
 * {@link FrameSink} together, which delivers them as a transient state of its control
 * ({@code ReactControl.sendTransientStateAsync}). User interaction events from
 * {@link UserInteractionStore} are polled during the cycle because they originate outside the agent
 * event system.
 * </p>
 *
 * <p>
 * A control observes the conversation it shows while it is displayed: {@link #start()} registers
 * this encoder with the runtime of the conversation
 * ({@link ConversationRuntime#addHandler(ChatEventHandler)}), and {@link #stop()} ends that; a
 * control that shows another conversation starts another encoder. The registration is what makes the
 * window one that shows the conversation, which waking a lead for subagent news and marking a
 * result seen go by. Frames the sink cannot deliver - the control is not rendered yet - are kept
 * for the next cycle, at most {@link #MAX_UNDELIVERED}; the full state of the control carries what
 * they would have told.
 * </p>
 *
 * <p>
 * A control that shows only part of a run - whether it works, what it cited - names the frames it
 * reads ({@link #ConversationFrames(ConversationRuntime, Person, Locale, Set, FrameSink) events});
 * the others are not delivered to it.
 * </p>
 *
 * <p>
 * The windows of every account that may read the conversation get its frames. What the runs ask is
 * told to the others without a decision to make ({@link #onAnothersApproval(AgentEvent)}), a draft only
 * to its own account. An account that loses the right to read the conversation gets nothing more: the
 * right is checked before a message or a run is told, and while an answer is streamed.
 * </p>
 *
 * <p>
 * Frame types emitted:
 * </p>
 * <ul>
 * <li>{@link #MESSAGE_SENT} - A message was sent, its run has not started yet</li>
 * <li>{@code run_started}, {@code run_completed} - Run lifecycle</li>
 * <li>{@code turn_started}, {@code turn_completed} - Turn lifecycle</li>
 * <li>{@code text_delta}, {@code thinking_delta} - LLM streaming</li>
 * <li>{@code tool_started}, {@code tool_completed}, {@code tool_failed}, {@code tool_denied}, {@code tool_progress} - Tool lifecycle</li>
 * <li>{@code approval_required}, {@code approval_resolved}, {@code interaction_resolved}, {@code approval_mode} - Approval flow</li>
 * <li>{@code lock_acquired}, {@code lock_failed} - Edit lock</li>
 * <li>{@code tx_began}, {@code tx_committed}, {@code tx_rollback} - Transactions</li>
 * <li>{@code compaction_started} - Context compaction</li>
 * <li>{@code subagent_started}, {@code subagent_running}, {@code subagent_completed}, {@code subagent_failed}, {@code subagent_cancelled} - Background subagents</li>
 * <li>{@code lead_woken}, {@code lead_wakes_exhausted} - A lead turn started for subagents' news, or not started any more</li>
 * <li>{@code provider_error} - Unrecoverable provider errors</li>
 * <li>{@code message_complete} - Final assistant message with HTML</li>
 * <li>{@code user_interaction} - Polled from UserInteractionStore</li>
 * <li>{@link #RUN_WAITING} - A send's run waits for a free worker, or no longer does</li>
 * </ul>
 */
public class ConversationFrames implements ChatEventHandler {

	/** Name of the frame that brings a message that was sent, see {@link #sendMessageSent(AnsweredTurn)}. */
	public static final String MESSAGE_SENT = "message_sent";

	/** Name of the frame that says that a run started. */
	public static final String RUN_STARTED = "run_started";

	/** Name of the frame that says that a run ended. */
	public static final String RUN_COMPLETED = "run_completed";

	/** Name of the frame that carries the final answer of a run. */
	public static final String MESSAGE_COMPLETE = "message_complete";

	/** Name of the frame that says that a run ended with an error of its provider. */
	public static final String PROVIDER_ERROR = "provider_error";

	/** Name of the frame that says where a send's run waits for a free worker, see {@link #sendRunWaiting}. */
	public static final String RUN_WAITING = "run_waiting";

	/**
	 * Name of the frame of the text and files the account has not sent yet, after the text changed in
	 * another place, see {@link #sendDraft(DraftEvent, boolean)}.
	 */
	public static final String DRAFT = "draft";

	/**
	 * Name of the frame of the text and files the account has not sent yet, after the files changed;
	 * its text is not applied, see {@link #sendDraft(DraftEvent, boolean)}.
	 */
	public static final String DRAFT_FILES = "draft_files";

	/** Name of the frame of an approval or a question that waits for the user. */
	static final String USER_INTERACTION = "user_interaction";

	/**
	 * How many frames are kept for a control that cannot take them; beyond that they are dropped, and
	 * the full state of the control is what tells it.
	 */
	public static final int MAX_UNDELIVERED = 2000;

	private static final long FLUSH_INTERVAL_MS = 50;

	/** How long an account that may read the conversation is taken to keep that right within a turn. */
	private static final long ACCESS_CHECK_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1);

	/**
	 * Where the frames of one cycle go.
	 */
	@FunctionalInterface
	public interface FrameSink {

		/**
		 * Delivers the frames of one cycle, each written by {@link ConversationFrames#frame(String,
		 * String)}, in the order they were produced.
		 *
		 * <p>
		 * Called on the thread of the cycle, one cycle at a time.
		 * </p>
		 *
		 * @return Whether the frames were delivered; frames that were not are handed again with the
		 *         next cycle.
		 */
		boolean deliver(List<String> frames);
	}

	private final ConversationRuntime _runtime;

	/** Told when another chat UI starts or stops observing the conversation; may be <code>null</code>. */
	private volatile Runnable _observersListener;

	/**
	 * The browser window in which this encoder's control shows the conversation outside a
	 * {@code <chat-dock>}, <code>null</code> for a control in a dock or one that shows no transcript.
	 *
	 * @see #shownOutsideDockIn(Object)
	 */
	private volatile Object _outsideDockWindow;

	/** The signed-in account the control acts for; may be <code>null</code>. */
	private final Person _account;

	/**
	 * The language in which this encoder writes the texts it resolves itself.
	 *
	 * <p>
	 * The cycle runs on a thread of the {@link ChatThreads} without a session, where a text would be
	 * resolved in the default language.
	 * </p>
	 */
	private final Locale _locale;

	/** The names of the frames delivered, <code>null</code> for all. */
	private final Set<String> _events;

	private final FrameSink _sink;

	/**
	 * The frames of the current cycle, each written by {@link #frame(String, String)}, and those
	 * the sink did not take before.
	 *
	 * <p>
	 * Written while holding this encoder's monitor, by the cycle.
	 * </p>
	 */
	private final List<String> _frames = new ArrayList<>();

	/** What the current cycle has to tell; kept for the next one while the access cannot be checked. */
	private final List<Object> _drained = new ArrayList<>();

	/** Whether {@link #isReadable()} was decided before. */
	private boolean _checked;

	/** The {@link System#nanoTime()} of the last decision of {@link #isReadable()}. */
	private long _lastCheck;

	/** See {@link #setAccessLostListener(Runnable)}. */
	private volatile Runnable _accessLostListener;

	private final AtomicBoolean _closed = new AtomicBoolean(false);

	/** This encoder among the observers of the window's conversation, while it is started. */
	private volatile Registration _observation;

	/**
	 * The context window the frames of the current run carry when a {@link ConversationBackend}
	 * answers it, {@code null} while the framework's agent does.
	 *
	 * <p>
	 * Decided when the run starts, on the thread of the run.
	 * </p>
	 */
	private volatile Integer _runContextWindow;

	/**
	 * Everything still to be written, in the order it was produced.
	 *
	 * <p>
	 * Holds two kinds: an {@link AgentEvent}, rendered at flush time because it reads state that is
	 * only settled then, and a {@link Frame} that is already rendered. One queue rather than two,
	 * because the ordering between the kinds is the point: a message-complete written straight out
	 * overtook the text deltas still waiting here, and the browser dropped the tail of every answer.
	 * </p>
	 */
	private final ConcurrentLinkedQueue<Object> _eventQueue = new ConcurrentLinkedQueue<>();

	/** A frame whose payload is already known, queued to keep its place. */
	private record Frame(String type, String data) {
		// Pure data.
	}

	/** The start of a run with the turn it answers, queued to keep its place. */
	private record RunStart(AgentEvent.RunStarted started, AnsweredTurn turn) {
		// Pure data.
	}

	/** The start of a turn by the news of subagents, queued to keep its place. */
	private record LeadWake(AgentEvent.LeadWoken woken, String turnId) {
		// Pure data.
	}

	/** An approval asked of another account, or its end, queued to keep its place. */
	private record AnothersApproval(AgentEvent event) {
		// Pure data.
	}

	/** Tracks already-emitted user interaction request IDs to avoid duplicates. */
	private final Set<String> _emittedInteractionIds = new HashSet<>();

	private ScheduledFuture<?> _flushTask;

	/**
	 * Creates a {@link ConversationFrames} for one chat control of a browser window.
	 *
	 * @param runtime
	 *        The conversation the control shows.
	 * @param account
	 *        The signed-in account the control acts for; what makes the window one of the account's
	 *        when another of them answers a request. May be <code>null</code>.
	 * @param locale
	 *        The language of the window's session, in which the texts of a sign-in card are
	 *        written.
	 * @param events
	 *        The names of the frames the control reads, <code>null</code> for all.
	 * @param sink
	 *        Where the frames go.
	 */
	public ConversationFrames(ConversationRuntime runtime, Person account, Locale locale, Set<String> events,
			FrameSink sink) {
		_runtime = runtime;
		_account = account;
		_locale = locale;
		_events = events;
		_sink = sink;
	}

	/**
	 * One frame as a batch carries it: an object of the frame's name and its payload.
	 */
	public static String frame(String event, String data) {
		return "{\"event\":\"" + JsonEscape.escape(event) + "\",\"data\":" + data + "}";
	}

	/**
	 * A batch of frames as a chat control delivers it: <code>{"seq": n, "frames": [...]}</code>,
	 * the frames as {@link ConversationFrames#frame(String, String)} wrote them.
	 */
	public static final class Batch implements DataObject {

		/** Field of the number of the batch. */
		public static final String SEQ = "seq";

		/** Field of the frames of the batch. */
		public static final String FRAMES = "frames";

		private final long _seq;

		private final List<String> _frames;

		/**
		 * Creates a {@link Batch}.
		 *
		 * @param seq
		 *        The number of the batch, one above the number of the batch before.
		 * @param frames
		 *        The frames, each written by {@link ConversationFrames#frame(String, String)}.
		 */
		public Batch(long seq, List<String> frames) {
			_seq = seq;
			_frames = frames;
		}

		@Override
		public void writeTo(JsonWriter out) throws IOException {
			out.beginObject();
			writeContent(out);
			out.endObject();
		}

		@Override
		public void writeContent(JsonWriter out) throws IOException {
			out.name(SEQ);
			out.value(_seq);
			out.name(FRAMES);
			out.beginArray();
			for (String frame : _frames) {
				out.jsonValue(frame);
			}
			out.endArray();
		}

		@Override
		public void readContent(JsonReader in) {
			throw new UnsupportedOperationException("A batch is written only.");
		}
	}

	/** The conversation this encoder observes. */
	public ConversationRuntime getRuntime() {
		return _runtime;
	}

	/**
	 * Sets what is told when another chat UI starts or stops observing the conversation.
	 *
	 * @param listener
	 *        Called on the thread of the change; must not block. <code>null</code> for nothing.
	 */
	public void setObserversListener(Runnable listener) {
		_observersListener = listener;
	}

	/**
	 * Sets what is told when the account lost the right to read the conversation. The encoder has
	 * stopped then, without delivering what it had to tell.
	 *
	 * @param listener
	 *        Called on the thread of the cycle; <code>null</code> for nothing.
	 */
	public void setAccessLostListener(Runnable listener) {
		_accessLostListener = listener;
	}

	/**
	 * Marks this encoder as the one of a control that shows the conversation outside a
	 * {@code <chat-dock>} in the given browser window: a dock of that window that holds the same
	 * conversation stands down while it is observed so.
	 *
	 * @param window
	 *        The sub-session of the window, <code>null</code> for none.
	 */
	public void shownOutsideDockIn(Object window) {
		_outsideDockWindow = window;
	}

	/**
	 * Whether this encoder's control shows the conversation outside a {@code <chat-dock>} in the
	 * given browser window.
	 *
	 * @see #shownOutsideDockIn(Object)
	 */
	public boolean isShownOutsideDockIn(Object window) {
		return window != null && window == _outsideDockWindow && !_closed.get();
	}

	@Override
	public void observersChanged() {
		Runnable listener = _observersListener;
		if (listener != null && !_closed.get()) {
			listener.run();
		}
	}

	@Override
	public void sendDraft(DraftEvent event, boolean textChanged) {
		enqueue(textChanged ? DRAFT : DRAFT_FILES, DtoMapper.toJson(event));
	}

	@Override
	public Person getAccount() {
		return _account;
	}

	@Override
	public boolean isActive() {
		return !_closed.get();
	}

	/**
	 * Starts observing the conversation the control's window shows, and writing its frames.
	 *
	 * @return Whether the encoder was started. It is not while the {@link ChatThreads} are not
	 *         running or shut down; this encoder is then stopped.
	 */
	public boolean start() {
		ChatThreads threads = ChatThreads.getInstance();
		if (threads == null) {
			return notStarted("the chat threads are not running.");
		}

		_observation = _runtime.addHandler(this);

		try {
			_flushTask = threads.streams().scheduleWithFixedDelay(
				this::flushAndPoll,
				FLUSH_INTERVAL_MS,
				FLUSH_INTERVAL_MS,
				TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException ex) {
			// The service was shut down in the meantime.
			return notStarted(ex.getMessage());
		}
		return true;
	}

	private boolean notStarted(String reason) {
		Logger.info("Chat frames not started: " + reason, ConversationFrames.class);
		stop();
		return false;
	}

	/**
	 * Stops observing the conversation and releases resources.
	 */
	public void stop() {
		if (_closed.compareAndSet(false, true)) {
			Registration observation = _observation;
			if (observation != null) {
				observation.dispose();
			}
			if (_flushTask != null) {
				_flushTask.cancel(false);
			}
		}
	}

	/**
	 * Queues the event for the next flush.
	 *
	 * <p>
	 * Called on the thread of the run, which works in the context of the window the message was
	 * sent in. The message of a provider error is worded here, in that user's language
	 * ({@link ChatProcessor#providerErrorMessage(AgentEvent.ProviderError)}): the flush runs on a
	 * worker without a user.
	 * </p>
	 */
	@Override
	public void onEvent(AgentEvent rawEvent) {
		AgentEvent event = inUserLanguage(rawEvent);
		if (_closed.get()) {
			// The run read the observers before this handler stopped; the handler of the window's
			// newer attach is among them as well.
			return;
		}
		if (event instanceof AgentEvent.RunStarted) {
			// On the thread of the run, which can ask what answers the conversation.
			_runContextWindow = backendContextWindow(_runtime, _account);
		}
		_eventQueue.add(event);
	}

	@Override
	public void onRunStarted(AgentEvent.RunStarted started, AnsweredTurn turn) {
		if (_closed.get()) {
			return;
		}
		_runContextWindow = backendContextWindow(_runtime, _account);
		_eventQueue.add(new RunStart(started, turn));
	}

	@Override
	public void onAnothersApproval(AgentEvent event) {
		if (_closed.get()) {
			return;
		}
		_eventQueue.add(new AnothersApproval(event));
	}

	@Override
	public void onLeadWoken(AgentEvent.LeadWoken woken, String turnId) {
		if (_closed.get()) {
			return;
		}
		_eventQueue.add(new LeadWake(woken, turnId));
	}

	/**
	 * The given event with the message of a provider error - also one a subagent reported - in the
	 * language of the current thread, see {@link ChatProcessor#providerErrorMessage(AgentEvent.ProviderError)}.
	 */
	private static AgentEvent inUserLanguage(AgentEvent event) {
		if (event instanceof AgentEvent.ProviderError e && e.messageKey() != null) {
			return new AgentEvent.ProviderError(e.runId(), e.turnNumber(), e.timestamp(), e.kind(),
				ChatProcessor.providerErrorMessage(e));
		}
		if (event instanceof AgentEvent.DelegatedEvent d) {
			AgentEvent child = inUserLanguage(d.childEvent());
			if (child != d.childEvent()) {
				return new AgentEvent.DelegatedEvent(d.runId(), d.turnNumber(), d.timestamp(), d.subagentId(),
					d.delegationToolCallId(), child);
			}
		}
		return event;
	}

	/**
	 * The context window a {@link ConversationBackend} answering the given chat reports, {@code null}
	 * for a chat the framework's agent answers, whose window is that of its memory.
	 */
	static Integer backendContextWindow(ConversationRuntime runtime, Person owner) {
		if (runtime == null) {
			return null;
		}
		String sessionId = runtime.sessionId();
		if (sessionId == null || owner == null) {
			return null;
		}
		try {
			TLObject session = ChatHistoryService.findAccessibleSession(sessionId, owner, SimpleBoundCommandGroup.READ);
			ConversationBackend backend =
				session instanceof AgentSession agentSession
					? ConversationBackendService.backendFor(agentSession.getSubject())
					: null;
			return backend == null ? null : Integer.valueOf(backend.contextWindow());
		} catch (RuntimeException ex) {
			Logger.warn("Could not ask which backend answers chat " + sessionId + ".", ex, ConversationFrames.class);
			return null;
		}
	}

	/**
	 * Queues a piece of the answer with its position, rendered right away: unlike most events it
	 * reads no state that settles only at flush time.
	 *
	 * <p>
	 * The frame names the chat this window is showing, which is the run's: the run streams only to
	 * windows showing its chat.
	 * </p>
	 */
	@Override
	public void onTextDelta(AgentEvent.TextDelta delta, long end) {
		String sessionId = _runtime == null ? null : _runtime.sessionId();
		enqueue("text_delta", DtoMapper.toJson(TextDeltaEvent.create()
			.setText(delta.text())
			.setEnd(end)
			.setSessionId(sessionId == null ? "" : sessionId)));
	}

	/**
	 * Queues the final answer. Called from {@link ChatProcessor} after the run completes, not via
	 * {@link #onEvent(AgentEvent)}.
	 *
	 * <p>
	 * Queued rather than written straight out: it carries the authoritative text, and a client that
	 * applies it must not receive it before the deltas it supersedes.
	 * </p>
	 */
	@Override
	public void sendMessageComplete(MessageCompleteEvent event) {
		enqueue(MESSAGE_COMPLETE, DtoMapper.toJson(event));
	}

	/** Queues a provider error event for the client. */
	@Override
	public void sendProviderError(ProviderErrorEvent event) {
		enqueue(PROVIDER_ERROR, DtoMapper.toJson(event));
	}

	/** Queues the news that another window of this account answered a request this one may show. */
	@Override
	public void sendInteractionResolved(InteractionResolvedEvent event) {
		enqueue("interaction_resolved", DtoMapper.toJson(event));
	}

	@Override
	public void sendApprovalMode(ApprovalMode mode) {
		enqueue("approval_mode", approvalModeFrame(mode));
	}

	/** The data of an {@code approval_mode} frame. */
	private static String approvalModeFrame(ApprovalMode mode) {
		return "{\"mode\":\"" + mode.name() + "\"}";
	}

	@Override
	public void sendMessageSent(AnsweredTurn message) {
		enqueue(MESSAGE_SENT, DtoMapper.toJson(MessageSentEvent.create()
			.setTurnId(message.turnId())
			.setUserText(message.userText())
			.setTurnNumber(message.turnNumber())
			.setEdited(message.edited())
			.setFiles(MessageFiles.describe(message.files()))));
	}

	@Override
	public void sendRunWaiting(RunWaitingEvent event) {
		enqueue(RUN_WAITING, DtoMapper.toJson(RunWaitingEvent.create()
			.setSessionId(event.getSessionId())
			.setPosition(event.getPosition())
			.setText(ChatProcessor.waitingText(Resources.getInstance(_locale), event.getPosition()))));
	}

	@Override
	public void sendWakesExhausted(int wakes) {
		enqueue("lead_wakes_exhausted", DtoMapper.toJson(LeadWakesExhaustedEvent.create().setWakes(wakes)));
	}

	/**
	 * Adds an already-rendered frame to the queue; a no-op once this handler has stopped.
	 */
	private void enqueue(String type, String data) {
		if (_closed.get()) {
			return;
		}
		_eventQueue.add(new Frame(type, data));
	}

	/**
	 * Drains the event queue, renders its frames, polls for user interactions, and hands the frames
	 * to the sink.
	 */
	private synchronized void flushAndPoll() {
		if (_closed.get()) {
			return;
		}

		// Everything produced since the last flush, in the order it was produced.
		Object next;
		while ((next = _eventQueue.poll()) != null) {
			_drained.add(next);
		}
		if (!_drained.isEmpty()) {
			boolean readable;
			try {
				readable = isReadable();
			} catch (RuntimeException ex) {
				// Nothing is told before the answer is known: the next cycle asks again.
				Logger.error("Could not check who may read a chat.", ex, ConversationFrames.class);
				return;
			}
			if (!readable) {
				accessLost();
				return;
			}
		}

		try {
			List<Object> drained = List.copyOf(_drained);
			_drained.clear();
			for (Object queued : drained) {
				if (queued instanceof Frame frame) {
					sendEvent(frame.type(), frame.data());
				} else if (queued instanceof RunStart start) {
					sendRunStarted(start.started(), start.turn());
				} else if (queued instanceof LeadWake wake) {
					sendLeadWoken(wake.woken(), wake.turnId());
				} else if (queued instanceof AnothersApproval approval) {
					emitAgentEvent(approval.event(), true);
				} else {
					emitAgentEvent((AgentEvent) queued, false);
				}
			}

			// Poll for user interactions (from AskUserTool, not part of AgentEvent)
			if (reads(USER_INTERACTION)) {
				pollUserInteractions();
			}
		} catch (Exception e) {
			Logger.error("Error in chat frame cycle", e, ConversationFrames.class);
		}

		flushFrames();
	}

	/**
	 * Whether the account may still read the conversation.
	 *
	 * <p>
	 * Asked for what the current cycle has to tell: always when a message or the start of a run is
	 * among it, otherwise at most once in {@link #ACCESS_CHECK_INTERVAL_NANOS}, because an answer is
	 * streamed in many cycles. The cycle runs on a thread without a session, so the check sees what is
	 * committed now.
	 * </p>
	 */
	private boolean isReadable() {
		String sessionId = _runtime == null ? null : _runtime.sessionId();
		if (sessionId == null || _account == null) {
			// Not stored, and so nobody else's.
			return true;
		}
		long now = System.nanoTime();
		if (_checked && now - _lastCheck < ACCESS_CHECK_INTERVAL_NANOS
			&& _drained.stream().noneMatch(ConversationFrames::beginsATurn)) {
			return true;
		}
		boolean result = ThreadContext.inSystemContext(ConversationFrames.class, () -> {
			HistoryUtils.updateSessionRevision();
			return Boolean.valueOf(
				ChatHistoryService.findAccessibleSession(sessionId, _account, SimpleBoundCommandGroup.READ) != null);
		}).booleanValue();
		_checked = true;
		_lastCheck = now;
		return result;
	}

	private static boolean beginsATurn(Object queued) {
		return queued instanceof RunStart || queued instanceof LeadWake
			|| queued instanceof Frame frame && MESSAGE_SENT.equals(frame.type());
	}

	/** Ends the observation of a conversation the account may not read any more, telling nothing of it. */
	private void accessLost() {
		stop();
		_drained.clear();
		_frames.clear();
		Runnable listener = _accessLostListener;
		if (listener != null) {
			try {
				listener.run();
			} catch (RuntimeException ex) {
				Logger.error("A chat control could not be told that its chat is not readable any more.", ex,
					ConversationFrames.class);
			}
		}
	}

	/**
	 * @param forAnother
	 *        Whether the event is an approval asked of another account, or its end.
	 */
	private void emitAgentEvent(AgentEvent event, boolean forAnother) {
		if (event instanceof AgentEvent.DelegatedEvent delegated) {
			emitDelegatedEvent(delegated, forAnother);
			return;
		}
		if (event instanceof AgentEvent.RunStarted e) {
			sendRunStarted(e, AnsweredTurn.UNKNOWN);
		} else if (event instanceof AgentEvent.RunCompleted e) {
			sendEvent(RUN_COMPLETED, DtoMapper.toJson(withCost(RunCompletedEvent.create()
				.setRunId(e.runId())
				.setReason(e.reason().name())
				.setTotalUsage(DtoMapper.mapTokenUsage(e.totalUsage())), e.totalCost())));
		} else if (event instanceof AgentEvent.TurnStarted e) {
			sendEvent("turn_started", DtoMapper.toJson(TurnStartedEvent.create()
				.setTurnNumber(e.turnNumber())
				.setUsedTokens(usedTokens())
				.setContextWindow(contextWindow())));
		} else if (event instanceof AgentEvent.TurnCompleted e) {
			sendEvent("turn_completed", DtoMapper.toJson(TurnCompletedEvent.create()
				.setTurnNumber(e.turnNumber())
				.setTurnUsage(DtoMapper.mapTokenUsage(e.turnUsage()))
				.setContextWindow(contextWindow())));
		} else if (event instanceof AgentEvent.ContextComposition e) {
			sendEvent("context_composition", DtoMapper.toJson(ContextCompositionEvent.create()
				.setSystemPromptTokens(e.systemPromptTokens())
				.setToolDefinitionTokens(e.toolDefinitionTokens())
				.setMessageTokens(e.messageTokens())
				.setToolResultTokens(e.toolResultTokens())
				.setToolCount(e.toolCount())
				.setLoadedSkills(e.loadedSkills())));
		} else if (event instanceof AgentEvent.TextDelta e) {
			sendEvent("text_delta", DtoMapper.toJson(TextDeltaEvent.create()
				.setText(e.text())));
		} else if (event instanceof AgentEvent.ThinkingDelta e) {
			sendEvent("thinking_delta", DtoMapper.toJson(ThinkingDeltaEvent.create()
				.setText(e.text())));
		} else if (event instanceof AgentEvent.ToolCallStarted e) {
			sendEvent("tool_started", DtoMapper.toJson(ToolStartedEvent.create()
				.setToolCallId(e.toolCallId())
				.setToolName(e.toolName())
				.setArgsJson(e.argsJson())));
		} else if (event instanceof AgentEvent.ToolCallCompleted e) {
			sendEvent("tool_completed", DtoMapper.toJson(ToolCompletedEvent.create()
				.setToolCallId(e.toolCallId())
				.setToolName(e.toolName())
				.setResult(e.result())
				.setDurationMs(e.duration().toMillis())));
		} else if (event instanceof AgentEvent.ToolCallFailed e) {
			sendEvent("tool_failed", DtoMapper.toJson(ToolFailedEvent.create()
				.setToolCallId(e.toolCallId())
				.setToolName(e.toolName())
				.setErrorMessage(e.errorMessage())
				.setDurationMs(e.duration().toMillis())));
		} else if (event instanceof AgentEvent.ToolCallDenied e) {
			sendEvent("tool_denied", DtoMapper.toJson(ToolDeniedEvent.create()
				.setToolCallId(e.toolCallId())
				.setToolName(e.toolName())
				.setReason(e.reason())));
		} else if (event instanceof AgentEvent.ToolCallResultTruncated) {
			// Not surfaced to UI
		} else if (event instanceof AgentEvent.ToolProgress e) {
			sendEvent("tool_progress", "{\"toolCallId\":\"" + JsonEscape.escape(e.toolCallId())
				+ "\",\"toolName\":\"" + JsonEscape.escape(e.toolName())
				+ "\",\"message\":\"" + JsonEscape.escape(e.message()) + "\"}");
		} else if (event instanceof AgentEvent.ApprovalRequired e) {
			sendEvent("approval_required", approvalRequired(e, forAnother));
		} else if (event instanceof AgentEvent.ApprovalResolved e) {
			sendEvent("approval_resolved", DtoMapper.toJson(ApprovalResolvedEvent.create()
				.setToolCallId(e.toolCallId())
				.setApprovalRequestId(e.approvalRequestId())
				.setOutcome(e.outcome().name())));
		} else if (event instanceof AgentEvent.TransactionBegan) {
			sendEvent("tx_began", "{}");
		} else if (event instanceof AgentEvent.TransactionCommitted e) {
			sendEvent("tx_committed", DtoMapper.toJson(TransactionCommittedEvent.create()
				.setRevisionNumber(e.revisionNumber())));
		} else if (event instanceof AgentEvent.TransactionRolledBack e) {
			sendEvent("tx_rollback", DtoMapper.toJson(TransactionRolledBackEvent.create()
				.setReason(e.reason())));
		} else if (event instanceof AgentEvent.CompactionStarted e) {
			sendEvent("compaction_started", DtoMapper.toJson(CompactionStartedEvent.create()
				.setTokensBefore(e.tokensBefore())
				.setTrigger(e.trigger())
				.setContextWindow(contextWindow())));
		} else if (event instanceof AgentEvent.CompactionCompleted) {
			// Not surfaced to UI
		} else if (event instanceof AgentEvent.TaskUpdated e) {
			sendEvent("task_update", DtoMapper.toJson(TaskUpdateEvent.create()
				.setTasksJson(e.tasksJson())));
		} else if (event instanceof AgentEvent.SubagentStarted e) {
			sendEvent("subagent_started", DtoMapper.toJson(SubagentStatusEvent.create()
				.setSubagentId(e.subagentId())
				.setTargetAgentName(e.targetAgentName())
				.setDetail(e.taskBrief())
				.setParentToolCallId(e.parentToolCallId())
				.setQueued(e.queued())));
		} else if (event instanceof AgentEvent.SubagentRunning e) {
			sendEvent("subagent_running", DtoMapper.toJson(SubagentStatusEvent.create()
				.setSubagentId(e.subagentId())
				.setParentToolCallId(e.parentToolCallId())));
		} else if (event instanceof AgentEvent.LeadWoken e) {
			sendLeadWoken(e, "");
		} else if (event instanceof AgentEvent.SubagentCompleted e) {
			sendEvent("subagent_completed", DtoMapper.toJson(SubagentStatusEvent.create()
				.setSubagentId(e.subagentId())
				.setDetail(e.result().finalText())
				.setTotalTokens(e.result().tokenUsage().totalTokens())
				.setDurationMs(e.result().durationMs())
				.setParentToolCallId(e.parentToolCallId())
				.setChildRunId(e.childRunId())
				.setStopReason(e.result().stopReason() == null ? "" : e.result().stopReason().name())));
		} else if (event instanceof AgentEvent.SubagentFailed e) {
			sendEvent("subagent_failed", DtoMapper.toJson(SubagentStatusEvent.create()
				.setSubagentId(e.subagentId())
				.setDetail(e.errorSummary())
				.setParentToolCallId(e.parentToolCallId())
				.setChildRunId(e.childRunId())));
		} else if (event instanceof AgentEvent.SubagentCancelled e) {
			sendEvent("subagent_cancelled", DtoMapper.toJson(SubagentStatusEvent.create()
				.setSubagentId(e.subagentId())
				.setParentToolCallId(e.parentToolCallId())
				.setChildRunId(e.childRunId())));
		} else if (event instanceof AgentEvent.ProviderError e) {
			// Worded for the user when it was queued, see onEvent().
			sendEvent(PROVIDER_ERROR, DtoMapper.toJson(ProviderErrorEvent.create()
				.setKind(e.kind())
				.setErrorMessage(e.message())));
		} else if (event instanceof AgentEvent.ModelSwitched e) {
			sendEvent("model_switched", DtoMapper.toJson(ModelSwitchedEvent.create()
				.setFromModel(e.fromModel())
				.setToModel(e.toModel())
				.setReason(e.reason())));
		} else if (event instanceof AgentEvent.RetryScheduled e) {
			// The run waits for a busy model, possibly for minutes (#678). Without this the chat
			// looks frozen for exactly as long.
			sendEvent("retry_scheduled", DtoMapper.toJson(RetryScheduledEvent.create()
				.setKind(e.kind())
				.setAttempt(e.attempt())
				.setWaitMs(e.waitMs())));
		}
	}

	/**
	 * The run's cost on its completion frame, in the currency the chat shows costs in: the run
	 * reports US dollars, which are converted at today's rate ({@link CostConversion}).
	 */
	private static RunCompletedEvent withCost(RunCompletedEvent event, Money cost) {
		if (cost == null) {
			return event;
		}
		Money shown = CostConversion.shown(cost, null);
		return event.setTotalCost(shown.amount()).setCurrency(shown.currency());
	}

	private static String approvalRequired(AgentEvent.ApprovalRequired event, boolean forAnother) {
		return DtoMapper.toJson(ApprovalRequiredEvent.create()
			.setToolCallId(event.toolCallId())
			.setApprovalRequestId(event.approvalRequestId())
			.setToolName(event.toolName())
			.setArgsJson(event.argsJson())
			.setDisplayReason(event.displayReason())
			.setToolMode(event.toolMode() == null ? "" : event.toolMode().name())
			.setSummary(event.summary() == null ? "" : event.summary())
			.setRemainingMs(remainingMs(event))
			.setForAnother(forAnother)
			.setConfirmEveryCall(event.confirmEveryCall())
			.setPreview(DtoMapper.toApprovalPreviewDto(event.preview(), Resources.getCurrentLocale())));
	}

	private void emitDelegatedEvent(AgentEvent.DelegatedEvent delegated, boolean forAnother) {
		AgentEvent child = delegated.childEvent();
		String innerType;
		String innerData;

		if (child instanceof AgentEvent.TextDelta e) {
			innerType = "text_delta";
			innerData = DtoMapper.toJson(TextDeltaEvent.create().setText(e.text()));
		} else if (child instanceof AgentEvent.ThinkingDelta e) {
			innerType = "thinking_delta";
			innerData = DtoMapper.toJson(ThinkingDeltaEvent.create().setText(e.text()));
		} else if (child instanceof AgentEvent.ToolCallStarted e) {
			innerType = "tool_started";
			innerData = DtoMapper.toJson(ToolStartedEvent.create()
				.setToolCallId(e.toolCallId()).setToolName(e.toolName()).setArgsJson(e.argsJson()));
		} else if (child instanceof AgentEvent.ToolCallCompleted e) {
			innerType = "tool_completed";
			innerData = DtoMapper.toJson(ToolCompletedEvent.create()
				.setToolCallId(e.toolCallId()).setToolName(e.toolName())
				.setResult(e.result()).setDurationMs(e.duration().toMillis()));
		} else if (child instanceof AgentEvent.ToolCallFailed e) {
			innerType = "tool_failed";
			innerData = DtoMapper.toJson(ToolFailedEvent.create()
				.setToolCallId(e.toolCallId()).setToolName(e.toolName())
				.setErrorMessage(e.errorMessage()).setDurationMs(e.duration().toMillis()));
		} else if (child instanceof AgentEvent.ToolProgress e) {
			innerType = "tool_progress";
			innerData = "{\"toolCallId\":\"" + JsonEscape.escape(e.toolCallId())
				+ "\",\"toolName\":\"" + JsonEscape.escape(e.toolName())
				+ "\",\"message\":\"" + JsonEscape.escape(e.message()) + "\"}";
		} else if (child instanceof AgentEvent.ApprovalRequired e) {
			innerType = "approval_required";
			innerData = approvalRequired(e, forAnother);
		} else if (child instanceof AgentEvent.ApprovalResolved e) {
			innerType = "approval_resolved";
			innerData = DtoMapper.toJson(ApprovalResolvedEvent.create()
				.setToolCallId(e.toolCallId()).setApprovalRequestId(e.approvalRequestId())
				.setOutcome(e.outcome().name()));
		} else if (child instanceof AgentEvent.RunStarted e) {
			innerType = RUN_STARTED;
			innerData = DtoMapper.toJson(RunStartedEvent.create()
				.setRunId(e.runId()).setModel(e.model())
				.setUsedTokens(usedTokens()).setContextWindow(contextWindow()));
		} else if (child instanceof AgentEvent.RunCompleted e) {
			innerType = RUN_COMPLETED;
			// A subagent's cost reaches its card and the panel's sum (#783).
			innerData = DtoMapper.toJson(withCost(RunCompletedEvent.create()
				.setRunId(e.runId()).setReason(e.reason().name())
				.setTotalUsage(DtoMapper.mapTokenUsage(e.totalUsage())), e.totalCost()));
		} else if (child instanceof AgentEvent.TurnStarted e) {
			innerType = "turn_started";
			innerData = DtoMapper.toJson(TurnStartedEvent.create()
				.setTurnNumber(e.turnNumber())
				.setUsedTokens(usedTokens()).setContextWindow(contextWindow()));
		} else if (child instanceof AgentEvent.TurnCompleted e) {
			innerType = "turn_completed";
			innerData = DtoMapper.toJson(TurnCompletedEvent.create()
				.setTurnNumber(e.turnNumber()).setTurnUsage(DtoMapper.mapTokenUsage(e.turnUsage()))
				.setContextWindow(contextWindow()));
		} else if (child instanceof AgentEvent.ToolCallDenied e) {
			innerType = "tool_denied";
			innerData = DtoMapper.toJson(ToolDeniedEvent.create()
				.setToolCallId(e.toolCallId()).setToolName(e.toolName())
				.setReason(e.reason()));
		} else if (child instanceof AgentEvent.ProviderError e) {
			innerType = PROVIDER_ERROR;
			innerData = DtoMapper.toJson(ProviderErrorEvent.create()
				.setKind(e.kind()).setErrorMessage(e.message()));
		} else if (child instanceof AgentEvent.UserMessageDelivered e) {
			// What the user wrote from the subagent's card has been read: the card says so.
			innerType = "user_message_read";
			SubagentMessagesReadEvent read = SubagentMessagesReadEvent.create();
			for (SubagentInbox.Message message : e.messages()) {
				read.addMessage(SubagentMessageDto.create().setId(message.id()).setText(message.text()));
			}
			innerData = DtoMapper.toJson(read);
		} else if (child instanceof AgentEvent.ModelSwitched e) {
			innerType = "model_switched";
			innerData = DtoMapper.toJson(ModelSwitchedEvent.create()
				.setFromModel(e.fromModel()).setToModel(e.toModel()).setReason(e.reason()));
		} else {
			return;
		}

		sendEvent("delegation_event", DtoMapper.toJson(DelegationEventWrapper.create()
			.setSubagentId(delegated.subagentId())
			.setDelegationToolCallId(delegated.delegationToolCallId())
			.setEventType(innerType)
			.setEventData(innerData)));
	}

	/**
	 * Milliseconds left of an approval's deadline at the moment the frame is written.
	 *
	 * <p>
	 * Events are queued and flushed in batches, and this frame may also be a re-delivery, so the
	 * remaining time is measured against the event's own timestamp rather than assumed to be the
	 * full timeout.
	 * </p>
	 */
	private static long remainingMs(AgentEvent.ApprovalRequired event) {
		return DtoMapper.remainingMs(event.timestamp().toEpochMilli(), event.timeout());
	}

	private void pollUserInteractions() {
		// Only the run whose session is being viewed may surface its questions here; a background
		// run's ask-user prompts must not appear in the foreground chat. A control that starts to
		// observe re-emits this session's still-pending interactions (its emitted-id set is fresh),
		// so nothing is lost.
		String sessionId = _runtime.sessionId();
		// The run of the conversation, whichever window of this account started it: this window
		// streams it too (issue #544), and a question it asks is as much this window's to answer as
		// an approval is (#393). What a run of another account asks is that account's to answer.
		ChatProcessor.AIProcessingState procState = _runtime.run();
		if (procState != null && procState.getAccount() != null && !procState.getAccount().equals(_account)) {
			procState = null;
		}
		List<UserInteractionStore> stores = new ArrayList<>();
		UserInteractionStore runStore = procState == null ? null : procState.getUserInteractionStore();
		if (runStore != null) {
			stores.add(runStore);
		}
		// The background subagents of this conversation ask through their own stores, which outlive
		// the turn that started them: a question asked after that turn ended is found only here.
		stores.addAll(PendingInteractionRegistry.subagentStores(_account, sessionId));
		for (UserInteractionStore interactionStore : stores) {
			emitPending(interactionStore);
		}
	}

	private void emitPending(UserInteractionStore interactionStore) {
		if (!interactionStore.hasPending()) {
			return;
		}
		for (UserInteractionRequest req : interactionStore.getPendingRequests()) {
			if (!_emittedInteractionIds.contains(req.getId())) {
				try {
					sendEvent(USER_INTERACTION, DtoMapper.toJson(
						DtoMapper.toUserInteractionEvent(req, _locale)));
					_emittedInteractionIds.add(req.getId());
				} catch (Exception e) {
					Logger.error("Failed to emit user interaction event (id: " + req.getId()
						+ ", type: " + req.getType() + ")", e, ConversationFrames.class);
				}
			}
		}
	}

	void sendEvent(String eventType, String data) {
		if (_closed.get() || !reads(eventType)) {
			return;
		}
		_frames.add(frame(eventType, data));
	}

	/** Whether the control reads frames of the given name. */
	private boolean reads(String eventType) {
		return _events == null || _events.contains(eventType);
	}

	/**
	 * Hands what the cycle produced to the sink; keeps it when the sink cannot take it.
	 */
	private void flushFrames() {
		if (_closed.get() || _frames.isEmpty()) {
			return;
		}
		try {
			if (_sink.deliver(List.copyOf(_frames)) || _frames.size() > MAX_UNDELIVERED) {
				_frames.clear();
			}
		} catch (RuntimeException e) {
			Logger.error("Failed to deliver chat frames", e, ConversationFrames.class);
			_frames.clear();
		}
	}

	/** Tells the browser that the news of subagents started the given turn. */
	void sendLeadWoken(AgentEvent.LeadWoken e, String turnId) {
		LeadWokenEvent woken = LeadWokenEvent.create()
			.setFinished(e.finished())
			.setAsking(e.asking())
			.setTurnId(turnId);
		for (SubagentNews news : e.news()) {
			woken.addSubagent(WokenSubagent.create()
				.setSubagentId(news.subagentId())
				.setAgentName(news.agentName())
				.setReason(news.reason().name())
				.setParentToolCallId(news.parentToolCallId())
				.setQuestion(news.question()));
		}
		sendEvent("lead_woken", DtoMapper.toJson(woken));
	}

	private void sendRunStarted(AgentEvent.RunStarted started, AnsweredTurn turn) {
		sendEvent(RUN_STARTED, DtoMapper.toJson(RunStartedEvent.create()
			.setRunId(started.runId())
			.setModel(started.model())
			.setUsedTokens(usedTokens())
			.setContextWindow(contextWindow())
			.setUserText(turn.userText())
			.setTurnNumber(turn.turnNumber())
			.setEdited(turn.edited())
			.setFromUser(turn.fromUser())
			.setTurnId(turn.turnId())
			.setFiles(MessageFiles.describe(turn.files()))));
	}

	private int usedTokens() {
		com.top_logic.ai.core.memory.ConversationMemory memory = memory();
		return memory == null ? 0 : memory.estimateTokens();
	}

	private int contextWindow() {
		Integer backendWindow = _runContextWindow;
		if (backendWindow != null) {
			return backendWindow.intValue();
		}
		com.top_logic.ai.core.memory.ConversationMemory memory = memory();
		return memory == null ? 0 : memory.contextWindowTokens();
	}

	private com.top_logic.ai.core.memory.ConversationMemory memory() {
		ChatState chat = _runtime == null ? null : _runtime.loadedChatState();
		return chat == null ? null : chat.memory();
	}

	// ---- Test seams (package-visible) ----

	/**
	 * Creates an encoder whose {@link #sendEvent(String, String)} forwards event names to the given
	 * consumer instead of delivering them. The runtime and the sink are unused by the code paths
	 * exercised via {@link #onEventForTest(AgentEvent)}.
	 */
	static ConversationFrames recordingForTest(Consumer<String> eventNameSink) {
		return new ConversationFrames(null, null, Locale.ENGLISH, null, frames -> true) {
			@Override
			void sendEvent(String eventType, String data) {
				eventNameSink.accept(eventType);
			}
		};
	}

	/** Submits an event directly to {@link #emitAgentEvent(AgentEvent, boolean)} for testing. */
	void onEventForTest(AgentEvent event) {
		emitAgentEvent(event, false);
	}
}
