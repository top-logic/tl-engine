/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.protocol.PageNavigationEvent;
import com.top_logic.layout.react.protocol.WindowCloseEvent;
import com.top_logic.layout.react.protocol.WindowFocusEvent;
import com.top_logic.layout.react.protocol.WindowOpenEvent;
import com.top_logic.layout.react.protocol.WindowTitleEvent;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.util.TLContextManager;

/**
 * Per-session registry of the browser windows of that session.
 *
 * <p>
 * Stored as an HTTP session attribute, so it dies with the session - a logout therefore discards
 * every window it knows. A login within a window keeps the session and changes only its ID, which
 * the registry follows ({@link #handleSessionIdChange(HttpSession, String)}). Each window is represented by one {@link WindowEntry} that owns its
 * per-window state; the registry only maps window IDs to entries, resolves singleton windows, and
 * decides when a window has stayed away long enough to be torn down: one whose page was unloaded
 * ({@link #sweepUnloadedWindows(String)}) and one whose client went away
 * ({@link #tearDownIfAbandoned(String, long)}).
 * </p>
 */
public class ReactWindowRegistry implements HttpSessionBindingListener {

	private static final String SESSION_ATTRIBUTE_KEY = "tl.react.windowRegistry";

	/**
	 * The registries of all live sessions, by session ID.
	 *
	 * <p>
	 * A registry is reachable through its HTTP session, but a session that ends is announced by its
	 * ID alone - {@link com.top_logic.base.bus.UserEvent} carries no session object, and the
	 * container hands out none for a foreign ID. This index closes that gap.
	 * </p>
	 *
	 * @implNote Entries are removed in {@link #valueUnbound(HttpSessionBindingEvent)}, which the
	 *           container calls for every attribute of an ending session, so the index cannot
	 *           outlive the sessions it points to. A session whose ID changes is re-indexed by
	 *           {@link #handleSessionIdChange(HttpSession, String)}.
	 */
	private static final ConcurrentHashMap<String, ReactWindowRegistry> REGISTRIES_BY_SESSION_ID =
		new ConcurrentHashMap<>();

	/**
	 * Listener on the requests of a session, which are what keeps the session from timing out.
	 *
	 * @see ReactWindowRegistry#addActivityListener(ActivityListener)
	 */
	public interface ActivityListener {

		/**
		 * Called for a request of the session, which restarted the session's inactivity timeout.
		 *
		 * <p>
		 * Called within an {@link Interaction} of the session, so it may change the control trees
		 * of the session's windows. That interaction is not necessarily the request's own: if
		 * another thread keeps the trees busy when the request arrives, the call happens in that
		 * thread, when its interaction closes. Only the latest of the requests that arrived in the
		 * meantime is reported then.
		 * </p>
		 *
		 * @param accessTime
		 *        When the request arrived, as epoch milliseconds. This is the reference point of the
		 *        renewed timeout - deliberately not
		 *        {@link jakarta.servlet.http.HttpSession#getLastAccessedTime()}, which reports the
		 *        request before this one while the container measures inactivity from this one.
		 * @param maxInactiveSeconds
		 *        How long the session survives without a request, see
		 *        {@link jakarta.servlet.http.HttpSession#getMaxInactiveInterval()}. A value
		 *        {@code <= 0} means that it never times out.
		 */
		void handleActivity(long accessTime, int maxInactiveSeconds);

	}

	private final ConcurrentHashMap<String, WindowEntry> _windows = new ConcurrentHashMap<>();

	/**
	 * The most window names {@link #reportStaleWindow(String, String)} remembers as reported.
	 *
	 * <p>
	 * A session reports the windows of the browser tabs sharing its cookie, which are few. The limit
	 * only keeps a client inventing window names from growing the set: when it is reached, the set
	 * is cleared, and the windows reported afterwards are logged at info level once more.
	 * </p>
	 */
	private static final int MAX_REPORTED_WINDOWS = 64;

	/**
	 * The names of the windows whose stale requests were reported at info level, see
	 * {@link #reportStaleWindow(String, String)}.
	 *
	 * <p>
	 * A name is forgotten when the window displays a page again ({@link #issuePageLoad(String)}),
	 * so that the window becoming stale once more is reported again.
	 * </p>
	 */
	private final Set<String> _reportedWindows = ConcurrentHashMap.newKeySet();

	/** Maps singleton keys to window IDs for singleton window reuse. */
	private final ConcurrentHashMap<String, String> _singletonKeys = new ConcurrentHashMap<>();

	/**
	 * How long a window whose page was unloaded is kept before it is torn down.
	 *
	 * <p>
	 * A reload is back within a fraction of a second, so any value well above that separates a reload
	 * from a window that really went away.
	 * </p>
	 */
	private static final long UNLOAD_GRACE_MILLIS = 30_000;

	/**
	 * How long a window whose client went away - no event stream is connected and no poll arrives -
	 * is kept before it is torn down.
	 *
	 * <p>
	 * Above the few seconds a browser needs to reconnect its event stream, and above
	 * {@link SSEUpdateQueue#POLL_ORPHAN_MILLIS}, after which a polling client counts as gone in the
	 * first place, so that a client that reconnects is never torn down.
	 * </p>
	 *
	 * @see SSEUpdateQueue#clientGoneSince(long)
	 */
	public static final long DISCONNECT_GRACE_MILLIS = 60_000;

	/**
	 * How long the end of the session waits at most for a request that still keeps the control trees
	 * of the session busy.
	 *
	 * <p>
	 * The container ends all sessions one after another in the same thread, so a long-running request
	 * of one session must not hold up the end of the others. A request that takes longer releases
	 * the windows itself when it completes, see {@link #valueUnbound(HttpSessionBindingEvent)}.
	 * </p>
	 */
	public static final long SESSION_END_WAIT_MILLIS = 1_000;

	/**
	 * The picks started in this session and not yet reported, by correlation token.
	 *
	 * @see ElementPicker
	 */
	private final ConcurrentHashMap<String, PendingPick> _pendingPicks = new ConcurrentHashMap<>();

	private final ReentrantLock _requestLock = new ReentrantLock();

	/**
	 * The number of pages rendered in this session, the source of the page-load tokens.
	 *
	 * @see #issuePageLoad(String)
	 */
	private final AtomicLong _pageLoads = new AtomicLong();

	/**
	 * The current ID of the session this registry belongs to, remembered for the index.
	 *
	 * @see #handleSessionIdChange(HttpSession, String)
	 */
	private volatile String _sessionId;

	/**
	 * The listeners to inform about the requests of this session.
	 *
	 * @see #noteActivity(HttpSession)
	 */
	private final List<ActivityListener> _activityListeners = new CopyOnWriteArrayList<>();

	/**
	 * The latest request of this session that the {@link #_activityListeners} have not been told
	 * about yet, or {@code null} if there is none.
	 *
	 * @see #noteActivity(HttpSession)
	 */
	private final AtomicReference<Activity> _pendingActivity = new AtomicReference<>();

	/**
	 * Whether the session has ended and its windows are still to be released.
	 *
	 * @see #releaseWindows()
	 */
	private final AtomicBoolean _releasePending = new AtomicBoolean();

	/**
	 * What every {@link Interaction} of this session does when it closes: tell the
	 * {@link #_activityListeners} about the {@link #_pendingActivity}, and release the windows of a
	 * session that ended in the meantime.
	 */
	private final Interaction.DeferredWork _deferredWork = new Interaction.DeferredWork() {
		@Override
		public boolean isPending() {
			return _pendingActivity.get() != null || _releasePending.get();
		}

		@Override
		public void run() {
			announceActivity();
			releaseWindows();
		}
	};

	/**
	 * A request of the session, as reported to an {@link ActivityListener}.
	 *
	 * @param accessTime
	 *        When the request arrived, as epoch milliseconds.
	 * @param maxInactiveSeconds
	 *        How long the session survives without a request.
	 */
	private record Activity(long accessTime, int maxInactiveSeconds) {

