/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArraySet;

import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The chat UIs currently observing agent runs, keyed by {@link TaskProgressTracker}.
 *
 * <p>
 * A {@link ChatEventHandler} registers itself when its connection opens and unregisters when it
 * closes; {@link ChatProcessor} looks up the handlers of the windows showing the conversation it is
 * running in ({@link #findStreamTargets(TaskProgressTracker, String)}). Because the
 * registry is typed by the interface, a chat UI other than {@link ChatSSEHandler} can register and
 * receives the same events at the same points.
 * </p>
 *
 * <p>
 * At most one handler per tracker is addressed at a time: the most recently registered active one.
 * The browser opens a fresh SSE stream when the user switches sessions, and another window may open
 * the conversation at any point of the run, so a run must always resolve its handlers per event
 * rather than capture them at run start.
 * </p>
 */
public final class ChatEventHandlerRegistry {

	private static final CopyOnWriteArraySet<ChatEventHandler> HANDLERS = new CopyOnWriteArraySet<>();

	/** Not instantiable. */
	private ChatEventHandlerRegistry() {
		// Static registry.
	}

	/**
	 * Registers a handler as the observer of its {@link ChatEventHandler#getTracker() tracker}.
	 *
	 * <p>
	 * Handlers of the same tracker that have gone inactive are dropped, so a reconnecting UI does
	 * not accumulate dead entries.
	 * </p>
	 */
	public static void register(ChatEventHandler handler) {
		TaskProgressTracker tracker = handler.getTracker();
		HANDLERS.removeIf(existing -> existing.getTracker() == tracker && !existing.isActive());
		HANDLERS.add(handler);
	}

	/**
	 * Removes a handler; a no-op if it is not registered.
	 */
	public static void unregister(ChatEventHandler handler) {
		HANDLERS.remove(handler);
	}

	/**
	 * The active handler observing the given tracker.
	 *
	 * @return The most recently registered active handler, or {@code null} if the tracker is
	 *         currently unobserved.
	 */
	public static ChatEventHandler find(TaskProgressTracker tracker) {
		ChatEventHandler candidate = null;
		for (ChatEventHandler handler : HANDLERS) {
			if (handler.getTracker() == tracker && handler.isActive()) {
				candidate = handler;
			}
		}
		return candidate;
	}

	/**
	 * The active chat UIs of this account that are showing the given conversation.
	 *
	 * <p>
	 * How a run reaches the reader rather than the window it was started in. A run belongs to a
	 * conversation, not to a tab: the tab that sent the message may be closed long before the answer
	 * is ready, while another window of the same account has that very conversation open and is
	 * still showing it as running (issue #512). What the run has to say when it ends is addressed to
	 * whoever is looking at the conversation, and that is what this answers.
	 * </p>
	 *
	 * <p>
	 * Which conversation a window is showing is its tracker's active session, so a window that has
	 * moved on to another chat is not in the list - the answer of a chat it is no longer looking at
	 * is not its business, and it will read the recorded turn when it comes back.
	 * </p>
	 *
	 * @param owner
	 *        The account the run belongs to; <code>null</code> matches nothing.
	 * @param sessionId
	 *        The id of the chat the run belongs to; <code>null</code> matches nothing.
	 * @return The matching handlers, in no particular order, at most one per window; never
	 *         <code>null</code>.
	 */
	public static List<ChatEventHandler> findForSession(Person owner, String sessionId) {
		if (owner == null || sessionId == null) {
			return new ArrayList<>();
		}
		// One per window: a window that has just reconnected may still have its old stream
		// registered, and the newest registration is the one it is listening on, as in find().
		Map<TaskProgressTracker, ChatEventHandler> result = new LinkedHashMap<>();
		for (ChatEventHandler handler : HANDLERS) {
			TaskProgressTracker tracker = handler.getTracker();
			if (tracker == null || !handler.isActive()) {
				continue;
			}
			if (owner.equals(handler.getAccount()) && sessionId.equals(tracker.getActiveSessionId())) {
				result.put(tracker, handler);
			}
		}
		return new ArrayList<>(result.values());
	}

	/**
	 * The active chat UIs of every account that are showing the given conversation.
	 *
	 * <p>
	 * Whoever may read a conversation sees its run live, not only the account the run belongs to. A
	 * window shows a conversation only after it was allowed to: its tracker's active session is set by
	 * a switch that checks that the window's account may read it
	 * ({@link TaskProgressTracker#getSessionOwner()} is the account the check was made for). The
	 * right is therefore asked when the conversation is opened, not for every frame, and a window
	 * whose account changed since - a login in the window - is left out until it opens the
	 * conversation again.
	 * </p>
	 *
	 * @param sessionId
	 *        The id of the chat; <code>null</code> matches nothing.
	 * @return The matching handlers, in no particular order, at most one per window; never
	 *         <code>null</code>.
	 */
	public static List<ChatEventHandler> findViewers(String sessionId) {
		if (sessionId == null) {
			return new ArrayList<>();
		}
		Map<TaskProgressTracker, ChatEventHandler> result = new LinkedHashMap<>();
		for (ChatEventHandler handler : HANDLERS) {
			TaskProgressTracker tracker = handler.getTracker();
			if (tracker == null || !handler.isActive()) {
				continue;
			}
			Person account = handler.getAccount();
			if (account != null && account.equals(tracker.getSessionOwner())
				&& sessionId.equals(tracker.getActiveSessionId())) {
				result.put(tracker, handler);
			}
		}
		return new ArrayList<>(result.values());
	}

	/**
	 * The chat UIs a running run streams to: every window showing its conversation, of whichever
	 * account may read it.
	 *
	 * <p>
	 * A conversation can be open in more than one window, and each of them shows the turn while it
	 * is being written - not only the window the message was sent from (issue #544). That window is
	 * always among them while it is showing the conversation, also when its chat UI does not
	 * {@link ChatEventHandler#getAccount() say whose} it is.
	 * </p>
	 *
	 * <p>
	 * What the run asks - an approval - is no frame for a window that may only watch: see
	 * {@link #findAnswerTargets(TaskProgressTracker, Person, String)}.
	 * </p>
	 *
	 * @param startedIn
	 *        The tracker of the window the run was started in.
	 * @param sessionId
	 *        The id of the chat the run belongs to; <code>null</code> for a run that has none, which
	 *        streams to the window it was started in alone.
	 * @return Never <code>null</code>; at most one handler per window.
	 */
	public static List<ChatEventHandler> findStreamTargets(TaskProgressTracker startedIn, String sessionId) {
		return withOwn(startedIn, sessionId, findViewers(sessionId));
	}

	/**
	 * The chat UIs that are told what a running run asks its account - an approval it waits for,
	 * and that it was answered: the windows of the run's account showing its conversation.
	 *
	 * <p>
	 * Only the run's account answers what its run asks, so a window of another account that watches
	 * the conversation is not shown the request.
	 * </p>
	 *
	 * @param startedIn
	 *        The tracker of the window the run was started in.
	 * @param owner
	 *        The account the run belongs to.
	 * @param sessionId
	 *        The id of the chat the run belongs to; <code>null</code> for a run that has none, which
	 *        asks in the window it was started in alone.
	 * @return Never <code>null</code>; at most one handler per window.
	 */
	public static List<ChatEventHandler> findAnswerTargets(TaskProgressTracker startedIn, Person owner,
			String sessionId) {
		return withOwn(startedIn, sessionId, sessionId == null ? new ArrayList<>() : findForSession(owner, sessionId));
	}

	/** The given handlers, plus the one of the window the run was started in while it shows the chat. */
	private static List<ChatEventHandler> withOwn(TaskProgressTracker startedIn, String sessionId,
			List<ChatEventHandler> result) {
		ChatEventHandler own = find(startedIn);
		if (sessionId == null) {
			return own == null ? List.of() : List.of(own);
		}
		if (own != null && sessionId.equals(startedIn.getActiveSessionId())
			&& result.stream().noneMatch(handler -> handler.getTracker() == startedIn)) {
			result.add(own);
		}
		return result;
	}

	/**
	 * The chat UIs showing that conversation, of whichever account may read it, or the given one
	 * when none is.
	 *
	 * <p>
	 * What a run says when it ends - the rendered answer, or the error that replaces it - is
	 * addressed with this. The fallback is the window the run was started in, and it is used only
	 * when nobody has the conversation open: the turn is recorded before the run reports it, so the
	 * next window to open the chat reads it from the transcript.
	 * </p>
	 *
	 * @param sessionId
	 *        The id of the chat the run belongs to; <code>null</code> for a run that has none.
	 * @param startedIn
	 *        The handler of the window the run was started in, or <code>null</code> when it had
	 *        none.
	 * @return Never <code>null</code>; empty when nothing can be told.
	 * @see #findViewers(String)
	 */
	public static List<ChatEventHandler> findViewers(String sessionId, ChatEventHandler startedIn) {
		List<ChatEventHandler> attached = findViewers(sessionId);
		if (!attached.isEmpty()) {
			return attached;
		}
		return startedIn == null ? List.of() : List.of(startedIn);
	}

	/**
	 * The active handlers of every window this account has a chat open in, except the given one.
	 *
	 * <p>
	 * What a run asks its user belongs to the account, so several windows can be showing the same
	 * pending approval. When it is answered - in one of them, in another channel or on another node -
	 * the windows have to be told; most of them have no run of their own to hear it from.
	 * </p>
	 *
	 * <p>
	 * Which account a chat UI belongs to is the UI's own answer ({@link ChatEventHandler#getAccount()});
	 * a UI that does not say is left out.
	 * </p>
	 *
	 * @param owner
	 *        The account; <code>null</code> matches nothing.
	 * @param except
	 *        The tracker to leave out, or <code>null</code> to leave out none.
	 * @return The matching handlers, in no particular order; never <code>null</code>.
	 */
	public static List<ChatEventHandler> findOthers(Person owner, TaskProgressTracker except) {
		List<ChatEventHandler> result = new ArrayList<>();
		if (owner == null) {
			return result;
		}
		for (ChatEventHandler handler : HANDLERS) {
			TaskProgressTracker tracker = handler.getTracker();
			if (tracker == null || tracker == except || !handler.isActive()) {
				continue;
			}
			if (owner.equals(handler.getAccount())) {
				result.add(handler);
			}
		}
		return result;
	}

}
