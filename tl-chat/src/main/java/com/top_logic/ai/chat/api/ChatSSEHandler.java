/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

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
import java.util.regex.Pattern;

import com.top_logic.ai.chat.api.messages.ApprovalRequiredEvent;
import com.top_logic.ai.chat.api.messages.ApprovalResolvedEvent;
import com.top_logic.ai.chat.api.messages.CompactionStartedEvent;
import com.top_logic.ai.chat.api.messages.ConnectedEvent;
import com.top_logic.ai.chat.api.messages.ContextCompositionEvent;
import com.top_logic.ai.chat.api.messages.DelegationEventWrapper;
import com.top_logic.ai.chat.api.messages.HeartbeatEvent;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.LeadWakesExhaustedEvent;
import com.top_logic.ai.chat.api.messages.LeadWokenEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ModelSwitchedEvent;
import com.top_logic.ai.chat.api.messages.PromptImprovedEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RetryScheduledEvent;
import com.top_logic.ai.chat.api.messages.RunCompletedEvent;
import com.top_logic.ai.chat.api.messages.RunStartedEvent;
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
import com.top_logic.ai.chat.layout.Chat;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.tool.api.json.JsonEscape;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.subagent.SubagentInbox;
import com.top_logic.ai.core.agent.subagent.SubagentNews;
import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.model.AgentSession;

/**
 * Push-based implementation of {@link ChatEventHandler} that writes the chat's frames onto the
 * event stream the browser window already holds for the React layer.
 *
 * <p>
 * Receives agent events directly via {@link #onEvent(AgentEvent)}, buffers them in a
 * {@link ConcurrentLinkedQueue}, and flushes them every 50ms. User interaction events from
 * {@link UserInteractionStore} are still polled during the flush cycle because they originate
 * outside the agent event system.
 * </p>
 *
 * <p>
 * <b>One connection per page (#867).</b> A browser opens at most six connections to one host over
 * HTTP/1.1, for all its tabs together, and every page of the React layer holds one of them for its
 * event stream ({@code /react-api/events}). The chat used to open a second stream of its own: three
 * tabs then held all six, and no request of any tab reached the server any more - no click, no
 * navigation, no message. The frames of one flush therefore travel as one {@link PatchEvent} on the
 * window's {@link SSEUpdateQueue}, as <code>{"frames":[{"event":"text_delta","data":{...}}, ...]}</code>,
 * addressed to a listener id the browser chose when it attached ({@code subscribe} of the React
 * bridge). The id belongs to no control, so no control state is touched and the window's
 * interaction is not needed; the queue is thread-safe and keeps what it could not write until the
 * window's stream reconnects.
 * </p>
 *
 * <p>
 * A chat control of the window starts it with the command the browser sends when the first chat
 * element of the conversation mounts ({@code ChatControl}), and the binding of the conversation
 * stops it when the browser detaches it or no chat element of the conversation is displayed in the
 * window any more. It also stops by itself once its window is no longer displayed: known to the
 * registry, served by the same queue, its page not unloaded. A tab that is closed or reloaded stops
 * it, and with it the window's presence in {@link ChatEventHandlerRegistry} - what waking a lead for
 * subagent news and marking a result seen go by.
 * </p>
 *
 * <p>
 * SSE event types emitted:
 * </p>
 * <ul>
 * <li>{@code connected} - Initial connection state</li>
 * <li>{@code run_state} - The run of the conversation as it stands, see {@link RunStateFrame}</li>
 * <li>{@code run_started}, {@code run_completed} - Run lifecycle</li>
 * <li>{@code turn_started}, {@code turn_completed} - Turn lifecycle</li>
 * <li>{@code text_delta}, {@code thinking_delta} - LLM streaming</li>
 * <li>{@code tool_started}, {@code tool_completed}, {@code tool_failed}, {@code tool_denied}, {@code tool_progress} - Tool lifecycle</li>
 * <li>{@code approval_required}, {@code approval_resolved} - Approval flow</li>
 * <li>{@code lock_acquired}, {@code lock_failed} - Edit lock</li>
 * <li>{@code tx_began}, {@code tx_committed}, {@code tx_rollback} - Transactions</li>
 * <li>{@code compaction_started} - Context compaction</li>
 * <li>{@code subagent_started}, {@code subagent_running}, {@code subagent_completed}, {@code subagent_failed}, {@code subagent_cancelled} - Background subagents</li>
 * <li>{@code lead_woken}, {@code lead_wakes_exhausted} - A lead turn started for subagents' news, or not started any more</li>
 * <li>{@code provider_error} - Unrecoverable provider errors</li>
 * <li>{@code message_complete} - Final assistant message with HTML</li>
 * <li>{@code user_interaction} - Polled from UserInteractionStore</li>
 * <li>{@link #PROMPT_IMPROVED} - The result of a prompt improvement</li>
 * <li>{@link #RUN_WAITING} - A send's run waits for a free worker, or no longer does</li>
 * <li>{@code heartbeat} - Keep-alive ping</li>
 * </ul>
 */