		/**
		 * The later of the two given activities, the second one if they arrived at the same time.
		 */
		static Activity later(Activity recorded, Activity arrived) {
			if (recorded == null || arrived.accessTime() >= recorded.accessTime()) {
				return arrived;
			}
			return recorded;
		}

	}

	/**
	 * Creates a new {@link ReactWindowRegistry}.
	 *
	 * @param sessionId
	 *        The ID of the session this registry belongs to.
	 */
	public ReactWindowRegistry(String sessionId) {
		_sessionId = sessionId;
	}

	/**
	 * The registry of the given session, or {@code null} if the session has none yet.
	 *
	 * @see #forSession(HttpSession)
	 */
	public static ReactWindowRegistry lookup(HttpSession session) {
		return (ReactWindowRegistry) session.getAttribute(SESSION_ATTRIBUTE_KEY);
	}

	/**
	 * Gets the registry for the given session, creating it if necessary.
	 */
	public static ReactWindowRegistry forSession(HttpSession session) {
		ReactWindowRegistry registry =
			(ReactWindowRegistry) session.getAttribute(SESSION_ATTRIBUTE_KEY);
		if (registry == null) {
			synchronized (session) {
				registry = (ReactWindowRegistry) session.getAttribute(SESSION_ATTRIBUTE_KEY);
				if (registry == null) {
					registry = new ReactWindowRegistry(session.getId());
					session.setAttribute(SESSION_ATTRIBUTE_KEY, registry);
					REGISTRIES_BY_SESSION_ID.put(session.getId(), registry);
				}
			}
		}
		return registry;
	}

	/**
	 * Follows a change of the ID of the given session, e.g. by
	 * {@link jakarta.servlet.http.HttpServletRequest#changeSessionId()} on a login.
	 *
	 * <p>
	 * The registry of the session stays the same, and so do its windows: only the ID it is known
	 * by changes, both in the index of all registries and for asking the {@link SessionService}
	 * about the session's user.
	 * </p>
	 *
	 * @param session
	 *        The session, already carrying its new ID.
	 * @param formerId
	 *        The ID the session had before.
	 *
	 * @see SessionIdChangeListener
	 */
	static void handleSessionIdChange(HttpSession session, String formerId) {
		synchronized (session) {
			ReactWindowRegistry registry = lookup(session);
			if (registry == null) {
				return;
			}
			String newId = session.getId();
			registry._sessionId = newId;
			REGISTRIES_BY_SESSION_ID.put(newId, registry);
			REGISTRIES_BY_SESSION_ID.remove(formerId, registry);
		}
	}

	/**
	 * Registers a listener on the requests of this session.
	 *
	 * <p>
	 * Nothing else tells a control that the session's inactivity timeout was restarted: a request
	 * renews it as a side effect, and the moment it would expire passes without any request at all.
	 * A control counting down to that moment therefore has to be told about every request, see
	 * {@code SessionTimeoutNoticeElement}.
	 * </p>
	 *
	 * @param listener
	 *        Informed about the requests of this session until it is
	 *        {@link #removeActivityListener(ActivityListener) removed}, within an
	 *        {@link Interaction} of this session - possibly in another thread than the request's
	 *        and later than the request, see {@link #noteActivity(HttpSession)}. A control
	 *        registering one must remove it when it is disposed, since the registry outlives the
	 *        windows it holds.
	 */
	public void addActivityListener(ActivityListener listener) {
		_activityListeners.add(listener);
	}

	/**
	 * Removes a listener registered with {@link #addActivityListener(ActivityListener)}.
	 */
	public void removeActivityListener(ActivityListener listener) {
		_activityListeners.remove(listener);
	}

	/**
	 * Reports that a request of this registry's session is being handled, restarting the session's
	 * inactivity timeout.
	 *
	 * <p>
	 * The {@link ActivityListener}s change control trees, so they are informed within an
	 * {@link Interaction}. This method never waits for one: it is called for every request of the
	 * session, a stylesheet request included. If no other thread keeps the trees busy, the
	 * listeners are informed before this method returns. Otherwise the activity is recorded, and
	 * the thread holding the trees informs the listeners when its interaction closes, together
	 * with the updates of that interaction. Of the activities recorded in the meantime, only the
	 * latest is reported, since it supersedes the earlier ones.
	 * </p>
	 *
	 * @param session
	 *        The session the request belongs to, read for its inactivity interval.
	 *
	 * @see com.top_logic.layout.react.servlet.SessionActivityFilter
	 *
	 * @implNote The reference point passed on is the current time rather than
	 *           {@link HttpSession#getLastAccessedTime()}: the latter reports the request before
	 *           this one, while the container measures the inactivity that ends the session from
	 *           this one.
	 */
	public void noteActivity(HttpSession session) {
		if (_activityListeners.isEmpty()) {
			return;
		}
		Activity activity = new Activity(System.currentTimeMillis(), session.getMaxInactiveInterval());
		_pendingActivity.accumulateAndGet(activity, Activity::later);

		// Closing the interaction announces the activity; without one, the thread holding the
		// trees announces it when it closes its own.
		Interaction interaction = tryBeginInteraction(0);
		if (interaction != null) {
			interaction.close();
		}
	}

	/**
	 * Informs the {@link ActivityListener}s about the activity recorded by
	 * {@link #noteActivity(HttpSession)}, if any.
	 *
	 * <p>
	 * Done when an {@link Interaction} of this session closes, see {@link #_deferredWork}.
	 * </p>
	 */
	private void announceActivity() {
		Activity activity = _pendingActivity.getAndSet(null);
		if (activity == null) {
			return;
		}
		for (ActivityListener listener : _activityListeners) {
			try {
				listener.handleActivity(activity.accessTime(), activity.maxInactiveSeconds());
			} catch (RuntimeException | Error ex) {
				// A listener that fails must not keep the interaction from being completed, the
				// windows of an ended session from being released, nor the remaining listeners from
				// being informed.
				Logger.error("Failed to announce the activity of session '" + _sessionId + "'.", ex,
					ReactWindowRegistry.class);
			}
		}
	}

	/**
	 * Gets or creates the {@link SSEUpdateQueue} for the given window.
	 */
	public SSEUpdateQueue getOrCreateQueue(String windowId) {
		WindowEntry entry = getOrCreateWindow(windowId);
		// The window is being displayed again - a reload rather than a close.
		entry.markDisplayed();
		return entry.getQueue();
	}

