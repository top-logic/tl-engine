/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import com.top_logic.ai.chat.api.messages.MessageFeedbackDto;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.WindowScope;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.task.TaskStore;

/**
 * Session-scoped storage for chat state and processing management.
 *
 * <p>
 * This tracker stores session state associated with a {@link WindowScope}, making it
 * persist across UI navigation within the same session.
 * </p>
 */
public class TaskProgressTracker {

	/** Static storage keyed by WindowScope (weak references for automatic cleanup). */
	private static final Map<WindowScope, TaskProgressTracker> TRACKERS = new WeakHashMap<>();

	private final ChatSessionManager _sessionManager;

	{
		_sessionManager = new ChatSessionManager();
		_sessionManager.setTracker(this);
	}

	/**
	 * Active AI processing states keyed by task ID. Supports concurrent processing (e.g. when two
	 * users share a session) and eliminates the single-slot overwrite race where a second request
	 * could overwrite the first request's state before its background task starts.
	 */
	private final ConcurrentHashMap<String, AIProcessingState> _processingStates = new ConcurrentHashMap<>();

	/**
	 * The account this window's chat acts for, <code>null</code> while nobody signed in has used it.
	 *
	 * @see #claim(Person)
	 */
	private Person _account;

	/** Configured prompt-improver agent name, or {@code null} when the feature is disabled. */
	private volatile String _promptImproverAgentName = null;

	/** Current prompt-improvement run, independent of the main chat processing states. */
	private final AtomicReference<PromptImprovementState> _promptImprovementState = new AtomicReference<>();

	/** Whether the runs of this tracker have nobody to ask. Only a scheduled run sets it. */
	private volatile boolean _unattended = false;

	/** Whether this tracker serves no chat window. Only a {@code HeadlessChatRun} sets it. */
	private volatile boolean _windowless = false;

	/** Told of the requests of every run of this tracker; see {@link #getInteractionListener()}. */
	private volatile InteractionListener _interactionListener;

	/** What the user's last message in this window was sent with; see {@link #getLastSend()}. */
	private volatile ChatProcessor.LastSend _lastSend;

	/** Guards the decision that a chat of this window is idle and a turn may start. */
	private final Object _sendLock = new Object();

	/**
	 * Returns the chat for this window. Same instance for add and render so messages persist.
	 */
	public Chat getChat() {
		return _sessionManager.getActiveChat();
	}

	/**
	 * What the user's last message in this window was sent with, or <code>null</code> if they have
	 * sent none. A lead turn started for subagents' news runs with it.
	 */
	ChatProcessor.LastSend getLastSend() {
		return _lastSend;
	}

	/** @see #getLastSend() */
	void setLastSend(ChatProcessor.LastSend lastSend) {
		_lastSend = lastSend;
	}

	/**
	 * The user stopped the run of the given chat: no turn of the lead is started for its subagents'
	 * news until their next message.
	 */
	public void holdSubagentWakes(String sessionId) {
		SubagentWaker waker = _sessionManager.getSubagentWaker(sessionId);
		if (waker != null) {
			waker.userStopped();
		}
	}

	/**
	 * The lock under which a send decides that the chat is idle and registers its run, so that a send
	 * of the user and a lead turn started for subagents' news cannot both start.
	 */
	Object sendLock() {
		return _sendLock;
	}

	/**
	 * Registers a processing state for the given task ID.
	 *
	 * @param taskId
	 *        The task ID (must not be null).
	 * @param state
	 *        The processing state to register.
	 */
	public void addProcessingState(String taskId, AIProcessingState state) {
		_processingStates.put(taskId, state);
	}

	/**
	 * Removes the processing state for the given task ID (called when processing finishes).
	 *
	 * @param taskId
	 *        The task ID to remove.
	 */
	public void removeProcessingState(String taskId) {
		if (taskId != null) {
			_processingStates.remove(taskId);
		}
	}

	/**
	 * Evicts completed (non-{@link AIProcessingState#isProcessing() processing}) states for the
	 * given chat session.
	 *
	 * <p>
	 * Called when a new run starts for a session so a prior run's dead state cannot linger and
	 * shadow the new run in {@link #getProcessingStateForSession(String)}. Only non-processing
	 * states are removed, so an in-flight run of the same session is never touched. Evicting at run
	 * start (rather than at run end) is safe: the completed run's final events have already been
	 * flushed to the client - the user only sends a follow-up message after seeing the previous run
	 * finish.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat session id; {@code null} is a no-op.
	 */
	public void evictCompletedStatesForSession(String sessionId) {
		if (sessionId == null) {
			return;
		}
		_processingStates.values()
			.removeIf(state -> sessionId.equals(state.getSessionId()) && !state.isProcessing());
	}