public class ChatSSEHandler implements ChatEventHandler {

	/** Name of the frame {@link RunStateFrame} builds. */
	static final String RUN_STATE = "run_state";

	/** Name of the frame that carries the result of a prompt improvement, see {@link #sendPromptImproved}. */
	public static final String PROMPT_IMPROVED = "prompt_improved";

	/** Name of the frame that says where a send's run waits for a free worker, see {@link #sendRunWaiting}. */
	public static final String RUN_WAITING = "run_waiting";

	private static final long FLUSH_INTERVAL_MS = 50;
	private static final long HEARTBEAT_INTERVAL_MS = 15000;

	private final TaskProgressTracker _tracker;

	/** The signed-in account this stream was opened for; may be <code>null</code>. */
	private final Person _account;

	/**
	 * The language in which this stream writes the texts it resolves itself.
	 *
	 * <p>
	 * The flush task runs on a thread of the {@link ChatThreads} without a session, where a text
	 * would be resolved in the default language.
	 * </p>
	 */
	private final Locale _locale;

	/** Prefix of every listener id, so a chat's id cannot name a control of the window. */
	static final String LISTENER_PREFIX = "tl-chat-stream:";

	/** What the browser may choose as its part of the listener id. */
	private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{1,64}");

	private final ReactWindowRegistry _registry;

	private final String _window;

	private final SSEUpdateQueue _queue;

	private final String _listener;

	/**
	 * The frames of the current flush cycle, each written by {@link #frame(String, String)}.
	 *
	 * <p>
	 * Written while holding this handler's monitor: by the flush task, by {@link #start()} and by
	 * {@link #sendRunState()}.
	 * </p>
	 */
	private final List<String> _frames = new ArrayList<>();

	private final AtomicBoolean _closed = new AtomicBoolean(false);

	/**
	 * The context window the frames of the current run carry when a {@link ConversationBackend}
	 * answers it, {@code null} while the framework's agent does.
	 *
	 * <p>
	 * Decided when the run starts, on the thread of the run.
	 * </p>
	 */
	private volatile Integer _runContextWindow;

	/** Thread-safe event buffer between agent thread and SSE flush thread. */
	/**
	 * Everything still to be written, in the order it was produced.
	 *
	 * <p>
	 * Holds two kinds: an {@link AgentEvent}, rendered at flush time because it reads state that is
	 * only settled then, and a {@link Frame} that is already rendered. One queue rather than two,
	 * because the ordering between the kinds is the point: a message-complete written straight to
	 * the stream overtook the text deltas still waiting here, and the browser dropped the tail of
	 * every answer.
	 * </p>
	 */
	private final ConcurrentLinkedQueue<Object> _eventQueue = new ConcurrentLinkedQueue<>();

	/** An SSE frame whose payload is already known, queued to keep its place. */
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

	/** Tracks already-emitted user interaction request IDs to avoid duplicates. */
	private final Set<String> _emittedInteractionIds = new HashSet<>();

	private long _lastActivityTime = System.currentTimeMillis();
	private ScheduledFuture<?> _flushTask;