	/**
	 * The {@link SSEUpdateQueue} of the given window that a client connects its event stream to, or
	 * {@code null} if the window does not exist.
	 *
	 * <p>
	 * Unlike {@link #getOrCreateQueue(String)}, a connection never creates a window: a window that
	 * is unknown was torn down, or belongs to a session that was replaced, and its page has to be
	 * reloaded. An existing window is being displayed again - a reload rather than a close.
	 * </p>
	 */
	public SSEUpdateQueue connectQueue(String windowId) {
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return null;
		}
		entry.markDisplayed();
		return entry.getQueue();
	}

	/**
	 * Gets the {@link SSEUpdateQueue} for the given window, or {@code null} if none exists.
	 */
	public SSEUpdateQueue getQueue(String windowId) {
		WindowEntry entry = _windows.get(windowId);
		return entry == null ? null : entry.getQueue();
	}

	/**
	 * The IDs of all windows that currently have an {@link SSEUpdateQueue} in this session.
	 *
	 * <p>
	 * Used by the headless interface to let a non-browser consumer discover the windows it can
	 * observe and drive.
	 * </p>
	 */
	public java.util.Set<String> windowNames() {
		return java.util.Collections.unmodifiableSet(_windows.keySet());
	}

	/**
	 * Reports a request for a window that displays no page of this session, which the request
	 * handler answers by letting the client reload its page.
	 *
	 * <p>
	 * Such a request is normal: the window may belong to a session that was replaced by a login in
	 * another tab sharing the session cookie, to a session that expired or did not survive a server
	 * restart, or it may have been torn down after its page left, see
	 * {@link #sweepUnloadedWindows(String)} and {@link #tearDownIfAbandoned(String, long)}. Window names are
	 * generated by the client, so a window that never existed cannot be told apart from these.
	 * </p>
	 *
	 * <p>
	 * The first report for a window is logged at info level, every further one only at debug level,
	 * since the client keeps sending requests until its reload is done. The windows the session
	 * knows are logged at debug level for diagnosis.
	 * </p>
	 *
	 * @param windowName
	 *        The name of the window the request addresses.
	 * @param request
	 *        A description of what arrived for the window, e.g. the command and its control.
	 */
	public void reportStaleWindow(String windowName, String request) {
		if (_reportedWindows.size() >= MAX_REPORTED_WINDOWS) {
			_reportedWindows.clear();
		}
		String message = request + " targets window '" + windowName
			+ "', which displays no page of this session; the client reloads the page.";
		if (_reportedWindows.add(windowName)) {
			Logger.info(message + " Further requests for this window are logged at debug level.",
				ReactWindowRegistry.class);
		}
		if (Logger.isDebugEnabled(ReactWindowRegistry.class)) {
			Logger.debug(message + " Known windows: " + windowNames(), ReactWindowRegistry.class);
		}
	}

	/**
	 * Gets or creates the {@link ModelScope} for the given window.
	 *
	 * <p>
	 * Each window gets its own {@link GlobalModelEventForwarder} with an independent
	 * {@link com.top_logic.knowledge.service.UpdateChain} cursor. Events synthesized on one
	 * scope are dispatched only to listeners registered on that scope.
	 * </p>
	 */
	public ModelScope getOrCreateModelScope(String windowId) {
		return getOrCreateWindow(windowId).getOrCreateModelScope();
	}

	/**
	 * Synthesizes pending model events for the given window.
	 *
	 * <p>
	 * Nothing is synthesized while this registry's session has no live user: the session is no
	 * longer registered with the {@link SessionService}, or the account it belongs to was deleted.
	 * Delivering the events would evaluate the window's controls on behalf of a user who is no
	 * longer logged in, or who no longer exists. The windows of such a session are told to reload
	 * once the session is logged out, and are torn down once it is invalidated
	 * ({@link #valueUnbound(HttpSessionBindingEvent)}); until then they only stop following the
	 * model. A session without a login is registered with the anonymous account, so its windows
	 * keep receiving events.
	 * </p>
	 *
	 * @param windowId
	 *        The window to synthesize events for.
	 */
	public void synthesizeModelEvents(String windowId) {
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return;
		}
		if (!hasLiveUser()) {
			if (Logger.isDebugEnabled(ReactWindowRegistry.class)) {
				Logger.debug("No model events for window '" + windowId + "': session '" + _sessionId
					+ "' has no live user.", ReactWindowRegistry.class);
			}
			return;
		}
		entry.synthesizeModelEvents();
	}

	/**
	 * Whether this registry's session is registered with the {@link SessionService} and belongs to
	 * an account that still exists.
	 *
	 * <p>
	 * While the {@link SessionService} is stopped, e.g. during a restart of the persistency layer,
	 * no session has a live user.
	 * </p>
	 */
	private boolean hasLiveUser() {
		if (!SessionService.Module.INSTANCE.isActive()) {
			return false;
		}
		// The user may be deleted: nothing but tValid() may be asked of it.
		Person user = SessionService.getInstance().getUser(_sessionId);
		return user != null && user.tValid();
	}

	/**
	 * Begins an {@link Interaction} with the control trees of this session.
	 *
	 * <p>
	 * Everything that changes the display - a command, a navigation, a window lifecycle event -
	 * happens within one, so that the trees are seen by one request at a time and the updates the
	 * change produces are delivered together once it has completed. Use it as a resource:
	 * </p>
	 *
	 * <pre>
	 * try (Interaction interaction = registry.beginInteraction()) {
	 * 	control.executeClientCommand(command, arguments);
	 * }
	 * </pre>
	 *
	 * @return The open interaction, to be closed when the change is complete.
	 */
	public Interaction beginInteraction() {
		return Interaction.begin(_requestLock, _deferredWork);
	}

	/**
	 * Whether the current thread has an {@link Interaction} with the control trees of this session
	 * open, so that it may change the display.
	 */
	public boolean isInteracting() {
		return _requestLock.isHeldByCurrentThread();
	}

	/**
	 * Begins an {@link Interaction} with the control trees of this session, unless another thread
	 * keeps one open for longer than the given time.
	 *
	 * <p>
	 * For a thread that must not wait for a long command, such as a background thread that
	 * delivers model events to a window: it either acts within an interaction, as
	 * {@link #beginInteraction()} does, or leaves the trees alone. A thread that already has an
	 * interaction open gets a nested one at once.
	 * </p>
	 *
	 * <pre>
	 * try (Interaction interaction = registry.tryBeginInteraction(timeout)) {
	 * 	if (interaction != null) {
	 * 		registry.synthesizeModelEvents(windowId);
	 * 	}
	 * }
	 * </pre>
	 *
	 * @param timeoutMillis
	 *        The time in milliseconds to wait at most for another thread's interaction to end,
	 *        {@code 0} not to wait.
	 * @return The open interaction, to be closed when the change is complete, or {@code null} if
	 *         another thread kept its interaction open for the given time, or the calling thread
	 *         was interrupted while it waited.
	 */
	public Interaction tryBeginInteraction(long timeoutMillis) {
		return Interaction.tryBegin(_requestLock, timeoutMillis, _deferredWork);
	}

	/**
	 * Registers a pick waiting for the user's click under the given correlation token.
	 *
	 * @see ElementPicker#start(ReactContext, ReactContext, PickKind, java.util.function.Consumer)
	 */
	public void registerPick(String token, PendingPick pending) {
		_pendingPicks.put(token, pending);
	}

	/**
	 * Looks up and removes the pending pick for the given token.
	 *
	 * @return The pending pick, or {@code null} if the token is unknown or already consumed.
	 */
	public PendingPick consumePick(String token) {
		return _pendingPicks.remove(token);
	}

	/**
	 * Opens a new window without a pre-built control tree.
	 *
	 * @param openerContext
	 *        The opener window's {@link ReactContext}.
	 * @param options
	 *        Window display options.
	 * @return The generated window ID.
	 */
	public String openWindow(ReactContext openerContext, WindowOptions options) {
		String existingWindowId = focusSingletonIfOpen(openerContext, options);
		if (existingWindowId != null) {
			return existingWindowId;
		}

		String windowId = generateWindowId();
		String openerWindowId = openerContext.getWindowName();

		WindowEntry entry = new WindowEntry(windowId, openerWindowId, options, null);
		_windows.put(windowId, entry);
		registerSingletonKey(options, windowId);

		WindowOpenEvent event = WindowOpenEvent.create()
			.setTargetWindowId(openerWindowId)
			.setWindowId(windowId)
			.setWidth(options.getWidth())
			.setHeight(options.getHeight())
			.setTitle(options.getTitle())
			.setResizable(options.isResizable());
		SSEUpdateQueue openerQueue = getQueue(openerWindowId);
		if (openerQueue != null) {
			openerQueue.enqueue(event);
		}

		return windowId;
	}

	/**
	 * Opens a new window with a control provider and model.
	 *
	 * @param openerContext
	 *        The opener window's {@link ReactContext}.
	 * @param controlProvider
	 *        The factory that creates the control tree for the new window.
	 * @param model
	 *        The model passed to the factory.
	 * @param options
	 *        Window display options.
	 * @return The generated window ID.
	 */
	public String openWindow(ReactContext openerContext, ReactControlProvider controlProvider,
			Object model, WindowOptions options) {
		return openWindow(openerContext, controlProvider, model, options, null);
	}

	/**
	 * Opens a new window with a control provider, model, and close callback.
	 *
	 * @param openerContext
	 *        The opener window's {@link ReactContext}.
	 * @param controlProvider
	 *        The factory that creates the control tree for the new window.
	 * @param model
	 *        The model passed to the factory.
	 * @param options
	 *        Window display options.
	 * @param closeCallback
	 *        Optional callback invoked when the window is closed, or null.
	 * @return The generated window ID.
	 */
	public String openWindow(ReactContext openerContext, ReactControlProvider controlProvider,
			Object model, WindowOptions options, Runnable closeCallback) {
		String existingWindowId = focusSingletonIfOpen(openerContext, options);
		if (existingWindowId != null) {
			return existingWindowId;
		}

		String windowId = generateWindowId();
		String openerWindowId = openerContext.getWindowName();

		WindowEntry entry =
			new WindowEntry(windowId, openerWindowId, controlProvider, model, options, closeCallback);
		_windows.put(windowId, entry);
		registerSingletonKey(options, windowId);

		WindowOpenEvent event = WindowOpenEvent.create()
			.setTargetWindowId(openerWindowId)
			.setWindowId(windowId)
			.setWidth(options.getWidth())
			.setHeight(options.getHeight())
			.setTitle(options.getTitle())
			.setResizable(options.isResizable());
		SSEUpdateQueue openerQueue = getQueue(openerWindowId);
		if (openerQueue != null) {
			openerQueue.enqueue(event);
		}

		return windowId;
	}

	/**
	 * Looks up a window by its ID.
	 *
	 * @return The window entry, or null if not found.
	 */
	public WindowEntry getWindow(String windowId) {
		return _windows.get(windowId);
	}

	/**
	 * The entry representing the given browser window, created on first sight.
	 *
	 * <p>
	 * Unlike {@link #openWindow(ReactContext, WindowOptions)}, this is for a window the browser opened
	 * by itself - a tab the user navigated to. Such a window has no opener, no display options and no
	 * control provider, but it holds the same per-window state as any other: the tree it currently
	 * displays, which {@link #windowUnloaded(String, String)} detaches and {@link #windowClosed(String)}
	 * disposes.
	 * </p>
	 */
	public WindowEntry getOrCreateWindow(String windowId) {
		return _windows.computeIfAbsent(windowId,
			id -> new WindowEntry(id, null, new WindowOptions(), null));
	}

	/**
	 * Called when a window is closed (either by the user or programmatically).
	 * Removes the entry, invokes the close callback (if any), then disposes the control tree, shuts
	 * the queue down, releases the window's {@link WindowEntry#releaseModelScope() model scope} and
	 * removes the window's subsession from the session.
	 *
	 * <p>
	 * The close callback and the disposal of the tree run in the window's own subsession, whatever
	 * window the calling request serves, so that they see the user and the locale of the window. The
	 * caller's subsession is restored afterwards. A window whose page was never rendered has no
	 * subsession; it is closed in the caller's context, or in a system context if the calling thread
	 * has none.
	 * </p>
	 *
	 * <p>
	 * A failure is logged, and does not keep the remaining steps from being done.
	 * </p>
	 *
	 * <p>
	 * Afterwards nothing of the window is left that observes the knowledge base: the released model
	 * scope and the removed subsession were the window's cursors on the update chain, which would
	 * otherwise keep every later commit in memory.
	 * </p>
	 */
	public void windowClosed(String windowId) {
		if (windowId == null) {
			return;
		}
		WindowEntry entry = _windows.remove(windowId);
		if (entry != null) {
			String singletonKey = entry.getOptions().getSingletonKey();
			if (singletonKey != null) {
				_singletonKeys.remove(singletonKey, windowId);
			}
			releaseWindow(entry, () -> inWindowContext(windowId, entry, () -> disposeWindow(entry)));
		}
	}

	/**
	 * Called when the opener of a window has found it closed by the user.
	 *
	 * <p>
	 * {@link #windowClosed(String) Closes} the window, unless the opener has yet to handle a request
	 * to {@link #focusWindow(String) focus} it: the opener opens the window again when that request
	 * arrives, and reports so, see {@link #windowReopened(String)}.
	 * </p>
	 *
	 * @param windowId
	 *        The window found closed; an unknown window is ignored.
	 * @param handledFocusCount
	 *        The {@link WindowEntry#getFocusCount() number} of the last request to focus the window
	 *        the opener has handled, {@code 0} for none.
	 */
	public void windowClosed(String windowId, int handledFocusCount) {
		if (windowId == null) {
			return;
		}
		WindowEntry entry = _windows.get(windowId);
		if (entry == null || handledFocusCount < entry.getFocusCount()) {
			return;
		}
		windowClosed(windowId);
	}

	/**
	 * Called when the opener of a window was asked to {@link #focusWindow(String) focus} it, found it
	 * closed by the user and has opened it again, before it loads the page of the window.
	 *
	 * <p>
	 * The window starts anew, as one opened for the first time: its content is
	 * {@link WindowEntry#requestRebuild() built again} instead of coming back as after a reload.
	 * </p>
	 *
	 * @param windowId
	 *        The window opened again.
	 * @return Whether the window is known. The page of an unknown window must not be loaded.
	 */
	public boolean windowReopened(String windowId) {
		WindowEntry entry = windowId == null ? null : _windows.get(windowId);
		if (entry == null) {
			return false;
		}
		// The page is on its way: the window is not collected as one whose page was unloaded.
		entry.markDisplayed();
		entry.requestRebuild();
		return true;
	}

	/**
	 * Called when the browser refused to open a window, e.g. because of a pop-up blocker.
	 *
	 * <p>
	 * Runs the {@link WindowEntry#getBlockedCallback() blocked callback} of the window in the
	 * context of its opener, which is where the user is told, then {@link #windowClosed(String)
	 * closes} the window, which never displayed anything.
	 * </p>
	 *
	 * @param windowId
	 *        The window the browser refused to open; an unknown window is ignored.
	 */
	public void windowBlocked(String windowId) {
		if (windowId == null) {
			return;
		}
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return;
		}
		Runnable blockedCallback = entry.getBlockedCallback();
		if (blockedCallback != null) {
			String openerId = entry.getOpenerWindowId();
			WindowEntry opener = openerId == null ? null : _windows.get(openerId);
			inWindowContext(openerId, opener, () -> {
				try {
					blockedCallback.run();
				} catch (Exception ex) {
					Logger.error("Error in window blocked callback for window '" + windowId + "'.",
						ex, ReactWindowRegistry.class);
				}
			});
		}
		windowClosed(windowId);
	}

	/**
	 * Closes the given window from the server: the browser window goes away and the window is
	 * {@link #windowClosed(String) torn down}.
	 *
	 * <p>
	 * The browser window is closed by its opener, which holds the handle to it, so the request is
	 * sent to the opener's update queue. A window whose opener is gone, or was reloaded and lost the
	 * handle, closes itself if it {@link WindowOptions#isCloseWithOpener() goes with its opener};
	 * otherwise it stays open showing a page whose window is gone.
	 * </p>
	 *
	 * @param windowId
	 *        The window to close; an unknown window is ignored.
	 */
	public void closeWindow(String windowId) {
		if (windowId == null) {
			return;
		}
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return;
		}
		SSEUpdateQueue openerQueue = getQueue(entry.getOpenerWindowId());
		if (openerQueue != null) {
			openerQueue.enqueue(WindowCloseEvent.create()
				.setTargetWindowId(entry.getOpenerWindowId())
				.setWindowId(windowId));
		}
		windowClosed(windowId);
	}

	/**
	 * Runs the close callback of the given window that was just removed, then releases its
	 * {@link #releaseResources(WindowEntry) resources} and its subsession. A step that fails is
	 * logged and does not keep the following ones from being done.
	 */
	private static void disposeWindow(WindowEntry entry) {
		String windowId = entry.getWindowId();
		Runnable closeCallback = entry.getCloseCallback();
		if (closeCallback != null) {
			try {
				closeCallback.run();
			} catch (RuntimeException | Error ex) {
				Logger.error("Error in window close callback for window '" + windowId + "'.",
					ex, ReactWindowRegistry.class);
			}
		}
		releaseResources(entry);

		// Last, because the close callback and the disposal of the tree need the subsession. The
		// thread keeps the subsession installed until the caller's is restored.
		releaseStep(entry, () -> removeSubSession(windowId));
	}

	/**
	 * Releases the given window by the given action, which sets up a context and
	 * {@link #releaseResources(WindowEntry) releases the resources} of the window in it. If the
	 * context cannot be set up, the resources are released without it. A failure is logged.
	 */
	private static void releaseWindow(WindowEntry entry, Runnable releaseInContext) {
		releaseStep(entry, releaseInContext);
		// Does nothing for a window released above.
		releaseResources(entry);
	}

	/**
	 * Releases what the given window holds: its control tree, its queue and its model scope. A step
	 * that fails is logged and does not keep the following ones from being done.
	 *
	 * <p>
	 * Does nothing for a window whose resources were released before.
	 * </p>
	 */
	private static void releaseResources(WindowEntry entry) {
		ReactControl rootControl = entry.getRootControl();
		if (rootControl != null) {
			releaseStep(entry, rootControl::cleanupTree);
		}

		// After the tree: disposing it unregisters its controls from the queue.
		releaseStep(entry, entry.getQueue()::shutdown);
		releaseStep(entry, entry::releaseModelScope);
	}

	/**
	 * Runs one step of releasing the given window, logging its failure.
	 */
	private static void releaseStep(WindowEntry entry, Runnable step) {
		try {
			step.run();
		} catch (RuntimeException | Error ex) {
			Logger.error("Failed to release window '" + entry.getWindowId() + "'.", ex, ReactWindowRegistry.class);
		}
	}

	/**
	 * Removes the subsession of the given window from the session of the current thread, if there is
	 * one.
	 */
	private static void removeSubSession(String windowId) {
		TLSessionContext session = TLContextManager.getSession();
		if (session != null) {
			session.removeSubSession(windowId);
		}
	}

	/**
	 * Runs the given action in the subsession of the given window, restoring the caller's
	 * subsession afterwards.
	 *
	 * <p>
	 * The controls of a window resolve labels, the current user and their locale from the
	 * subsession installed on the thread. A lifecycle event of a window - its page being unloaded,
	 * the window being closed or collected - reaches the registry from a request that serves no
	 * window at all or a different one, so the controls reacting to it see the window's own
	 * subsession only when it is installed for them.
	 * </p>
	 *
	 * <p>
	 * The subsession is the one the caller's session holds for the window, or else the one the window
	 * {@link WindowEntry#getSubSession() displays}. For a window that has neither - its page was never
	 * rendered, or a login replaced its session - the action runs in the caller's context, or in a
	 * system context if the calling thread has none, as the heartbeat of the window.
	 * </p>
	 *
	 * @param windowId
	 *        The window whose subsession to install.
	 * @param entry
	 *        The entry of the window, {@code null} if it is not known (any longer).
	 * @param action
	 *        What to do in that subsession. Run on the calling thread.
	 */
	private static void inWindowContext(String windowId, WindowEntry entry, Runnable action) {
		TLSubSessionContext subSession = windowSubSession(windowId);
		if (subSession == null && entry != null) {
			subSession = entry.getSubSession();
		}
		if (subSession == null) {
			ThreadContext.inContextOrSystem(ReactWindowRegistry.class, action::run);
		} else {
			ThreadContextManager.inContext(subSession, action::run);
		}
	}

	/**
	 * The subsession of the given window in the session of the current thread, or {@code null}
	 * if there is none.
	 */
	private static TLSubSessionContext windowSubSession(String windowId) {
		TLSessionContext session = TLContextManager.getSession();
		if (session == null) {
			return null;
		}
		return session.getSubSession(windowId);
	}

	/**
	 * Issues the token of a page about to be rendered into the given window.
	 *
	 * <p>
	 * The rendered page carries the token and reports it back when it is unloaded, see
	 * {@link #windowUnloaded(String, String)}. Tokens are unique within the session, so a window
	 * that is torn down and shown again under the same name never gets the token of an earlier page.
	 * </p>
	 *
	 * <p>
	 * A window displaying a page is no longer stale: should it become stale again, it is
	 * {@link #reportStaleWindow(String, String) reported} at info level once more.
	 * </p>
	 *
	 * @param windowId
	 *        The window whose page is rendered.
	 * @return The token of the page, from now on the {@link WindowEntry#getPageLoad() page the
	 *         window displays}.
	 */
	public String issuePageLoad(String windowId) {
		String pageLoad = Long.toString(_pageLoads.incrementAndGet());
		getOrCreateWindow(windowId).setPageLoad(pageLoad);
		_reportedWindows.remove(windowId);
		return pageLoad;
	}

	/**
	 * Reports that the page of the given window was unloaded, without saying whether it will come
	 * back.
	 *
	 * <p>
	 * Sent on {@code beforeunload}, which fires for a reload just as it does for a close. The window
	 * therefore keeps its queue, its control tree and its model scope for
	 * {@link #UNLOAD_GRACE_MILLIS}: a reload arriving within that period finds all of it and can
	 * render the tree it already has, while a window that really went away is collected by
	 * {@link #sweepUnloadedWindows(String)}.
	 * </p>
	 *
	 * <p>
	 * The report of a page that is no longer displayed is ignored. A reload renders the page that
	 * replaces the unloaded one, and the unload report may arrive only afterwards: it then speaks of
	 * a page the window no longer displays, and acting on it would take the displayed tree off the
	 * screen and collect a window that is still open. A report naming no page is taken to speak of
	 * the displayed one.
	 * </p>
	 *
	 * <p>
	 * The tree is detached in the window's own subsession, so that the controls reacting to the
	 * detach see the user and the locale of the window rather than those of the request reporting
	 * the unload. The caller's subsession is restored afterwards.
	 * </p>
	 *
	 * @param windowId
	 *        The window whose page was unloaded.
	 * @param pageLoad
	 *        The {@link #issuePageLoad(String) token} of the unloaded page, or {@code null} if
	 *        the page carries none.
	 */
	public void windowUnloaded(String windowId, String pageLoad) {
		if (windowId == null) {
			return;
		}
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return;
		}
		if (pageLoad != null && !pageLoad.equals(entry.getPageLoad())) {
			return;
		}
		entry.markUnloaded();

		// Nothing is displayed until the page comes back, so the tree stops observing the model. It
		// re-attaches by being rendered again; a page that does not come back is collected by
		// sweepUnloadedWindows(String).
		ReactControl rootControl = entry.getRootControl();
		if (rootControl != null) {
			// No page shows the detached tree, so nothing leaving it is a navigation the client is to
			// be told about: the URL of the unloaded page is the one a reload comes back with.
			SSEUpdateQueue queue = entry.getQueue();
			RouteManager routeManager = queue == null ? null : queue.getRouteManager();
			if (routeManager == null) {
				inWindowContext(windowId, entry, rootControl::detach);
			} else {
				inWindowContext(windowId, entry, () -> routeManager.unreported(rootControl::detach));
			}
		}
	}

	/**
	 * Tears down the windows whose page was unloaded and did not come back within
	 * {@link #UNLOAD_GRACE_MILLIS}, except the window whose page the current request displays.
	 *
	 * <p>
	 * Called from request handling rather than from a timer, so that the teardown runs in a thread
	 * that has a session context - {@link #windowClosed(String)} runs close callbacks and disposes
	 * control trees. Each window is torn down in its own subsession, not in the one of the window
	 * whose request triggers the sweep. A window whose grace period expires while its session makes
	 * no further requests is released when the session ends
	 * ({@link #valueUnbound(HttpSessionBindingEvent)}).
	 * </p>
	 *
	 * <p>
	 * The requested window has come back, however long its page was away - a tab that left the
	 * application for another site and returns by a link or the back button. It is marked as
	 * displayed before anything is torn down, so that neither this sweep nor one of another request
	 * takes away the subsession the request is about to display the window in.
	 * </p>
	 *
	 * @param displayedWindow
	 *        The window whose page the current request displays; {@code null} for none.
	 */
	public void sweepUnloadedWindows(String displayedWindow) {
		sweepUnloadedWindows(displayedWindow, System.currentTimeMillis());
	}

	/**
	 * {@link #sweepUnloadedWindows(String)} at the given time.
	 *
	 * @param displayedWindow
	 *        The window whose page the current request displays; {@code null} for none.
	 * @param now
	 *        The current time in milliseconds.
	 */
	public void sweepUnloadedWindows(String displayedWindow, long now) {
		if (displayedWindow != null) {
			WindowEntry displayed = _windows.get(displayedWindow);
			if (displayed != null) {
				displayed.markDisplayed();
			}
		}
		for (WindowEntry entry : _windows.values()) {
			long unloadedAt = entry.getUnloadedAt();
			if (unloadedAt == 0 || now - unloadedAt < UNLOAD_GRACE_MILLIS) {
				continue;
			}
			String windowId = entry.getWindowId();
			// Mirrors ReactServlet's window-close handling: the callbacks run by windowClosed patch
			// the opener's state and produce SSE events, so the teardown is an interaction like any
			// other.
			try (Interaction interaction = beginInteraction()) {
				windowClosed(windowId);
			}
		}
	}

	/**
	 * Tears the given window down if its client has been gone for longer than
	 * {@link #DISCONNECT_GRACE_MILLIS}.
	 *
	 * <p>
	 * A browser tab killed without an unload report, a closed laptop or a lost network leave a window
	 * whose client never comes back, while its controls keep observing the model: the window's model
	 * scope and subsession keep every later commit in memory. Its {@link SSEUpdateQueue} reports it
	 * from its heartbeat, see {@link SSEUpdateQueue#checkAbandoned(long)}, and the window is torn
	 * down by {@link #windowClosed(String)}, as one {@link Interaction}, like a window whose page was
	 * unloaded and did not come back ({@link #sweepUnloadedWindows(String)}). A client that comes
	 * back later finds its window unknown and reloads the page.
	 * </p>
	 *
	 * <p>
	 * The absence of the client is checked once more within the interaction, so that a client
	 * reconnecting while the teardown waits for it keeps its window.
	 * </p>
	 *
	 * <p>
	 * Called in the subsession of the window, or in a system context if it has none.
	 * </p>
	 *
	 * @param windowId
	 *        The window whose client is gone.
	 * @param now
	 *        The current time in milliseconds.
	 * @return Whether the window is not kept: it was torn down now, or it is unknown.
	 */
	public boolean tearDownIfAbandoned(String windowId, long now) {
		if (_windows.get(windowId) == null) {
			return true;
		}
		try (Interaction interaction = beginInteraction()) {
			WindowEntry entry = _windows.get(windowId);
			if (entry == null) {
				return true;
			}
			long goneSince = entry.getQueue().clientGoneSince(now);
			if (goneSince == 0 || now - goneSince < DISCONNECT_GRACE_MILLIS) {
				return false;
			}
			Logger.info("Window '" + windowId + "' lost its client " + (now - goneSince)
				+ " ms ago; tearing it down.", ReactWindowRegistry.class);
			windowClosed(windowId);
			return true;
		}
	}

	@Override
	public void valueBound(HttpSessionBindingEvent event) {
		// Nothing to do.
	}

	/**
	 * Releases all windows of the ending session: tells their browsers to reload, disposes their
	 * control trees, shuts down their queues and releases their model scopes.
	 *
	 * <p>
	 * Called by the container when the session times out, typically in a thread without any context,
	 * or by the request that ends the session - a logout, an administrator terminating the session of
	 * somebody else. The tree of a window is disposed in the window's own subsession, if the session
	 * still has it, and in a system context otherwise. A context the calling thread already has is
	 * restored afterwards.
	 * </p>
	 *
	 * <p>
	 * The windows are released within an {@link Interaction}. If a request of the session keeps the
	 * trees busy for longer than {@link #SESSION_END_WAIT_MILLIS}, this method returns without having
	 * released the windows, and the thread of that request releases them when its interaction closes.
	 * The trees are therefore never disposed while the request still works on them.
	 * </p>
	 *
	 * <p>
	 * A failure is logged. It keeps neither the remaining resources of the same window nor the other
	 * windows from being released, and it is not reported to the container.
	 * </p>
	 */
	@Override
	public void valueUnbound(HttpSessionBindingEvent event) {
		REGISTRIES_BY_SESSION_ID.remove(_sessionId, this);

		// Before the interaction begins, so that the browsers reload even if a request keeps the
		// trees busy. What an interaction of the calling thread holds back is delivered when the
		// queue is shut down.
		for (WindowEntry entry : _windows.values()) {
			requestReload(entry.getQueue());
		}

		_releasePending.set(true);
		try {
			// The context encloses the interaction, since closing it completes work the disposed
			// controls have left behind.
			ThreadContext.inContextOrSystem(ReactWindowRegistry.class, this::releaseWindowsInInteraction);
		} catch (RuntimeException | Error ex) {
			Logger.error("Failed to release the windows of session '" + _sessionId + "' in an interaction.", ex,
				ReactWindowRegistry.class);
			// Does nothing if the windows were released before the failure.
			releaseWindows();
		}
	}

	/**
	 * {@link #releaseWindows() Releases the windows} within an {@link Interaction}, or leaves that to
	 * the thread that keeps the control trees busy.
	 */
	private void releaseWindowsInInteraction() {
		Interaction interaction = tryBeginInteraction(SESSION_END_WAIT_MILLIS);
		if (interaction == null) {
			// An interrupted thread has not waited: the trees may not be busy at all, and then no
			// other thread would release the windows.
			interaction = tryBeginInteraction(0);
		}
		if (interaction == null) {
			Logger.info("Session '" + _sessionId
				+ "' ended while a request is still being processed; its windows are released when the request completes.",
				ReactWindowRegistry.class);
			return;
		}
		try (Interaction opened = interaction) {
			releaseWindows();
		}
	}

	/**
	 * Releases the windows of the session, if it has ended and they were not released yet.
	 *
	 * <p>
	 * Does not throw, see {@link #releaseWindow(WindowEntry, Runnable)}. The subsessions are not
	 * removed: they go with the session context itself.
	 * </p>
	 */
	private void releaseWindows() {
		if (!_releasePending.getAndSet(false)) {
			return;
		}
		for (WindowEntry entry : _windows.values()) {
			releaseWindow(entry, () -> inSessionEndContext(entry, () -> releaseResources(entry)));
		}
		_windows.clear();
		_singletonKeys.clear();
		_activityListeners.clear();
	}

	/**
	 * Runs the given action in the subsession of the given window, or in a system context if the
	 * ended session no longer has that subsession. The context of the calling thread is restored
	 * afterwards.
	 *
	 * <p>
	 * In contrast to {@link #inWindowContext(String, WindowEntry, Runnable)}, the subsession is not
	 * looked up in the session of the current thread, which has none or a foreign one when a session
	 * ends.
	 * </p>
	 */
	private static void inSessionEndContext(WindowEntry entry, Runnable action) {
		TLSubSessionContext subSession = entry.getSubSession();
		if (subSession == null) {
			ThreadContext.inSystemContext(ReactWindowRegistry.class, action::run);
		} else {
			ThreadContextManager.inContext(subSession, action::run);
		}
	}

	/**
	 * Rebuilds every window of this session from scratch.
	 *
	 * <p>
	 * Called when everything the displayed trees were built from has changed - the personal
	 * configuration was discarded, say. A tree holds what it read from that state in its controls and
	 * writes it out again as the user works, so none of the trees may be rendered again: each window
	 * is {@link WindowEntry#requestRebuild() marked} and told to reload, and the reload builds it
	 * anew from the state as it now is.
	 * </p>
	 *
	 * @implNote The trees are kept until the reload arrives, which is when they are disposed and
	 *           replaced. The caller is a command running inside one of them, and the command's own
	 *           post-processing continues on the tree that triggered it.
	 */
	public void rebuildWindows() {
		for (WindowEntry entry : _windows.values()) {
			entry.requestRebuild();
			requestReload(entry.getQueue());
		}
	}

	/**
	 * Rebuilds the given window of this session from scratch.
	 *
	 * <p>
	 * Called when what the window's tree was built from has changed for this window alone - the user
	 * of the window, after a login in it. The window is {@link WindowEntry#requestRebuild() marked}
	 * and told to reload, as in {@link #rebuildWindows()}; the other windows of the session are left
	 * alone.
	 * </p>
	 *
	 * @param windowName
	 *        The name of the window to rebuild; an unknown name is ignored.
	 */
	public void rebuildWindow(String windowName) {
		WindowEntry entry = _windows.get(windowName);
		if (entry == null) {
			return;
		}
		entry.requestRebuild();
		requestReload(entry.getQueue());
	}

	/**
	 * Displays the windows of the given user with the {@link RegionalSettings regional settings} the
	 * user has now: language, formats of numbers and dates, time zone.
	 *
	 * <p>
	 * A control resolves its labels and formats when it is created, so each window is built anew: it is
	 * {@link WindowEntry#requestRebuildKeepingUnsaved() marked} and told to reload. A window holding
	 * unsaved changes asks about them first and keeps its page and its settings until the user has
	 * decided. A window showing a running job waits, see {@link #holdRebuild(String)}.
	 * </p>
	 *
	 * <p>
	 * A window displayed with these settings already is left alone, and so is one in which another user
	 * is logged in. A window that {@link WindowOptions#isCloseWithOpener() goes with its opener} is left
	 * alone as well: it shows a part of the page of its opener, which decides what becomes of it when
	 * it is built anew. Once the opener is gone, it is a window like any other.
	 * </p>
	 *
	 * <p>
	 * A window that fails to take the settings does not keep the others from taking them. The failure is
	 * thrown at the end, see {@link TeardownScope}.
	 * </p>
	 *
	 * @param session
	 *        The session of this registry.
	 * @param user
	 *        The user whose settings have changed.
	 */
	public void applyRegionalSettings(TLSessionContext session, Person user) {
		RegionalSettings settings = RegionalSettings.of(session, user);
		TeardownScope.run(() -> {
			for (WindowEntry entry : _windows.values()) {
				TeardownScope.run(() -> applyRegionalSettings(session, user, settings, entry));
			}
		});
	}

	private void applyRegionalSettings(TLSessionContext session, Person user, RegionalSettings settings,
			WindowEntry entry) {
		if (openerDisplaying(entry) != null) {
			return;
		}
		TLSubSessionContext subSession = session.getSubSession(entry.getWindowId());
		if (subSession == null || !user.equals(subSession.getPerson())) {
			// A window that has not displayed a page yet takes the settings when it does.
			return;
		}
		entry.requestSettings(subSession, settings, () -> requestReload(entry.getQueue()));
	}

	/**
	 * Keeps the given window from being built anew with other
	 * {@link #applyRegionalSettings(TLSessionContext, Person) regional settings} while it shows work
	 * that would be lost with its page.
	 *
	 * <p>
	 * A window that {@link WindowOptions#isCloseWithOpener() goes with its opener} is closed when its
	 * opener is built anew, so its opener waits as well.
	 * </p>
	 *
	 * @param windowId
	 *        The window showing the work.
	 * @return The hold, to be {@link RebuildHold#release() released} once nothing is lost any more.
	 */
	public RebuildHold holdRebuild(String windowId) {
		return new RebuildHold(windowsSharingPage(windowId));
	}

	/**
	 * Whether the given window will be built anew, or closed by its opener being built anew, once the
	 * work shown no longer needs the page.
	 *
	 * @see #holdRebuild(String)
	 */
	public boolean isRebuildHeld(String windowId) {
		return windowsSharingPage(windowId).stream().anyMatch(WindowEntry::isRebuildHeld);
	}

	/**
	 * The given window, followed by the windows it goes away with.
	 */
	private List<WindowEntry> windowsSharingPage(String windowId) {
		List<WindowEntry> result = new ArrayList<>();
		WindowEntry window = windowId == null ? null : getWindow(windowId);
		while (window != null && !result.contains(window)) {
			result.add(window);
			window = openerDisplaying(window);
		}
		return result;
	}

	/**
	 * The opener whose page the given window shows a part of, <code>null</code> if the window stands
	 * for itself, because it does not {@link WindowOptions#isCloseWithOpener() go with its opener} or
	 * because the opener is gone.
	 */
	private WindowEntry openerDisplaying(WindowEntry window) {
		String opener = window.getOptions().isCloseWithOpener() ? window.getOpenerWindowId() : null;
		return opener == null ? null : getWindow(opener);
	}

	/**
	 * Tells every window of the identified session to reload.
	 *
	 * <p>
	 * Called when a session was logged out. A session ended with
	 * {@link SessionService#terminateSession(String)} is also invalidated, and
	 * {@link #valueUnbound(HttpSessionBindingEvent)} reloads and tears down its windows anyway. A
	 * session only dropped from the session table with
	 * {@link SessionService#invalidateSession(String)} keeps its HTTP session, so without the
	 * reload the browser would keep showing a user who is no longer logged in.
	 * </p>
	 *
	 * @param sessionId
	 *        The ID of the session whose windows are to reload; an unknown ID is ignored.
	 */
	public static void reloadWindowsOfSession(String sessionId) {
		ReactWindowRegistry registry = REGISTRIES_BY_SESSION_ID.get(sessionId);
		if (registry == null) {
			return;
		}
		for (WindowEntry entry : registry._windows.values()) {
			requestReload(entry.getQueue());
		}
	}

	/**
	 * Performs the given action for every window of every live session.
	 *
	 * <p>
	 * May be called from any thread. A window opened or torn down concurrently may or may not be
	 * visited.
	 * </p>
	 *
	 * @param action
	 *        The action to perform for each window.
	 */
	public static void forEachWindow(Consumer<? super WindowEntry> action) {
		for (ReactWindowRegistry registry : REGISTRIES_BY_SESSION_ID.values()) {
			registry._windows.values().forEach(action);
		}
	}

	/**
	 * The sub-sessions displayed by the browser windows of all live sessions.
	 *
	 * <p>
	 * May be called from any thread, see {@link #forEachWindow(Consumer)}. A caller looking for the
	 * windows of a certain user filters the result by {@link TLSubSessionContext#getPerson()}.
	 * </p>
	 *
	 * @return A snapshot, one entry per window that displays a sub-session, see
	 *         {@link WindowEntry#getSubSession()}.
	 */
	public static List<TLSubSessionContext> windowSubSessions() {
		List<TLSubSessionContext> result = new ArrayList<>();
		forEachWindow(entry -> {
			TLSubSessionContext subSession = entry.getSubSession();
			if (subSession != null) {
				result.add(subSession);
			}
		});
		return result;
	}

	/**
	 * The registry holding the browser window that displays the given sub-session, or {@code null}
	 * if no live window displays it.
	 *
	 * <p>
	 * May be called from any thread. A sub-session derived from the one of a window, as background
	 * work for that window runs in, names the window through its {@link #windowSubSession(TLSubSessionContext)
	 * origin}.
	 * </p>
	 *
	 * @see #windowDisplaying(TLSubSessionContext)
	 */
	public static ReactWindowRegistry registryDisplaying(TLSubSessionContext subSession) {
		if (subSession == null) {
			return null;
		}
		for (ReactWindowRegistry registry : REGISTRIES_BY_SESSION_ID.values()) {
			if (registry.windowDisplaying(subSession) != null) {
				return registry;
			}
		}
		return null;
	}

	/**
	 * The {@link SSEUpdateQueue} of the browser window that displays the given sub-session.
	 *
	 * <p>
	 * The way to the display of the window a request or a script works for, e.g. to ask what the
	 * window shows (see {@link SSEUpdateQueue#displayedValue(String)}): a command of a window is
	 * executed in the sub-session of that window.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the current work, a window's sub-session itself or one derived from
	 *        it, see {@link #windowSubSession(TLSubSessionContext)}. May be {@code null}.
	 * @return The queue, {@code null} if no window displays the sub-session.
	 *
	 * @see #registryDisplaying(TLSubSessionContext)
	 */
	public static SSEUpdateQueue queueDisplaying(TLSubSessionContext subSession) {
		ReactWindowRegistry registry = registryDisplaying(subSession);
		if (registry == null) {
			return null;
		}
		String windowName = registry.windowDisplaying(subSession);
		return windowName == null ? null : registry.getQueue(windowName);
	}

	/**
	 * The name of the window of this registry that displays the given sub-session, or {@code null}
	 * if none does.
	 *
	 * <p>
	 * A sub-session derived from the one of a window, as background work for that window runs in,
	 * names the window through its {@link #windowSubSession(TLSubSessionContext) origin}.
	 * </p>
	 *
	 * @see WindowEntry#getSubSession()
	 */
	public String windowDisplaying(TLSubSessionContext subSession) {
		if (subSession == null) {
			return null;
		}
		TLSubSessionContext windowSubSession = windowSubSession(subSession);
		for (WindowEntry entry : _windows.values()) {
			if (entry.getSubSession() == windowSubSession) {
				return entry.getWindowId();
			}
		}
		return null;
	}

	/**
	 * The sub-session a window displays, given the sub-session of work done for that window.
	 *
	 * <p>
	 * Background work for a window runs in a sub-session of its own, derived from the window's one by
	 * {@link ThreadContextManager#inDerivedContext(SubSessionContext, InContext)}. The window is
	 * identified by the {@link SubSessionContext#getOrigin() origin} of that sub-session.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the current work, a window's sub-session itself, or one derived from
	 *        it. Must not be {@code null}.
	 * @return The sub-session the given one was derived from, or the given one itself.
	 */
	public static TLSubSessionContext windowSubSession(TLSubSessionContext subSession) {
		if (subSession.getOrigin() instanceof TLSubSessionContext origin) {
			return origin;
		}
		return subSession;
	}

	/**
	 * Tells the browser of the given window to reload, so that it does not keep displaying a page the
	 * server no longer stands behind.
	 *
	 * <p>
	 * A page becomes obsolete without the browser doing anything. Its session ends because an
	 * administrator terminates it, the maintenance mode logs out everybody who may not stay, or its
	 * account is deleted: the page would then still show the previous user and their content, while
	 * its first interaction would only be answered as stale. Or what the displayed tree was built
	 * from is discarded, as in {@link #rebuildWindows()}.
	 * Reloading brings the browser back with a page that shows the state as it now is.
	 * </p>
	 *
	 * @implNote A caller that also shuts the queue down enqueues first: within an interaction the
	 *           event is held back, and {@link SSEUpdateQueue#shutdown()} delivers it before it closes
	 *           the connection. A window whose browser is already gone simply has no connection to
	 *           write to.
	 */
	private static void requestReload(SSEUpdateQueue queue) {
		try {
			queue.enqueue(PageNavigationEvent.create());
		} catch (RuntimeException ex) {
			// A window that cannot be reached must not keep the remaining ones from being told.
			Logger.error("Failed to request a reload of a window.", ex,
				ReactWindowRegistry.class);
		}
	}

	/**
	 * If the given options specify a singleton key and a window with that key is already open,
	 * sends a {@link WindowFocusEvent} to the opener and returns the existing window ID.
	 *
	 * <p>
	 * A window whose opener is another window that displays no page cannot be focused, since only the
	 * opener holds the handle to it. It is not reused.
	 * </p>
	 *
	 * @return The existing window ID if focused, or {@code null} if no singleton match was found.
	 */
	private String focusSingletonIfOpen(ReactContext openerContext, WindowOptions options) {
		String singletonKey = options.getSingletonKey();
		if (singletonKey != null) {
			String existingWindowId = _singletonKeys.get(singletonKey);
			if (existingWindowId != null && isOpenerDisplayed(existingWindowId, openerContext.getWindowName())
				&& focusWindow(existingWindowId)) {
				return existingWindowId;
			}
		}
		return null;
	}

	/**
	 * Whether the opener of the given window displays a page that can focus the window.
	 *
	 * @param requestingWindow
	 *        The window the current request comes from, which displays a page.
	 */
	private boolean isOpenerDisplayed(String windowId, String requestingWindow) {
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return false;
		}
		String openerWindowId = entry.getOpenerWindowId();
		if (openerWindowId == null || openerWindowId.equals(requestingWindow)) {
			return true;
		}
		WindowEntry opener = _windows.get(openerWindowId);
		return opener != null && opener.getUnloadedAt() == 0;
	}

	/**
	 * Shows a new title in the given window, e.g. because its content changed its title.
	 *
	 * <p>
	 * The title is kept in the {@link WindowEntry#getOptions() options} of the window, so that the
	 * window shows it also after a reload.
	 * </p>
	 *
	 * @param windowId
	 *        The window to show the title in.
	 * @param title
	 *        The new title.
	 */
	public void setWindowTitle(String windowId, String title) {
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return;
		}
		entry.getOptions().setTitle(title);
		SSEUpdateQueue queue = getQueue(windowId);
		if (queue != null) {
			queue.enqueue(WindowTitleEvent.create()
				.setTargetWindowId(windowId)
				.setTitle(title));
		}
	}

	/**
	 * Brings the given window to the front of the user's desktop.
	 *
	 * <p>
	 * A window is focused through its opener, which holds the handle to it, so the request is sent to
	 * the opener's update queue. If the user has closed the window and the server does not know yet,
	 * the opener opens it again, see {@link #windowReopened(String)}.
	 * </p>
	 *
	 * @param windowId
	 *        The window to bring to the front.
	 * @return Whether the request was sent. {@code false} if the window is unknown or its opener is
	 *         gone, in which case there is nothing to focus.
	 */
	public boolean focusWindow(String windowId) {
		WindowEntry entry = _windows.get(windowId);
		if (entry == null) {
			return false;
		}
		SSEUpdateQueue openerQueue = getQueue(entry.getOpenerWindowId());
		if (openerQueue == null) {
			return false;
		}
		WindowOptions options = entry.getOptions();
		openerQueue.enqueue(WindowFocusEvent.create()
			.setTargetWindowId(entry.getOpenerWindowId())
			.setWindowId(windowId)
			.setFocusCount(entry.nextFocus())
			.setWidth(options.getWidth())
			.setHeight(options.getHeight())
			.setResizable(options.isResizable()));
		return true;
	}

	private void registerSingletonKey(WindowOptions options, String windowId) {
		String singletonKey = options.getSingletonKey();
		if (singletonKey != null) {
			_singletonKeys.put(singletonKey, windowId);
		}
	}

	private String generateWindowId() {
		return WindowName.create();
	}
}
