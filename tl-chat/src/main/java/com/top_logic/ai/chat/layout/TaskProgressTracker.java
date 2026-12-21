/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.listener.Registration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.task.TaskStore;

/**
 * One window's chat: which conversation it shows, the account it acts for, and the runs it started.
 *
 * <p>
 * What a conversation holds - its state, its runs, its subagents - is the
 * {@link ConversationRuntime} of the conversation, shared by every window that shows it; the
 * accessors of this tracker read and write the one of the conversation the window shows. A question
 * about a named conversation - is it busy, what does it run - is answered by its runtime, whichever
 * window started the run.
 * </p>
 *
 * <p>
 * The chat UIs of the window observe the conversation it shows ({@link #observe(ChatEventHandler)}):
 * they are registered with its runtime, and moved along when the window switches to another one.
 * </p>
 */
public class TaskProgressTracker {

	private final ChatSessionManager _sessionManager;

	{
		_sessionManager = new ChatSessionManager();
		_sessionManager.setTracker(this);
	}

	/**
	 * The runtimes of the runs this window started, by task ID, until they are cleaned up.
	 */
	private final Map<String, ConversationRuntime> _runs = new ConcurrentHashMap<>();

	/** The chat UIs of this window observing the conversation it shows. */
	private final List<Observation> _observations = new CopyOnWriteArrayList<>();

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

	/**
	 * Returns the chat for this window. Same instance for add and render so messages persist.
	 */
	public Chat getChat() {
		return _sessionManager.getActiveChat();
	}

	/**
	 * The runtime of the conversation this window shows, or the window's own one while it shows none.
	 *
	 * @see ChatSessionManager#runtime()
	 */
	public ConversationRuntime runtime() {
		return _sessionManager.runtime();
	}

	/**
	 * The runtime a run of the given chat belongs to: the conversation's, or the window's own one for
	 * a run without a chat.
	 */
	ConversationRuntime runtimeOf(String sessionId) {
		return sessionId == null ? runtime() : ConversationRuntimes.of(sessionId);
	}

	/**
	 * The user stopped the run of the given chat: no turn of the lead is started for its subagents'
	 * news until their next message.
	 */
	public void holdSubagentWakes(String sessionId) {
		runtimeOf(sessionId).holdSubagentWakes();
	}

	/**
	 * Registers a run this window started with the runtime of its chat.
	 *
	 * @param taskId
	 *        The task ID (must not be null).
	 * @param state
	 *        The processing state to register; its {@link AIProcessingState#getSessionId() chat}
	 *        names the runtime.
	 */
	public void addProcessingState(String taskId, AIProcessingState state) {
		ConversationRuntime runtime = runtimeOf(state.getSessionId());
		runtime.addRun(taskId, state);
		_runs.put(taskId, runtime);
	}

	/**
	 * Removes the run of the given task ID (called when processing finishes).
	 *
	 * @param taskId
	 *        The task ID to remove.
	 */
	public void removeProcessingState(String taskId) {
		if (taskId == null) {
			return;
		}
		ConversationRuntime runtime = _runs.remove(taskId);
		if (runtime != null) {
			runtime.removeRun(taskId);
		}
	}

	/**
	 * Returns the run of the given task ID this window started, or null if not found.
	 *
	 * @param taskId
	 *        The task ID.
	 * @return The processing state, or null.
	 */
	public AIProcessingState getProcessingState(String taskId) {
		ConversationRuntime runtime = taskId == null ? null : _runs.get(taskId);
		return runtime == null ? null : runtime.run(taskId);
	}

	/**
	 * Returns a run this window started: one in progress, else one that ended and was not cleaned up
	 * yet; null for none.
	 */
	public AIProcessingState getAnyActiveProcessingState() {
		AIProcessingState ended = null;
		for (Map.Entry<String, ConversationRuntime> entry : _runs.entrySet()) {
			AIProcessingState state = entry.getValue().run(entry.getKey());
			if (state == null) {
				continue;
			}
			if (state.isProcessing()) {
				return state;
			}
			if (ended == null) {
				ended = state;
			}
		}
		return ended;
	}