	/**
	 * Creates a {@link ChatSSEHandler} for one conversation of a browser window.
	 *
	 * @param tracker
	 *        Session-scoped task progress tracker.
	 * @param account
	 *        The signed-in account this stream was opened for; what makes this window one of the
	 *        account's when another of them answers a request. May be <code>null</code>.
	 * @param registry
	 *        The window registry of the session the window belongs to.
	 * @param window
	 *        The window's name, which every React request of the window carries.
	 * @param queue
	 *        The window's event queue, as the registry hands it out now.
	 * @param token
	 *        The browser's part of the listener id, see {@link #isToken(String)}.
	 * @param locale
	 *        The language of the window's session, in which the texts of a sign-in card are
	 *        written.
	 */
	public ChatSSEHandler(TaskProgressTracker tracker, Person account, ReactWindowRegistry registry,
			String window, SSEUpdateQueue queue, String token, Locale locale) {
		_tracker = tracker;
		_account = account;
		_locale = locale;
		_registry = registry;
		_window = window;
		_queue = queue;
		_listener = listenerId(token);
	}

	/**
	 * Whether the browser's part of a listener id is acceptable: letters, digits, {@code -} and
	 * {@code _}, at most 64 of them.
	 */
	public static boolean isToken(String token) {
		return token != null && TOKEN.matcher(token).matches();
	}

	/**
	 * The listener id the browser subscribes to for the given token.
	 */
	static String listenerId(String token) {
		return LISTENER_PREFIX + token;
	}

	/**
	 * One frame as the patch carries it: an object of the frame's name and its payload.
	 */
	static String frame(String event, String data) {
		return "{\"event\":\"" + JsonEscape.escape(event) + "\",\"data\":" + data + "}";
	}

	/**
	 * The patch that carries the given frames, each written by {@link #frame(String, String)}.
	 */
	static String patch(List<String> frames) {
		return "{\"frames\":[" + String.join(",", frames) + "]}";
	}