	/**
	 * Returns the processing state for the given task ID, or null if not found.
	 *
	 * @param taskId
	 *        The task ID.
	 * @return The processing state, or null.
	 */
	public AIProcessingState getProcessingState(String taskId) {
		return _processingStates.get(taskId);
	}

	/**
	 * Returns any active processing state, or null if none. Used by SSE handlers, polling
	 * endpoints, and UI rendering that need to find "the" current state without knowing the task
	 * ID.
	 *
	 * @return An active processing state, or any remaining state, or null.
	 */
	public AIProcessingState getAnyActiveProcessingState() {
		for (AIProcessingState state : _processingStates.values()) {
			if (state.isProcessing()) {
				return state;
			}
		}
		// Fall back to any remaining state (completed but not yet cleaned up)
		var it = _processingStates.values().iterator();
		return it.hasNext() ? it.next() : null;
	}

	/**
	 * Returns the processing state of the run in the given chat session, or null if that session
	 * has no run.
	 *
	 * <p>
	 * Unlike {@link #getAnyActiveProcessingState()}, this never returns another session's run — so
	 * a background run's interactions are not surfaced into the foreground chat.
	 * </p>
	 *
	 * <p>
	 * When several states share the session id (e.g. a completed run whose state has not been
	 * evicted yet plus the live run of a follow-up message), the {@link AIProcessingState#isProcessing()
	 * processing} one is preferred. This mirrors {@link #getAnyActiveProcessingState()} and prevents a
	 * dead state (with a {@code null} {@code UserInteractionStore}) from shadowing the live run and
	 * swallowing its pending questions.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat session id; null returns any active state (single-session fallback).
	 */
	public AIProcessingState getProcessingStateForSession(String sessionId) {
		if (sessionId == null) {
			return getAnyActiveProcessingState();
		}
		AIProcessingState anyMatch = null;
		for (AIProcessingState state : _processingStates.values()) {
			if (sessionId.equals(state.getSessionId())) {
				if (state.isProcessing()) {
					return state;
				}
				if (anyMatch == null) {
					anyMatch = state;
				}
			}
		}
		return anyMatch;
	}