	/**
	 * Returns the run of the given chat session, whichever window started it, or null if that
	 * session has no run.
	 *
	 * <p>
	 * The run in progress is preferred over one that ended and was not cleaned up yet, so that a dead
	 * state (with a {@code null} {@code UserInteractionStore}) does not shadow the live run and
	 * swallow its pending questions.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat session id; null returns a run this window started.
	 */
	public AIProcessingState getProcessingStateForSession(String sessionId) {
		if (sessionId == null) {
			return getAnyActiveProcessingState();
		}
		ConversationRuntime runtime = ConversationRuntimes.find(sessionId);
		return runtime == null ? null : runtime.run();
	}

	/**
	 * Returns whether a turn of the given chat session is in progress, whichever window started it.
	 *
	 * <p>
	 * Runs are per-session: a run in another session does not block this one.
	 * </p>
	 */
	public boolean hasActiveProcessingStateFor(String sessionId) {
		if (sessionId == null) {
			return hasActiveProcessingState();
		}
		ConversationRuntime runtime = ConversationRuntimes.find(sessionId);
		return runtime != null && runtime.isBusy();
	}

	/**
	 * Returns whether a run this window started is in progress.
	 */
	public boolean hasActiveProcessingState() {
		for (Map.Entry<String, ConversationRuntime> entry : _runs.entrySet()) {
			AIProcessingState state = entry.getValue().run(entry.getKey());
			if (state != null && state.isProcessing()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Registers a chat UI of this window with the runtime of the conversation the window shows, and
	 * moves it along whenever the window switches to another one.
	 *
	 * <p>
	 * A chat UI of an account other than the one the shown conversation was activated for - another
	 * person signed in to the window - observes nothing until that person opens a conversation.
	 * </p>
	 *
	 * @return The registration; disposing it ends the observation.
	 */
	public Registration observe(ChatEventHandler handler) {
		Observation observation = new Observation(handler);
		_observations.add(observation);
		observation.follow();
		return observation;
	}

	/** The window shows another conversation, or the same one for another account. */
	void activeSessionChanged() {
		for (Observation observation : _observations) {
			observation.follow();
		}
	}

	/** The runtime the given chat UI of this window observes, <code>null</code> for none. */
	private ConversationRuntime observedBy(ChatEventHandler handler) {
		String sessionId = _sessionManager.getActiveSessionId();
		if (sessionId == null) {
			return runtime();
		}
		Person account = handler.getAccount();
		Person owner = _sessionManager.getActiveOwner();
		if (account != null && !account.equals(owner)) {
			return null;
		}
		return ConversationRuntimes.of(sessionId);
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
	 * listeners}. It selects nothing in a {@code <chat-conversation>}, which shows what its
	 * {@code input} channel holds. A command of the browser's chat element switches with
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
	 * Stops the given run, as the stop button does: its subagents, then the run.
	 *
	 * @see ConversationRuntime#cancelRun(AIProcessingState)
	 */
	public void cancelRun(AIProcessingState state) {
		ConversationRuntime runtime = state.getRuntime();
		(runtime != null ? runtime : runtimeOf(state.getSessionId())).cancelRun(state);
	}

	/**
	 * Stops the prompt improvement of this window.
	 *
	 * <p>
	 * For a window whose chat no longer serves the account it was started for - another person
	 * signed in to the window. The runs of that account go on: they belong to their conversations,
	 * which the next person sees only if they may read them.
	 * </p>
	 */
	public void cancelPromptImprovement() {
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

	/** One chat UI of this window observing the conversation the window shows. */
	private final class Observation implements Registration {

		private final ChatEventHandler _handler;

		private ConversationRuntime _runtime;

		private Registration _registration;

		private boolean _disposed;

		Observation(ChatEventHandler handler) {
			_handler = handler;
		}

		/** Registers the chat UI with the runtime of the conversation the window shows now. */
		synchronized void follow() {
			if (_disposed) {
				return;
			}
			ConversationRuntime target = observedBy(_handler);
			if (target == _runtime) {
				return;
			}
			if (_registration != null) {
				_registration.dispose();
			}
			_runtime = target;
			_registration = target == null ? null : target.addHandler(_handler);
		}

		@Override
		public synchronized void dispose() {
			_disposed = true;
			_observations.remove(this);
			if (_registration != null) {
				_registration.dispose();
				_registration = null;
			}
			_runtime = null;
		}

		@Override
		public synchronized boolean isActive() {
			return !_disposed;
		}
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