	@Override
	public TaskProgressTracker getTracker() {
		return _tracker;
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
	 * Whether this handler writes to the listener id of the given token, see {@link #isToken(String)}.
	 */
	public boolean writesTo(String token) {
		return _listener.equals(listenerId(token));
	}

	/**
	 * Whether the window this handler writes to is still displayed: known to the registry, served
	 * by the same queue, and its page not unloaded.
	 */
	boolean isWindowShown() {
		WindowEntry window = _registry.getWindow(_window);
		return window != null && window.getQueue() == _queue && window.getUnloadedAt() == 0;
	}

	/**
	 * Starts sending this conversation's frames.
	 *
	 * <p>
	 * The first frames - {@code connected}, the approval mode and the {@code run_state} - are written
	 * before this method returns, so that a start within an interaction delivers them together with
	 * it. The listener id is registered with the window's queue for the same reason: the patches
	 * address no control, and an interaction would otherwise drop them as updates of a control it
	 * stopped displaying.
	 * </p>
	 *
	 * @return Whether the stream was started. It is not while the {@link ChatThreads} are not
	 *         running or shut down; this handler is then stopped.
	 */
	public boolean start() {
		ChatThreads threads = ChatThreads.getInstance();
		if (threads == null) {
			return notStarted("the chat threads are not running.");
		}

		// Registering also drops the handler of an earlier attach of the same tracker.
		ChatEventHandlerRegistry.register(this);
		_queue.registerListener(_listener);

		synchronized (this) {
			sendConnectedEvent();
			String runState = runStateFrame();
			if (runState != null) {
				sendEvent(RUN_STATE, runState);
			}
			flushFrames();
		}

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
		Logger.info("Chat stream not started: " + reason, ChatSSEHandler.class);
		stop();
		return false;
	}

	/**
	 * Stops the SSE handler and releases resources.
	 */
	public void stop() {
		if (_closed.compareAndSet(false, true)) {
			ChatEventHandlerRegistry.unregister(this);
			if (_queue != null) {
				_queue.unregisterListener(_listener);
			}
			if (_flushTask != null) {
				_flushTask.cancel(false);
			}
		}
	}

	/**
	 * Writes the {@code run_state} frame again, built as the conversation stands now (see
	 * {@link RunStateFrame}).
	 *
	 * <p>
	 * Written in order behind the frames still waiting, and before this method returns, so that a
	 * call within an interaction delivers it together with that interaction.
	 * </p>
	 */
	public void sendRunState() {
		String runState = _closed.get() ? null : runStateFrame();
		if (runState == null) {
			return;
		}
		_eventQueue.add(new Frame(RUN_STATE, runState));
		flushAndPoll();
	}

	/**
	 * The data of the {@code run_state} frame, <code>null</code> when it could not be built - the
	 * stream goes on without it, as it would for a window that has nothing to recover.
	 */
	private String runStateFrame() {
		try {
			return DtoMapper.toJson(RunStateFrame.of(_tracker, _account));
		} catch (RuntimeException ex) {
			Logger.error("Failed to build the run state of a chat window.", ex, ChatSSEHandler.class);
			return null;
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
			// This handler was replaced by a newer attach of the window, or its window is gone.
			// Forward to the current active handler for the same tracker.
			ChatEventHandler current = ChatEventHandlerRegistry.find(_tracker);
			if (current != null && current != this) {
				current.onEvent(event);
			} else {
				Logger.warn("SSE handler closed, no replacement found - dropping event: "
					+ event.getClass().getSimpleName(), ChatSSEHandler.class);
			}
			return;
		}
		if (event instanceof AgentEvent.RunStarted) {
			// On the thread of the run, which can ask what answers the conversation.
			_runContextWindow = backendContextWindow(_tracker);
		}
		_eventQueue.add(event);
	}

	@Override
	public void onRunStarted(AgentEvent.RunStarted started, AnsweredTurn turn) {
		if (_closed.get()) {
			ChatEventHandler current = ChatEventHandlerRegistry.find(_tracker);
			if (current != null && current != this) {
				current.onRunStarted(started, turn);
			} else {
				Logger.warn("SSE handler closed, no replacement found - dropping run start.",
					ChatSSEHandler.class);
			}
			return;
		}
		_runContextWindow = backendContextWindow(_tracker);
		_eventQueue.add(new RunStart(started, turn));
	}

	@Override
	public void onLeadWoken(AgentEvent.LeadWoken woken, String turnId) {
		if (_closed.get()) {
			ChatEventHandler current = ChatEventHandlerRegistry.find(_tracker);
			if (current != null && current != this) {
				current.onLeadWoken(woken, turnId);
			} else {
				Logger.warn("SSE handler closed, no replacement found - dropping the start of a woken turn.",
					ChatSSEHandler.class);
			}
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
	 * The context window a {@link ConversationBackend} answering the chat the given window shows reports,
	 * {@code null} for a chat the framework's agent answers, whose window is that of its memory.
	 */
	static Integer backendContextWindow(TaskProgressTracker tracker) {
		if (tracker == null) {
			return null;
		}
		String sessionId = tracker.getActiveSessionId();
		Person owner = tracker.getSessionOwner();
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
			Logger.warn("Could not ask which backend answers chat " + sessionId + ".", ex, ChatSSEHandler.class);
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
		String sessionId = _tracker == null ? null : _tracker.getActiveSessionId();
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
		enqueue("message_complete", DtoMapper.toJson(event));
	}

	/** Queues a provider error event for the client. */
	@Override
	public void sendProviderError(ProviderErrorEvent event) {
		enqueue("provider_error", DtoMapper.toJson(event));
	}

	/** Queues the news that another window of this account answered a request this one may show. */
	@Override
	public void sendInteractionResolved(InteractionResolvedEvent event) {
		enqueue("interaction_resolved", DtoMapper.toJson(event));
	}

	/**
	 * Queues the result of a prompt improvement the window's {@code improvePrompt} command started.
	 */
	public void sendPromptImproved(PromptImprovedEvent event) {
		enqueue(PROMPT_IMPROVED, DtoMapper.toJson(event));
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
	public void sendRunWaiting(RunWaitingEvent event) {
		enqueue(RUN_WAITING, DtoMapper.toJson(event));
	}

	@Override
	public void sendWakesExhausted(int wakes) {
		enqueue("lead_wakes_exhausted", DtoMapper.toJson(LeadWakesExhaustedEvent.create().setWakes(wakes)));
	}

	/**
	 * Adds an already-rendered frame to the queue, or hands it to the handler that replaced this
	 * one when the browser has reconnected in the meantime.
	 */
	private void enqueue(String type, String data) {
		if (_closed.get()) {
			ChatEventHandler current = ChatEventHandlerRegistry.find(_tracker);
			if (current instanceof ChatSSEHandler handler && handler != this) {
				handler.enqueue(type, data);
			} else {
				Logger.warn("SSE handler closed, no replacement found - dropping " + type,
					ChatSSEHandler.class);
			}
			return;
		}
		_eventQueue.add(new Frame(type, data));
	}

	private void sendConnectedEvent() {
		Chat chat = _tracker.getChat();
		int messageCount = chat.getMessages().size();

		try {
			ConnectedEvent event = ConnectedEvent.create()
				.setMessageSeq(messageCount)
				.setTimelineSeq(0);
			sendEvent("connected", DtoMapper.toJson(event));
		} catch (Exception e) {
			Logger.error("Failed to send connected event", e, ChatSSEHandler.class);
		}

		sendEvent("approval_mode", approvalModeFrame(_tracker.getApprovalMode()));
	}

	/**
	 * Drains the event queue, emits SSE frames, polls for user interactions, and sends
	 * heartbeats when idle.
	 */
	private synchronized void flushAndPoll() {
		if (_closed.get()) {
			return;
		}

		try {
			// Drain everything produced since the last flush, in the order it was produced.
			Object queued;
			while ((queued = _eventQueue.poll()) != null) {
				if (queued instanceof Frame frame) {
					sendEvent(frame.type(), frame.data());
				} else if (queued instanceof RunStart start) {
					sendRunStarted(start.started(), start.turn());
				} else if (queued instanceof LeadWake wake) {
					sendLeadWoken(wake.woken(), wake.turnId());
				} else {
					emitAgentEvent((AgentEvent) queued);
				}
			}

			// Poll for user interactions (from AskUserTool, not part of AgentEvent)
			pollUserInteractions();
		} catch (Exception e) {
			Logger.error("Error in SSE flush", e, ChatSSEHandler.class);
		}

		// Heartbeat if no activity for 15s - into a stream that is read. A queue that still holds what
		// it could not write has no browser on it: the browser attaches again when it misses the
		// heartbeat, and a page that is gone would collect one more heartbeat every 15 s until its
		// session ends.
		long now = System.currentTimeMillis();
		if (now - _lastActivityTime > HEARTBEAT_INTERVAL_MS && _queue.pendingEventCount() == 0) {
			sendHeartbeat();
		}

		flushFrames();
	}

	private void emitAgentEvent(AgentEvent event) {
		if (event instanceof AgentEvent.DelegatedEvent delegated) {
			emitDelegatedEvent(delegated);
			return;
		}
		if (event instanceof AgentEvent.RunStarted e) {
			sendRunStarted(e, AnsweredTurn.UNKNOWN);
		} else if (event instanceof AgentEvent.RunCompleted e) {
			sendEvent("run_completed", DtoMapper.toJson(withCost(RunCompletedEvent.create()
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
			sendEvent("approval_required", DtoMapper.toJson(ApprovalRequiredEvent.create()
				.setToolCallId(e.toolCallId())
				.setApprovalRequestId(e.approvalRequestId())
				.setToolName(e.toolName())
				.setArgsJson(e.argsJson())
				.setDisplayReason(e.displayReason())
				.setToolMode(e.toolMode() == null ? "" : e.toolMode().name())
				.setSummary(e.summary() == null ? "" : e.summary())
				.setRemainingMs(remainingMs(e))));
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
			sendEvent("provider_error", DtoMapper.toJson(ProviderErrorEvent.create()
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

	private void emitDelegatedEvent(AgentEvent.DelegatedEvent delegated) {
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
			innerData = DtoMapper.toJson(ApprovalRequiredEvent.create()
				.setToolCallId(e.toolCallId()).setApprovalRequestId(e.approvalRequestId())
				.setToolName(e.toolName()).setArgsJson(e.argsJson())
				.setDisplayReason(e.displayReason())
				.setToolMode(e.toolMode() == null ? "" : e.toolMode().name())
				.setSummary(e.summary() == null ? "" : e.summary())
				.setRemainingMs(remainingMs(e)));
		} else if (child instanceof AgentEvent.ApprovalResolved e) {
			innerType = "approval_resolved";
			innerData = DtoMapper.toJson(ApprovalResolvedEvent.create()
				.setToolCallId(e.toolCallId()).setApprovalRequestId(e.approvalRequestId())
				.setOutcome(e.outcome().name()));
		} else if (child instanceof AgentEvent.RunStarted e) {
			innerType = "run_started";
			innerData = DtoMapper.toJson(RunStartedEvent.create()
				.setRunId(e.runId()).setModel(e.model())
				.setUsedTokens(usedTokens()).setContextWindow(contextWindow()));
		} else if (child instanceof AgentEvent.RunCompleted e) {
			innerType = "run_completed";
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
			innerType = "provider_error";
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
		// run's ask-user prompts must not appear in the foreground chat. On switching back, the new
		// SSE handler re-emits this session's still-pending interactions (its emitted-id set is
		// fresh), so nothing is lost.
		String sessionId = _tracker.getActiveSessionId();
		ChatProcessor.AIProcessingState procState = _tracker.getProcessingStateForSession(sessionId);
		if (procState == null) {
			// A run another window of this account started in this conversation: this window streams
			// it too (issue #544), and a question it asks is as much this window's to answer as an
			// approval is (#393).
			PendingInteractionRegistry.PendingRun run =
				PendingInteractionRegistry.findBySession(_account, sessionId);
			procState = run == null ? null : run.state();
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
					sendEvent("user_interaction", DtoMapper.toJson(
						DtoMapper.toUserInteractionEvent(req, _locale)));
					_emittedInteractionIds.add(req.getId());
				} catch (Exception e) {
					Logger.error("Failed to emit user interaction event (id: " + req.getId()
						+ ", type: " + req.getType() + ")", e, ChatSSEHandler.class);
				}
			}
		}
	}

	private void sendHeartbeat() {
		try {
			HeartbeatEvent event = HeartbeatEvent.create()
				.setTs(System.currentTimeMillis());
			sendEvent("heartbeat", DtoMapper.toJson(event));
		} catch (Exception e) {
			Logger.error("Failed to send heartbeat", e, ChatSSEHandler.class);
		}
	}

	void sendEvent(String eventType, String data) {
		if (_closed.get()) {
			return;
		}

		_frames.add(frame(eventType, data));
		_lastActivityTime = System.currentTimeMillis();
	}

	/**
	 * Writes what the cycle produced as one patch, and stops once the window is no longer shown.
	 */
	private void flushFrames() {
		if (_closed.get()) {
			return;
		}
		try {
			if (!_frames.isEmpty()) {
				String patch = patch(_frames);
				_frames.clear();
				deliver(patch);
			}
			if (!isWindowShown()) {
				stop();
			}
		} catch (Exception e) {
			Logger.error("Failed to write chat frames", e, ChatSSEHandler.class);
			stop();
		}
	}

	/**
	 * Puts one patch on the window's event stream, to this handler's listener id.
	 */
	void deliver(String patch) {
		_queue.enqueue(PatchEvent.create().setControlId(_listener).setPatch(patch));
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
		sendEvent("run_started", DtoMapper.toJson(RunStartedEvent.create()
			.setRunId(started.runId())
			.setModel(started.model())
			.setUsedTokens(usedTokens())
			.setContextWindow(contextWindow())
			.setUserText(turn.userText())
			.setTurnNumber(turn.turnNumber())
			.setEdited(turn.edited())
			.setFromUser(turn.fromUser())
			.setTurnId(turn.turnId())));
	}

	private int usedTokens() {
		com.top_logic.ai.core.memory.ConversationMemory memory = _tracker.getConversationMemory();
		return memory == null ? 0 : memory.estimateTokens();
	}

	private int contextWindow() {
		Integer backendWindow = _runContextWindow;
		if (backendWindow != null) {
			return backendWindow.intValue();
		}
		com.top_logic.ai.core.memory.ConversationMemory memory = _tracker.getConversationMemory();
		return memory == null ? 0 : memory.contextWindowTokens();
	}

	// ---- Test seams (package-visible) ----

	/**
	 * Creates a handler whose {@link #sendEvent(String, String)} forwards event names to the given
	 * consumer instead of writing to a window. The tracker and the window are unused by the code
	 * paths exercised via {@link #onEventForTest(AgentEvent)}.
	 */
	static ChatSSEHandler recordingForTest(Consumer<String> eventNameSink) {
		return new ChatSSEHandler(null, null, null, null, null, "test", Locale.ENGLISH) {
			@Override
			void sendEvent(String eventType, String data) {
				eventNameSink.accept(eventType);
			}
		};
	}

	/** Submits an event directly to {@link #emitAgentEvent(AgentEvent)} for testing. */
	void onEventForTest(AgentEvent event) {
		emitAgentEvent(event);
	}

	/** No-op flush seam for test compatibility; real flush goes through the scheduled task. */
	void flushForTest() {
		// nothing to flush when using the recording factory
	}
}