	/**
	 * Returns whether an AI task is currently in progress for the given chat session.
	 *
	 * <p>
	 * Runs are per-session: a run in another session does not block this one.
	 * </p>
	 */
	public boolean hasActiveProcessingStateFor(String sessionId) {
		if (sessionId == null) {
			return hasActiveProcessingState();
		}
		for (AIProcessingState state : _processingStates.values()) {
			if (state.isProcessing() && sessionId.equals(state.getSessionId())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns whether any AI task is currently in progress for this tracker.
	 */
	public boolean hasActiveProcessingState() {
		for (AIProcessingState state : _processingStates.values()) {
			if (state.isProcessing()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The account this chat acts for, <code>null</code> while nobody signed in has used it.
	 *
	 * @see #claim(Person)
	 */
	public synchronized Person getAccount() {
		return _account;
	}

	/**
	 * Makes this the chat of the given account, unless it already serves another one.
	 *
	 * <p>
	 * A tracker belongs to the first account that acts through it. A login in the window keeps the
	 * window's sub-session and changes its person; the tracker then serves another account, and
	 * the window's chat needs a new one (see
	 * {@link ChatSessionRegistry#tracker(com.top_logic.base.context.TLSubSessionContext, String, Person)}).
	 * </p>
	 *
	 * @param account
	 *        The acting account; <code>null</code> (nobody signed in) claims nothing.
	 * @return Whether this tracker serves the given account now - for <code>null</code>, whether
	 *         it serves nobody.
	 */
	public synchronized boolean claim(Person account) {
		if (_account == null) {
			_account = account;
		}
		return _account == account || (_account != null && _account.equals(account));
	}

	/**
	 * Returns the administrator-configured prompt-improver agent name, or {@code null} when prompt
	 * improvement is disabled for this chat.
	 */
	public String getPromptImproverAgentName() {
		return _promptImproverAgentName;
	}

	/**
	 * Stores the administrator-configured prompt-improver agent name.
	 *
	 * @param agentName
	 *        The configured agent name, or {@code null} to disable prompt improvement.
	 */
	public void setPromptImproverAgentName(String agentName) {
		_promptImproverAgentName = agentName;
	}

	/**
	 * Returns the current prompt-improvement run, or {@code null} if none is active.
	 */
	public PromptImprovementState getPromptImprovementState() {
		return _promptImprovementState.get();
	}

	/**
	 * Installs a prompt-improvement run and returns the previously installed run, if any.
	 */
	public PromptImprovementState replacePromptImprovementState(PromptImprovementState state) {
		return _promptImprovementState.getAndSet(state);
	}

	/**
	 * Clears the given prompt-improvement run only if it is still current.
	 *
	 * @return Whether the run was current and has been cleared.
	 */
	public boolean clearPromptImprovementState(PromptImprovementState state) {
		return _promptImprovementState.compareAndSet(state, null);
	}

	/**
	 * Cancels the current prompt-improvement run when its request ID matches.
	 *
	 * @param requestId
	 *        The request ID supplied by the client.
	 * @return Whether a matching run was found and cancelled.
	 */
	public boolean cancelPromptImprovement(String requestId) {
		PromptImprovementState state = _promptImprovementState.get();
		if (state == null || requestId == null || !requestId.equals(state.getRequestId())) {
			return false;
		}
		state.getCancellationToken().cancel();
		return true;
	}

	/**
	 * The approval mode of the active chat.
	 *
	 * @see ChatState#approvalMode()
	 */
	public ApprovalMode getApprovalMode() {
		return activeChat().approvalMode();
	}

	/**
	 * Sets the approval mode of the active chat.
	 *
	 * @see ChatState#approvalMode()
	 */
	public void setApprovalMode(ApprovalMode mode) {
		activeChat().setApprovalMode(mode);
	}

	/**
	 * Whether the runs started through this tracker have no human who could answer a question.
	 *
	 * <p>
	 * {@code false} for every tracker of a browser window, which is what the chat UI creates: there
	 * is a person looking at it. It is set by an entry point that has no window at all - the
	 * scheduler's {@code AgentTask} - and {@code ChatProcessor} carries it into the run's
	 * {@link com.top_logic.ai.core.agent.ToolContext#attended() tool context} and into its
	 * security context's background ceiling.
	 * </p>
	 *
	 * <p>
	 * Deliberately <em>not</em> derived from {@link #getApprovalMode()}. A user can switch their own
	 * chat to {@link ApprovalMode#AUTO_APPROVE}, and that says they do not want to confirm each tool
	 * call - not that they have left the room. Only the caller who knows there is no window can
	 * answer this.
	 * </p>
	 */
	public boolean isUnattended() {
		return _unattended;
	}

	/**
	 * Declares that the runs of this tracker have nobody to ask.
	 *
	 * @see #isUnattended()
	 */
	public void setUnattended(boolean unattended) {
		_unattended = unattended;
	}

	/**
	 * Whether the runs of this tracker are shown in no chat window.
	 *
	 * <p>
	 * <code>false</code> for every tracker of a browser window. A run without a window - a scheduled
	 * task, a service, a script - may still be {@link #isUnattended() attended}, when a person
	 * answers its approvals from another window. What only a chat window can show is not asked
	 * there: the sign-in at an MCP server, whose card takes a token.
	 * </p>
	 *
	 * @see com.top_logic.ai.core.agent.approval.ApprovalCallback#hasChat()
	 */
	public boolean isWindowless() {
		return _windowless;
	}

	/**
	 * Declares that the runs of this tracker are shown in no chat window.
	 *
	 * @see #isWindowless()
	 */
	public void setWindowless(boolean windowless) {
		_windowless = windowless;
	}

	/**
	 * The listener that the store of every run of this tracker tells of its approvals and questions,
	 * beside the chat windows of the account; <code>null</code> for none.
	 *
	 * <p>
	 * Set by an entry point that brings a way to the person of its own, a run without a window
	 * ({@link com.top_logic.ai.chat.run.HeadlessChatRun}); a browser window sets none.
	 * </p>
	 */
	public InteractionListener getInteractionListener() {
		return _interactionListener;
	}

	/**
	 * Sets the listener of the requests of the runs started from now on.
	 *
	 * @see #getInteractionListener()
	 */
	public void setInteractionListener(InteractionListener listener) {
		_interactionListener = listener;
	}

	/**
	 * Returns the active session ID for persistence, or null if no session is selected.
	 */
	public String getActiveSessionId() {
		return _sessionManager.getActiveSessionId();
	}

	/**
	 * Makes the given session the one this window's chat shows, from outside the browser's own chat
	 * element - a chat started by a command of the page ({@link ChatStart}), a scheduled run.
	 *
	 * <p>
	 * A switch to another session is announced to the
	 * {@link ChatSessionManager#addActiveSessionListener(ChatSessionManager.ActiveSessionListener)
	 * listeners}: the chat elements displaying this window's chat write it onto their selection and
	 * the browser opens it. A command of the browser's chat element switches with
	 * {@link #adoptActiveSessionId(String, Person)} instead.
	 * </p>
	 *
	 * @param sessionId
	 *        The session ID; null to clear.
	 * @param owner
	 *        The person acting; the session must be theirs, or nothing is switched.
	 * @return whether the session is now the active one.
	 */
	public boolean setActiveSessionId(String sessionId, Person owner) {
		return _sessionManager.switchSession(sessionId, owner, true);
	}

	/**
	 * Makes the given session the one this window's chat shows, for a command of the browser's own
	 * chat element - a pick from its list, a send, a regenerate.
	 *
	 * <p>
	 * Not announced to the
	 * {@link ChatSessionManager#addActiveSessionListener(ChatSessionManager.ActiveSessionListener)
	 * listeners}: the browser has opened the session itself and reports it onto the selection once
	 * its command is answered. An announcement would reach the browser before that answer - during
	 * the first send of a new chat, before the browser knows the id of the chat its send created -
	 * and the browser would open the "other" chat, resetting the conversation in the middle of its
	 * turn.
	 * </p>
	 *
	 * @param sessionId
	 *        The session ID; null to clear.
	 * @param owner
	 *        The person acting; the session must be theirs, or nothing is switched.
	 * @return whether the session is now the active one.
	 *
	 * @see #setActiveSessionId(String, Person)
	 */
	public boolean adoptActiveSessionId(String sessionId, Person owner) {
		return _sessionManager.switchSession(sessionId, owner, false);
	}

	/**
	 * Registers a listener that is told whenever another session becomes this window's active one by
	 * {@link #setActiveSessionId(String, Person)}.
	 *
	 * @see ChatSessionManager#addActiveSessionListener(ChatSessionManager.ActiveSessionListener)
	 */
	public Registration addActiveSessionListener(ChatSessionManager.ActiveSessionListener listener) {
		return _sessionManager.addActiveSessionListener(listener);
	}

	/**
	 * The person the active session belongs to, or {@code null} when no session is active.
	 *
	 * @see ChatSessionManager#getActiveOwner()
	 */
	public Person getSessionOwner() {
		return _sessionManager.getActiveOwner();
	}

	/**
	 * Returns the active session's {@link TaskStore}.
	 */
	public TaskStore getActiveTaskStore() {
		return _sessionManager.getActiveTaskStore();
	}

	/**
	 * Returns the active session's {@link SubagentJobRegistry}, creating one on first use.
	 * Returns {@code null} if no session is active.
	 */
	public SubagentJobRegistry getActiveSubagentRegistry() {
		return _sessionManager.getActiveSubagentRegistry();
	}

	/**
	 * Returns the session-scoped tool registry, or {@code null} if not yet created.
	 */
	public ToolRegistry getActiveToolRegistry() {
		return _sessionManager.getActiveToolRegistry();
	}

	/**
	 * The state of the chat this window shows, or the window's own state when it shows none.
	 *
	 * @see ChatSessionManager#getActiveChatState()
	 */
	public ChatState activeChat() {
		return _sessionManager.getActiveChatState();
	}

	/**
	 * The window this tracker belongs to has ended: stops listening to the subagents of its chats.
	 *
	 * @see ChatSessionManager#close()
	 */
	public void close() {
		_sessionManager.close();
		PendingInteractionRegistry.windowClosed(this);
	}

	/**
	 * Stops the given run of this window, as the stop button does: its subagents, then the run.
	 *
	 * <p>
	 * The subagents are cancelled through this window's {@link SubagentJobRegistry}, which the
	 * tracker hands out for its active chat only, so that step is skipped when the window has moved
	 * on to another chat since the run started - cancelling the subagents of a chat nobody asked
	 * about would be worse than leaving this one's running until they finish. What the cancelled
	 * subagents report does not start the lead again. Cancelling the run's token ends a wait for an
	 * approval or an answer as well, which the run then discards.
	 * </p>
	 *
	 * @param state
	 *        A run of this window.
	 */
	public void cancelRun(AIProcessingState state) {
		SubagentJobRegistry subagentRegistry =
			Objects.equals(state.getSessionId(), getActiveSessionId()) ? getActiveSubagentRegistry() : null;
		if (subagentRegistry != null) {
			holdSubagentWakes(state.getSessionId());
			int cancelledSubagents = subagentRegistry.cancelAll();
			if (cancelledSubagents > 0) {
				Logger.info("Cancelled " + cancelledSubagents + " running subagent(s) on orchestrator cancel.",
					TaskProgressTracker.class);
			}
		}
		CancellationToken cancellationToken = state.getCancellationToken();
		if (cancellationToken != null) {
			cancellationToken.cancel();
		}
	}

	/**
	 * Stops everything that runs in this window: every run ({@link #cancelRun(AIProcessingState)})
	 * and the prompt improvement.
	 *
	 * <p>
	 * For a window whose chat no longer serves the account it was started for - another person
	 * signed in to the window.
	 * </p>
	 */
	public void cancelRuns() {
		for (AIProcessingState state : _processingStates.values()) {
			if (state.isProcessing()) {
				cancelRun(state);
			}
		}
		PromptImprovementState improvement = _promptImprovementState.get();
		if (improvement != null) {
			improvement.getCancellationToken().cancel();
		}
	}

	/**
	 * Returns the session manager for this tracker.
	 */
	public ChatSessionManager getSessionManager() {
		return _sessionManager;
	}

	/**
	 * Returns the conversation memory for this session, creating it on first access. The memory
	 * uses a {@link com.top_logic.ai.core.memory.TruncatingStrategy} to keep conversation
	 * context within the configured token budget.
	 */
	public ConversationMemory getConversationMemory() {
		return _sessionManager.getActiveConversationMemory();
	}

	/**
	 * Gets or creates a {@link TaskProgressTracker} from the given {@link WindowScope}.
	 *
	 * @param windowScope
	 *        The window scope to get/store the tracker.
	 * @return The tracker instance, never null.
	 */
	public static TaskProgressTracker getInstance(WindowScope windowScope) {
		synchronized (TRACKERS) {
			TaskProgressTracker tracker = TRACKERS.get(windowScope);
			if (tracker == null) {
				tracker = new TaskProgressTracker();
				TRACKERS.put(windowScope, tracker);
			}
			return tracker;
		}
	}

	/** Adds a skill to the ones loaded in the active chat. */
	public void addLoadedSkill(String skillId) {
		activeChat().addLoadedSkill(skillId);
	}

	/**
	 * The skills loaded in the active chat, in the order they were loaded.
	 *
	 * @see ChatState#loadedSkills()
	 */
	public Set<String> getLoadedSkills() {
		return activeChat().loadedSkills();
	}

	/** What the runs of the active chat have spent together. */
	public TokenUsage getCumulativeUsage() {
		return activeChat().cumulativeUsage();
	}

	/**
	 * Records, changes or withdraws the rating of one answer of the active chat.
	 *
	 * @see ChatState#setFeedback(int, String, String)
	 */
	public void setFeedback(int turnIndex, String rating, String note) {
		activeChat().setFeedback(turnIndex, rating, note);
	}

	/** Every rating of the active chat, in turn order. */
	public List<MessageFeedbackDto> getFeedback() {
		return activeChat().feedback();
	}

	/**
	 * Drops the ratings of the active chat's turns that no longer exist.
	 *
	 * @see ChatState#dropFeedbackFrom(int)
	 */
	public void dropFeedbackFrom(int turnCount) {
		activeChat().dropFeedbackFrom(turnCount);
	}

	/** Effort level last chosen in the active chat, or {@code null}. */
	public String getEffort() {
		return activeChat().effort();
	}

	/** Remembers the effort level chosen for the active chat. */
	public void setEffort(String effort) {
		activeChat().setEffort(effort);
	}

	/**
	 * Generates a unique task ID for tracking a processing request.
	 *
	 * @return A unique task ID.
	 */
	public String generateTaskId() {
		return UUID.randomUUID().toString();
	}

	/**
	 * State of one prompt-improvement request.
	 */
	public static final class PromptImprovementState {

		private final String _requestId;

		private final CancellationToken _cancellationToken;

		/**
		 * Creates a prompt-improvement state.
		 *
		 * @param requestId
		 *        Correlation ID of the browser request.
		 * @param cancellationToken
		 *        Token that cooperatively cancels this run.
		 */
		public PromptImprovementState(String requestId, CancellationToken cancellationToken) {
			_requestId = requestId;
			_cancellationToken = cancellationToken;
		}

		/** Returns the correlation ID of this request. */
		public String getRequestId() {
			return _requestId;
		}

		/** Returns the cancellation token of this run. */
		public CancellationToken getCancellationToken() {
			return _cancellationToken;
		}
	}
}
