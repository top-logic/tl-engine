/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.tools.ToolRegistry;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Which conversation a window's chat shows: its active session, and the account the session was
 * activated for.
 *
 * <p>
 * What the conversation holds - its {@link ChatState}, its runs, its subagents - is not the window's:
 * it is the {@link ConversationRuntime} of the conversation, which every window showing it shares.
 * This manager points at it ({@link #runtime()}).
 * </p>
 */
public class ChatSessionManager {

	private final Object _lock = new Object();

	/** Back-reference to the owning tracker, told of every switch. */
	private volatile TaskProgressTracker _tracker;

	/** The currently active session ID, or null if none. */
	private volatile String _activeSessionId;

	/**
	 * The person the active session was established to belong to, or {@code null} when none is
	 * active.
	 *
	 * <p>
	 * Kept so that the writes this manager performs later - and on another thread - are aimed at
	 * the same owner the activation was granted for, rather than at whatever ID happens to be in
	 * {@link #_activeSessionId}.
	 * </p>
	 */
	private volatile Person _activeOwner;

	/**
	 * Whether {@link #_activeOwner} may write the active session, decided when the session was
	 * activated.
	 *
	 * <p>
	 * A window of an account that may only read the chat watches it: it does not answer what a
	 * subagent of the chat asks.
	 * </p>
	 */
	private volatile boolean _activeWritable;

	/**
	 * The runtime of the window while it shows no chat; created on first use.
	 *
	 * <p>
	 * What a run without a chat - a scheduled task that records none - is sent with, and where a
	 * setting made before any chat was opened is kept.
	 * </p>
	 */
	private ConversationRuntime _noChat;

	/** What is told when another session becomes the active one; see {@link #addActiveSessionListener}. */
	private final List<ActiveSessionRegistration> _activeSessionListeners = new CopyOnWriteArrayList<>();

	/**
	 * Is told when another session becomes the active one of a {@link ChatSessionManager}.
	 *
	 * @see ChatSessionManager#addActiveSessionListener(ActiveSessionListener)
	 */
	public interface ActiveSessionListener {

		/**
		 * Another session is the active one now.
		 *
		 * <p>
		 * Called on the thread that switched, after the switch is complete and outside of any lock of
		 * the manager.
		 * </p>
		 *
		 * @param sessionId
		 *        The id of the session that is active now.
		 * @param owner
		 *        The person the session was activated for.
		 */
		void activeSessionChanged(String sessionId, Person owner);
	}

	/** One registered {@link ActiveSessionListener}, inactive once disposed. */
	private final class ActiveSessionRegistration implements Registration {

		final ActiveSessionListener _listener;

		private volatile boolean _active = true;

		ActiveSessionRegistration(ActiveSessionListener listener) {
			_listener = listener;
		}

		@Override
		public void dispose() {
			_active = false;
			_activeSessionListeners.remove(this);
		}

		@Override
		public boolean isActive() {
			return _active;
		}
	}

	/**
	 * Sets the owning {@link TaskProgressTracker}.
	 */
	void setTracker(TaskProgressTracker tracker) {
		_tracker = tracker;
	}

	/**
	 * The runtime of the conversation this window shows, or the window's own one while it shows none.
	 */
	public ConversationRuntime runtime() {
		String sessionId = _activeSessionId;
		if (sessionId != null) {
			return ConversationRuntimes.of(sessionId);
		}
		synchronized (_lock) {
			if (_noChat == null) {
				_noChat = ConversationRuntimes.detached();
			}
			return _noChat;
		}
	}

	/**
	 * The state of the chat this window shows, or the window's own state when it shows none.
	 *
	 * <p>
	 * One object, read in one step: a run captures it when it is sent, and reads and writes it to its
	 * end, whatever chat the window shows by then (#844).
	 * </p>
	 */
	public ChatState getActiveChatState() {
		return runtime().chatState(_activeOwner);
	}

	/**
	 * The state of the given chat if it is in memory, else <code>null</code>.
	 */
	public ChatState getChatState(String sessionId) {
		ConversationRuntime runtime = ConversationRuntimes.find(sessionId);
		return runtime == null ? null : runtime.loadedChatState();
	}

	/**
	 * The state of the given chat of the given account, to act on without showing it - rating an
	 * answer, dropping turns.
	 *
	 * @param sessionId
	 *        The chat; the caller has established that the given account may act on it.
	 * @param owner
	 *        The account acting.
	 * @return The chat's state, or <code>null</code> when no chat is named.
	 */
	public ChatState chatStateFor(String sessionId, Person owner) {
		if (sessionId == null) {
			return null;
		}
		return ConversationRuntimes.of(sessionId).chatState(owner);
	}

	/**
	 * Returns the active session's {@link Chat}.
	 *
	 * @see #getActiveChatState()
	 */
	public Chat getActiveChat() {
		return getActiveChatState().chat();
	}

	/**
	 * Returns the active session's {@link ConversationMemory}.
	 *
	 * @see #getActiveChatState()
	 */
	public ConversationMemory getActiveConversationMemory() {
		return getActiveChatState().memory();
	}

	/**
	 * Returns the active session's {@link ConversationLog}.
	 *
	 * @see #getActiveChatState()
	 */
	public ConversationLog getOrCreateConversationLog() {
		return getActiveChatState().log();
	}

	/**
	 * Returns the active session's {@link TaskStore}.
	 *
	 * @see #getActiveChatState()
	 */
	public TaskStore getActiveTaskStore() {
		return getActiveChatState().taskStore();
	}

	/**
	 * Returns the active session's {@link ToolRegistry}, or {@code null} if none has been set.
	 *
	 * @see #getActiveChatState()
	 */
	public ToolRegistry getActiveToolRegistry() {
		return getActiveChatState().toolRegistry();
	}

	/**
	 * Returns the active session's {@link SubagentJobRegistry}, creating one on first use.
	 * Returns {@code null} if no session is active.
	 */
	public SubagentJobRegistry getActiveSubagentRegistry() {
		if (_activeSessionId == null) {
			return null;
		}
		return runtime().subagentRegistry(_activeWritable ? _activeOwner : null);
	}

	/**
	 * The background subagent of the given chat with the given id.
	 *
	 * <p>
	 * The id of the lead's tool call that started it, when given, makes sure a card finds the
	 * subagent it shows and no other. Does not check who asks: the caller makes sure the account may
	 * act on the chat.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat; <code>null</code> finds nothing.
	 * @param subagentId
	 *        The subagent's id within its chat, e.g. {@code sa-2}.
	 * @param parentToolCallId
	 *        The id of the call that started it; empty takes the first subagent with that id.
	 * @return The subagent's job, or <code>null</code> if there is none.
	 */
	public static SubagentJob findSubagent(String sessionId, String subagentId, String parentToolCallId) {
		if (sessionId == null || subagentId == null) {
			return null;
		}
		boolean anyCall = parentToolCallId == null || parentToolCallId.isEmpty();
		for (SubagentJobRegistry registry : SubagentRegistries.ofConversation(sessionId)) {
			SubagentJob job = registry.get(subagentId);
			if (job != null && (anyCall || parentToolCallId.equals(job.parentToolCallId()))) {
				return job;
			}
		}
		return null;
	}

	/**
	 * Returns the active session ID, or null if none.
	 */
	public String getActiveSessionId() {
		return _activeSessionId;
	}

	/**
	 * The person the active session belongs to, or {@code null} when no session is active.
	 *
	 * <p>
	 * Established by {@link #switchSession(String, Person)} and not by the caller asking, so a
	 * later write can be aimed at the owner the activation was granted for.
	 * </p>
	 */
	public Person getActiveOwner() {
		return _activeOwner;
	}

	/**
	 * Registers a listener that is told whenever another session becomes the active one.
	 *
	 * <p>
	 * Only a switch to another session is reported: activating the session that is already the
	 * active one, and a refused switch, report nothing.
	 * </p>
	 *
	 * @return The registration; disposing it ends the notification, also of a notification that is
	 *         running and has not reached the listener yet.
	 */
	public Registration addActiveSessionListener(ActiveSessionListener listener) {
		ActiveSessionRegistration registration = new ActiveSessionRegistration(listener);
		_activeSessionListeners.add(registration);
		return registration;
	}

	/**
	 * Switches the active session and announces the switch, see
	 * {@link #switchSession(String, Person, boolean)}.
	 */
	public boolean switchSession(String sessionId, Person owner) {
		return switchSession(sessionId, owner, true);
	}

	/**
	 * Makes the given session the one this window shows, after asking that the given person may read
	 * it.
	 *
	 * <p>
	 * Showing a conversation is what puts it in front of a user - it becomes the context the model is
	 * given and the transcript the next turn is written into - so the session has to be established
	 * as this person's here, not only in whichever handler called. A handler that forgets to ask gets
	 * a refused switch and keeps the session it had. The settings of the session shown before are
	 * stored on the way out.
	 * </p>
	 *
	 * @param sessionId
	 *        The session ID to switch to.
	 * @param owner
	 *        The person acting; they must be allowed to read the session. {@code null} may read
	 *        nothing.
	 * @param announce
	 *        Whether a switch to another session is announced to the
	 *        {@link #addActiveSessionListener(ActiveSessionListener) listeners}. <code>false</code>
	 *        only for a switch the browser's own chat element asked for - it opens the session
	 *        itself and reports it - see {@link TaskProgressTracker#adoptActiveSessionId(String, Person)}.
	 * @return whether the session is now the active one.
	 */
	public boolean switchSession(String sessionId, Person owner, boolean announce) {
		if (sessionId == null) {
			return false;
		}
		if (sessionId.equals(_activeSessionId) && owner != null && owner.equals(_activeOwner)) {
			return true;
		}
		TLObject incoming = ChatHistoryService.findAccessibleSession(sessionId, owner, SimpleBoundCommandGroup.READ);
		if (incoming == null) {
			Logger.warn("Refused to activate chat session " + sessionId + ": not readable for "
				+ (owner == null ? "nobody" : "this user") + ".", ChatSessionManager.class);
			return false;
		}
		boolean writable = ChatHistoryService.isAllowed(owner, incoming, SimpleBoundCommandGroup.WRITE);
		String outgoingId;
		Person outgoingOwner;
		boolean switched;
		synchronized (_lock) {
			outgoingId = _activeSessionId;
			outgoingOwner = _activeOwner;
			switched = !sessionId.equals(outgoingId);
			_activeSessionId = sessionId;
			_activeOwner = owner;
			_activeWritable = writable;
		}
		ConversationRuntime runtime = ConversationRuntimes.of(sessionId);
		runtime.chatState(owner);
		// A subagent that finishes or asks before anybody sends wakes the lead.
		runtime.existingSubagentRegistry(writable ? owner : null);
		if (switched && outgoingId != null) {
			ConversationRuntime outgoing = ConversationRuntimes.find(outgoingId);
			if (outgoing != null) {
				outgoing.persistSettings(outgoingOwner);
			}
		}
		// The window shows the chat from now on: a subagent's result that ended before is no news. A
		// reader who may not write the chat leaves it as it is.
		if (writable) {
			ChatHistoryService.markSeen(incoming);
		}
		notifyTracker();
		if (switched && announce) {
			notifyActiveSessionChanged(sessionId, owner);
		}
		return true;
	}

	private void notifyTracker() {
		TaskProgressTracker tracker = _tracker;
		if (tracker != null) {
			tracker.activeSessionChanged();
		}
	}

	private void notifyActiveSessionChanged(String sessionId, Person owner) {
		for (ActiveSessionRegistration registration : _activeSessionListeners) {
			if (registration.isActive()) {
				registration._listener.activeSessionChanged(sessionId, owner);
			}
		}
	}

	/**
	 * Stops showing a session that no longer exists.
	 *
	 * <p>
	 * A deleted chat must not stay the active one: the next message would be written into a session
	 * that is gone. Nothing is stored on the way out - there is nothing left to store it into.
	 * </p>
	 *
	 * @param sessionId
	 *        The deleted session's id; unknown ids and {@code null} are a no-op.
	 * @return Whether this window showed that session.
	 */
	public boolean forgetSession(String sessionId) {
		if (sessionId == null || sessionId.isEmpty()) {
			return false;
		}
		synchronized (_lock) {
			if (!sessionId.equals(_activeSessionId)) {
				return false;
			}
			_activeSessionId = null;
			_activeOwner = null;
			_activeWritable = false;
			// Nothing of the deleted chat carries over to what the window shows next.
			_noChat = null;
		}
		notifyTracker();
		return true;
	}

	/**
	 * Stores the settings of the active chat, see {@link ConversationRuntime#persistSettings(Person)}.
	 */
	public void persistActiveSession() {
		if (_activeSessionId != null) {
			runtime().persistSettings(_activeOwner);
		}
	}
}
