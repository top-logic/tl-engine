/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.Supplier;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpSession;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.VisibleTree;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.MessageDialogControl;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.protocol.CopyTextEvent;
import com.top_logic.layout.react.protocol.DownloadEvent;
import com.top_logic.layout.react.protocol.OpenUrlEvent;
import com.top_logic.layout.react.protocol.ShowShortcutsEvent;
import com.top_logic.layout.react.protocol.PageNavigationEvent;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.protocol.StateEvent;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.routing.RoutingParticipant;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.Resources;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Queue for delivering SSE events to a connected React client in a single browser window.
 *
 * <p>
 * Each browser window has one {@link SSEUpdateQueue} managed by the
 * {@link com.top_logic.layout.react.window.ReactWindowRegistry}. A single SSE connection
 * registers with the queue and receives events as they are enqueued.
 * </p>
 *
 * <p>
 * A periodic heartbeat is sent to the connection to keep it alive and to detect dead connections
 * early. Without the heartbeat, intermediaries (proxies, load balancers) may silently drop idle
 * connections, leaving half-open connections that neither the server nor the client can detect.
 * </p>
 *
 * <p>
 * <b>Polling where the stream does not arrive.</b> A corporate proxy that inspects content
 * (Zscaler, Netskope and others) may hold a {@code text/event-stream} response back until it ends,
 * forward it only in large blocks, or refuse it. Every event a window receives arrives on this
 * queue - each command's result, the login dialog, a navigation - so behind such a proxy the page
 * does not react at all. The queue therefore numbers every event it writes, sends the number as
 * the event's {@code id}, and keeps what it wrote until the client has read it (at most
 * {@link #MAX_RETAINED_CHARS} characters, since the last {@link #setConnection(AsyncContext)
 * connection} or {@link #beginPage() page}). A client whose stream brings nothing
 * changes to {@link #poll(AsyncContext, long, boolean) polling} and continues after the last number
 * it saw. Its first poll asks for the full state of the controls, because the state the connection
 * sent may not have arrived either; the events written since the connection that address no
 * displayed control - a reload, a frame of a listener that is not a control - follow it. A poll
 * never continues after a gap: it reads every event after the number it sends, or - where the
 * queue no longer holds one of them, because it exceeded the retained characters or was written
 * before a later connection or page - the full state. A poll waits up to {@link #POLL_HOLD_MILLIS}
 * for an event, so an event is delivered as soon as it exists, and every poll ends before a
 * proxy's idle timeout.
 * </p>
 *
 * <p>
 * <b>A stream that reconnects.</b> A new stream sends the full state of the displayed controls,
 * then - if it names the last event its client received, see
 * {@link #setConnection(AsyncContext, long)} - the events written after it that address no
 * displayed control, with their numbers, and then a heartbeat numbered with the last event the
 * queue has written. Only then do further events follow. So an event the full state does not
 * contain - a navigation, a script - is not lost with the stream it was written to, and a client
 * that received it does not get it again. Events the queue no longer holds are not replayed; a poll
 * after them reads the full state, as above. The numbers of a {@link #beginPage() page} start above
 * those of the page before it, so that the stream of a previous page replays nothing of the page
 * displayed now.
 * </p>
 *
 * <p>
 * <b>A client that went away.</b> The heartbeat keeps running while the queue has no client, see
 * {@link #clientGoneSince(long)}. A browser tab killed without an unload report, a closed laptop, a
 * lost network leave such a queue behind. The heartbeat reports it to its
 * {@link ReactWindowRegistry}, which tears the window down once the client has been gone for
 * {@link ReactWindowRegistry#DISCONNECT_GRACE_MILLIS}, see {@link #checkAbandoned(long)}.
 * </p>
 *
 * <p>
 * <b>Commits of other threads.</b> A commit that reaches the model listeners of the window is
 * delivered to its client without a request of the window, see {@link #requestModelSync(long)}.
 * </p>
 */
public class SSEUpdateQueue {

	private static final String SESSION_ATTRIBUTE_KEY = "tl.react.sseQueue";

	/**
	 * Heartbeat message sent as a regular SSE data event so the client can track connection
	 * liveness.
	 */
	private static final String HEARTBEAT_MESSAGE = "data: [\"Heartbeat\",{}]\n\n";

	/** The field of an SSE message that carries the number of the event, see {@link #flush()}. */
	private static final String ID_FIELD = "id: ";

	/**
	 * Interval between heartbeat messages in seconds.
	 *
	 * <p>
	 * Below the 30 seconds after which many proxies close a connection without traffic.
	 * </p>
	 */
	private static final long HEARTBEAT_INTERVAL_SECONDS = 15;

	/** How long a poll waits for an event before it answers with none. */
	public static final long POLL_HOLD_MILLIS = 10_000;

	/**
	 * How long the queue keeps serving a polling client after its last poll: one that polls asks
	 * again at once, so a longer silence means the page is gone.
	 */
	public static final long POLL_ORPHAN_MILLIS = 60_000;

	/** How much the queue keeps of what it wrote, in characters of serialized events. */
	static final int MAX_RETAINED_CHARS = 1_000_000;

	private static final SecureRandom RANDOM = new SecureRandom();

	/** The queues by the token their polls carry instead of the session cookie. */
	private static final Map<String, SSEUpdateQueue> QUEUES_BY_POLL_TOKEN = new ConcurrentHashMap<>();

	/** Ends a poll that found no event within {@link #POLL_HOLD_MILLIS}. */
	private static final ScheduledExecutorService POLL_TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread thread = new Thread(r, "SSE-Poll-Timer");
		thread.setDaemon(true);
		return thread;
	});

	/** An event as it was written, with its number. */
	private record Written(long seq, SSEEvent event, String json) {
		// Pure data.
	}

	/** A poll held open until an event arrives or its time is up. */
	private record WaitingPoll(AsyncContext context, long after, ScheduledFuture<?> timeout) {
		// Pure data.
	}

	/** What the queue wrote since the last connection or rendering, oldest first. Guarded by {@code this}. */
	private final Deque<Written> _written = new ArrayDeque<>();

	/** The characters {@link #_written} holds. Guarded by {@code this}. */
	private int _writtenChars;

	/** The number of the last event written. Guarded by {@code this}. */
	private long _lastSeq;

	/**
	 * The highest number of an event the client can no longer read as an event: it was dropped
	 * from {@link #_written} before a poll read it, or it was written before the
	 * {@link #forgetWritten() last forgetting}. A poll after an older number is answered with the
	 * full state. Guarded by {@code this}.
	 */
	private long _unreadableUpTo;

	/**
	 * The number the current {@link #beginPage() page} starts from: the events of earlier pages have
	 * lower numbers. Guarded by {@code this}.
	 */
	private long _pageStart;

	/**
	 * Whether the client polls instead of reading a stream. Written while holding {@code this},
	 * volatile for {@link #hasClient(long)}.
	 */
	private volatile boolean _polling;

	/**
	 * When the client last polled. Written while holding {@code this}, volatile for
	 * {@link #hasClient(long)}.
	 */
	private volatile long _lastPoll;

	/**
	 * When the event stream of a client that does not poll was lost, {@code 0} while it is
	 * connected or if the queue never had a stream. Guarded by {@code this}.
	 *
	 * @see #clientGoneSince(long)
	 */
	private long _streamLostAt;

	/**
	 * The poll waiting for the next event, {@code null} if none. Written while holding
	 * {@code this}, volatile for {@link #hasClient(long)}.
	 */
	private volatile WaitingPoll _waitingPoll;

	/** The token polls carry instead of the session cookie, created with the first poll. */
	private volatile String _pollToken;

	private final ConcurrentLinkedQueue<SSEEvent> _pendingEvents = new ConcurrentLinkedQueue<>();

	/**
	 * The patches in {@link #_pendingEvents} that later patches of their control are merged into, by
	 * the control's id. A patch leaves this map when it is written, see {@link #enqueue(SSEEvent)},
	 * and when the full state of its control is written into another event, see
	 * {@link #fullStateWritten(String)}.
	 * Guarded by {@link #_mergeLock}.
	 */
	private final Map<String, MergedPatch> _mergedPatches = new HashMap<>();

	/**
	 * The patches handed to {@link #enqueueSeparately(PatchEvent)} on their way through
	 * {@link #enqueue(SSEEvent)}, which adds them to the {@link #_pendingEvents} without merging.
	 * Guarded by {@link #_mergeLock}.
	 */
	private final Set<PatchEvent> _separatePatches = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * What the state updates in {@link #_pendingEvents} hold, by their event.
	 * Guarded by {@link #_mergeLock}.
	 */
	private final Map<SSEEvent, StateUpdate> _updates = new IdentityHashMap<>();

	/**
	 * The updates on their way through {@link #enqueue(SSEEvent)}, which adds them to the
	 * {@link #_updates}. Guarded by {@link #_mergeLock}.
	 */
	private final Map<SSEEvent, StateUpdate> _writtenUpdates = new IdentityHashMap<>();

	/**
	 * Guards {@link #_mergedPatches}, {@link #_updates} and the patches they hold: a patch is not
	 * merged into while it is written. A lock of its own, so that enqueuing does not wait for a
	 * connection being written to. Taken after {@code this}, never the other way round.
	 */
	private final Object _mergeLock = new Object();

	/**
	 * The state update the calling thread is writing, none while it writes none.
	 *
	 * @see #enqueuePatch(ReactControl, Map, boolean)
	 */
	private final ThreadLocal<EventWriter> _writer = new ThreadLocal<>();

	private final Map<String, ReactCommandTarget> _controls = new ConcurrentHashMap<>();

	/**
	 * The open file requests, the oldest first. Each of them is one of the {@link #_controls}. Guarded
	 * by itself.
	 */
	private final Deque<FileRequest> _fileRequests = new ArrayDeque<>();

	/**
	 * The link types of a link opening a page outside the application in a window of its own: the
	 * page gets no access to the application's window, and learns nothing of its address.
	 */
	private static final String NEW_WINDOW_REL = "noopener noreferrer";

	/**
	 * How long a delivered file waits for the client to fetch it, in milliseconds.
	 *
	 * <p>
	 * A client that does not fetch it - the browser refused a further download, the event was lost
	 * with the connection, the page was reloaded - never will, so its file is given up afterwards.
	 * </p>
	 */
	public static final long DOWNLOAD_TIMEOUT = 5 * 60 * 1000;

	/**
	 * The number of delivered files a window keeps waiting for the client at most; delivering one
	 * more gives up the oldest.
	 */
	public static final int MAX_PENDING_DOWNLOADS = 10;

	/**
	 * How long a {@link #copyText(String, boolean) text to copy} is kept for the report of the
	 * client, in milliseconds.
	 */
	public static final long COPY_TIMEOUT = 5 * 60 * 1000;

	/**
	 * How many {@link #copyText(String, boolean) texts to copy} are kept for the report of the
	 * client at most, the oldest one is given up first.
	 */
	public static final int MAX_PENDING_COPIES = 10;

	/**
	 * The maximum number of open {@link FileRequest}s of a window.
	 */
	public static final int MAX_FILE_REQUESTS = 10;

	/** The number of rows of the field showing a text the browser refused to copy. */
	private static final int REFUSED_TEXT_ROWS = 10;

	/**
	 * The files handed to the user of this window that the client has not fetched yet, by the key
	 * it fetches them under, oldest first.
	 *
	 * @see #deliverDownload(BinaryData, Runnable)
	 */
	private final PendingItems<PendingDownload> _downloads =
		new PendingItems<>(MAX_PENDING_DOWNLOADS, DOWNLOAD_TIMEOUT, PendingDownload::discard);

	/**
	 * The texts sent to the client to copy, until it reports whether it did, see
	 * {@link #copyText(String, boolean)}.
	 */
	private final PendingItems<String> _copies = new PendingItems<>(MAX_PENDING_COPIES, COPY_TIMEOUT, text -> {
		// Nothing to release.
	});

	private final AtomicInteger _nextId = new AtomicInteger(1);

	private volatile SSEConnection _connection;

	private volatile boolean _shutdown;

	private volatile ScheduledFuture<?> _heartbeatTask;

	/**
	 * Guards the state of the model synchronization, see {@link #requestModelSync(long)}.
	 *
	 * <p>
	 * A lock of its own, so that a committing thread requesting a synchronization never waits for a
	 * {@link #flush()} writing to a slow client.
	 * </p>
	 */
	private final Object _syncLock = new Object();

	/** The scheduled model synchronization that has not started yet, or {@code null}. */
	private ScheduledFuture<?> _syncTask;

	/** Whether a model synchronization is running. */
	private boolean _syncRunning;

	/** Whether the running model synchronization is to be followed by another one. */
	private boolean _syncAgain;

	/** When the last model synchronization started, in milliseconds. */
	private long _lastSyncStart;

	/** The interval of the last {@link #requestModelSync(long) request}, in milliseconds. */
	private long _syncInterval;

	private volatile String _windowName;

	private volatile ReactControl _rootControl;

	private volatile TLSessionContext _sessionContext;

	private volatile ReactWindowRegistry _windowRegistry;

	private DialogManager _dialogManager;

	private DialogHandle _pendingQuestion;

	private RouteManager _routeManager;

	/**
	 * The {@link #registerControl(ReactCommandTarget) displayed} controls whose content lies outside
	 * the page, see {@link ReactControl#isContentOutsidePage()}.
	 */
	private final Set<ReactControl> _outsidePageRoots = ConcurrentHashMap.newKeySet();

	private final ScriptRecorder _recorder = new ScriptRecorder();

	/** See {@link #addDisplayListener(Runnable)}. */
	private final List<Runnable> _displayListeners = new CopyOnWriteArrayList<>();

	/**
	 * Retrieves or creates the {@link SSEUpdateQueue} for the given session.
	 *
	 * <p>
	 * Synchronizes on the session to prevent a race where two concurrent requests both see
	 * {@code null}, create independent queues, and the second {@code setAttribute} triggers
	 * {@code valueUnbound} on the first — clearing its registered controls.
	 * </p>
	 */
	public static SSEUpdateQueue forSession(HttpSession session) {
		SSEUpdateQueue queue = (SSEUpdateQueue) session.getAttribute(SESSION_ATTRIBUTE_KEY);
		if (queue == null) {
			synchronized (session) {
				queue = (SSEUpdateQueue) session.getAttribute(SESSION_ATTRIBUTE_KEY);
				if (queue == null) {
					queue = new SSEUpdateQueue();
					session.setAttribute(SESSION_ATTRIBUTE_KEY, queue);
				}
			}
		}
		return queue;
	}

	/**
	 * Allocates a unique control ID within this session.
	 *
	 * <p>
	 * IDs are prefixed with "v" to distinguish them from old-world control IDs.
	 * </p>
	 */
	public String allocateId() {
		return "v" + _nextId.getAndIncrement();
	}

	/**
	 * The {@link DialogManager} for the current session, or {@code null} if none is installed or the
	 * queue is {@link #shutdown() shut down}.
	 */
	public DialogManager getDialogManager() {
		return _dialogManager;
	}

	/**
	 * Sets the {@link DialogManager} for the current session.
	 *
	 * @param dialogManager
	 *        The dialog manager to install.
	 */
	public void setDialogManager(DialogManager dialogManager) {
		_dialogManager = dialogManager;
		_pendingQuestion = null;
	}

	/**
	 * The question about unsaved changes that a refused move of the browser asked last, or
	 * {@code null} if none was asked in the current {@link #getDialogManager() dialog manager}.
	 *
	 * <p>
	 * The question may have been answered already: closing it once more has no effect.
	 * </p>
	 */
	public DialogHandle getPendingQuestion() {
		return _pendingQuestion;
	}

	/**
	 * @see #getPendingQuestion()
	 */
	public void setPendingQuestion(DialogHandle question) {
		_pendingQuestion = question;
	}

	/**
	 * The {@link RouteManager} for the current window, or {@code null} if none is installed or the
	 * queue is {@link #shutdown() shut down}.
	 */
	public RouteManager getRouteManager() {
		return _routeManager;
	}

	/**
	 * Sets the {@link RouteManager} for the current window.
	 *
	 * @param routeManager
	 *        The route manager to install.
	 */
	public void setRouteManager(RouteManager routeManager) {
		_routeManager = routeManager;
		if (routeManager != null) {
			routeManager.setDisplayedParticipants(this::displayedParticipants);
			routeManager.setTitlingParticipants(this::titlingParticipants);
			routeManager.setContentCreator(this::createDisplayedContent);
			routeManager.setOutsidePage(this::isOutsidePage);
		}
	}

	/**
	 * The {@link RoutingParticipant}s the displayed control tree contains, in display order.
	 *
	 * <p>
	 * The walk follows the {@link ReactControl#visibleChildren() visible children}, so a control that
	 * is rendered but hidden - a covered frame of a tile stack - contributes nothing. Neither does
	 * the content of a participant showing an item without a route (see
	 * {@link RoutingParticipant#routesContent()}): that part of the display has no URL. Nor does the
	 * content of a control showing it outside the page - the dialogs of a dialog manager (see
	 * {@link ReactControl#isContentOutsidePage()}).
	 * </p>
	 *
	 * @see RouteManager#setDisplayedParticipants(java.util.function.Supplier)
	 */
	private List<RoutingParticipant> displayedParticipants() {
		return collectParticipants(false);
	}

	/**
	 * The {@link #displayedParticipants() displayed participants} that title the page, in display
	 * order.
	 *
	 * <p>
	 * The content of a participant that keeps it out of the title (see
	 * {@link RoutingParticipant#titlesContent()}) contributes none of its participants.
	 * </p>
	 *
	 * @see RouteManager#setTitlingParticipants(java.util.function.Supplier)
	 */
	private List<RoutingParticipant> titlingParticipants() {
		return collectParticipants(true);
	}

	/**
	 * Collects the participants of the {@link VisibleTree visible tree} and, where they let it, of
	 * the content they display.
	 *
	 * <p>
	 * The participants of a control - the control itself and those
	 * {@link ReactControl#addRouteParticipant(RoutingParticipant) anchored} at it - stand at the
	 * level of the control: what they display is the content of the control, its
	 * {@link ReactControl#visibleChildren() visible children}. A tile stack anchors the participant
	 * of its drill-down path, a view the participants of its bindings, and the frames of the stack
	 * respectively the elements of the view lie inside them.
	 * </p>
	 *
	 * @param titling
	 *        Whether to stop as well at a participant that keeps its content out of the title of the
	 *        page.
	 */
	private List<RoutingParticipant> collectParticipants(boolean titling) {
		List<RoutingParticipant> result = new ArrayList<>();
		ReactControl root = _rootControl;
		if (root != null) {
			VisibleTree.walk(root, control -> {
				boolean descend = true;
				if (control instanceof RoutingParticipant participant) {
					result.add(participant);
					descend = includesContent(participant, titling);
				}
				for (RoutingParticipant participant : control.routeParticipants()) {
					result.add(participant);
					descend &= includesContent(participant, titling);
				}
				return descend && !control.isContentOutsidePage();
			});
		}
		return result;
	}

	/**
	 * Creates the content the first displayed control in front of the given participant creates
	 * lazily and has not created yet.
	 *
	 * <p>
	 * The walk visits what {@link #displayedParticipants()} visits. It ends with the first content
	 * created, because that changes the tree walked.
	 * </p>
	 *
	 * @param end
	 *        The participant to stop at, {@code null} to visit the whole display.
	 * @return Whether the display has changed.
	 *
	 * @see RouteManager#setContentCreator(Predicate)
	 */
	private boolean createDisplayedContent(RoutingParticipant end) {
		ReactControl root = _rootControl;
		if (root == null || !root.isAttached()) {
			return false;
		}
		ContentCreation creation = new ContentCreation(end);
		VisibleTree.walk(root, creation);
		return creation._created;
	}

	/** The walk of {@link SSEUpdateQueue#createDisplayedContent(RoutingParticipant)}. */
	private static final class ContentCreation implements VisibleTree.Visitor {

		private final RoutingParticipant _end;

		private boolean _finished;

		boolean _created;

		ContentCreation(RoutingParticipant end) {
			_end = end;
		}

		@Override
		public boolean enter(ReactControl control) {
			if (_finished) {
				return false;
			}
			if (!control.isAttached() && !control.isDisposed()) {
				// Displayed, but attached only when it is written: what it contributes is needed now.
				control.attach();
				return created();
			}
			boolean descend = !control.isContentOutsidePage();
			if (control instanceof RoutingParticipant participant) {
				descend &= includesContent(participant, false);
				_finished |= participant == _end;
			}
			for (RoutingParticipant participant : control.routeParticipants()) {
				descend &= includesContent(participant, false);
				_finished |= participant == _end;
			}
			if (_finished || !descend) {
				return false;
			}
			return control.createDisplayedContent() ? created() : true;
		}

		private boolean created() {
			_created = true;
			_finished = true;
			return false;
		}
	}

	/**
	 * The value {@link ReactControl#anchorValue(String, Object) anchored} under the given key that
	 * describes what this window displays, e.g. the help page of the view the user sees.
	 *
	 * @param key
	 *        The key the value is anchored under.
	 * @return The value, {@code null} if no displayed control anchors one under the key or the
	 *         window displays no tree.
	 *
	 * @see VisibleTree#lookup(ReactControl, String)
	 */
	public Object displayedValue(String key) {
		ReactControl root = _rootControl;
		return root == null ? null : VisibleTree.lookup(root, key);
	}

	/**
	 * Whether the given participant is displayed in content that lies outside the page - see
	 * {@link ReactControl#isContentOutsidePage()}.
	 *
	 * <p>
	 * Searched below the displayed controls whose content lies outside the page only, so that
	 * answering costs nothing while no dialog is open.
	 * </p>
	 *
	 * @see RouteManager#setOutsidePage(java.util.function.Predicate)
	 */
	private boolean isOutsidePage(RoutingParticipant participant) {
		for (ReactControl root : _outsidePageRoots) {
			for (ReactControl child : root.displayedChildren()) {
				if (contains(child, participant)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether the given control or its content is the given participant or anchors it.
	 */
	private static boolean contains(ReactControl control, RoutingParticipant participant) {
		if (control == participant || control.routeParticipants().contains(participant)) {
			return true;
		}
		for (ReactControl child : control.displayedChildren()) {
			if (contains(child, participant)) {
				return true;
			}
		}
		return false;
	}

	private static boolean includesContent(RoutingParticipant participant, boolean titling) {
		return participant.routesContent() && (!titling || participant.titlesContent());
	}

	/**
	 * Registers a {@link ReactCommandTarget} so that it can be looked up by ID for command dispatch.
	 *
	 * <p>
	 * A {@link ReactControl} is registered exactly while it is {@link ReactControl#isAttached()
	 * attached}: {@link ReactControl#attach()} registers it and {@link ReactControl#detach()}
	 * unregisters it. The queue therefore holds the controls the window displays, and no control that
	 * left the display is kept alive by it.
	 * </p>
	 */
	public void registerControl(ReactCommandTarget control) {
		_controls.put(control.getID(), control);
		if (control instanceof ReactControl reactControl && reactControl.isContentOutsidePage()) {
			_outsidePageRoots.add(reactControl);
		}
	}

	/**
	 * Unregisters a previously registered control.
	 *
	 * @see #registerControl(ReactCommandTarget)
	 */
	public void unregisterControl(ReactCommandTarget control) {
		_controls.remove(control.getID(), control);
		_outsidePageRoots.remove(control);
	}

	/**
	 * Whether any control is registered with this queue.
	 *
	 * <p>
	 * Rendering a page attaches its root control, which stays registered as long as the page is
	 * displayed. A queue without any controls therefore belongs to a window that displays no page:
	 * its page was unloaded and the window waits for it to come back, or its page was never
	 * rendered. Commands arriving for such a window target a control tree the window does not
	 * display.
	 * </p>
	 */
	public boolean hasControls() {
		synchronized (_fileRequests) {
			// An open file request is addressed like a control, but displays nothing.
			return _controls.size() > _fileRequests.size();
		}
	}

	/**
	 * Makes the given request addressable by the files uploaded for it.
	 *
	 * <p>
	 * A client that neither uploads files nor cancels its request leaves it open; therefore only the
	 * {@link #MAX_FILE_REQUESTS} most recent requests are kept.
	 * </p>
	 *
	 * @see #closeFileRequest(FileRequest)
	 */
	public void openFileRequest(FileRequest request) {
		synchronized (_fileRequests) {
			while (_fileRequests.size() >= MAX_FILE_REQUESTS) {
				unregisterControl(_fileRequests.removeFirst());
			}
			_fileRequests.addLast(request);
			registerControl(request);
		}
	}

	/**
	 * Ends the given request, see {@link #openFileRequest(FileRequest)}.
	 */
	public void closeFileRequest(FileRequest request) {
		synchronized (_fileRequests) {
			_fileRequests.remove(request);
			unregisterControl(request);
		}
	}

	/**
	 * The most recently opened request that is still open.
	 *
	 * @param opener
	 *        The {@link FileRequest#getOpener() opener} of the request, <code>null</code> for the
	 *        request of any opener.
	 * @return <code>null</code> if there is no such request.
	 */
	public FileRequest getFileRequest(String opener) {
		synchronized (_fileRequests) {
			for (Iterator<FileRequest> requests = _fileRequests.descendingIterator(); requests.hasNext();) {
				FileRequest request = requests.next();
				if (opener == null || opener.equals(request.getOpener())) {
					return request;
				}
			}
			return null;
		}
	}

	/** Ends all open file requests: the page whose user was asked for the files is gone. */
	private void closeFileRequests() {
		synchronized (_fileRequests) {
			_fileRequests.forEach(this::unregisterControl);
			_fileRequests.clear();
		}
	}

	/**
	 * Looks up a previously registered control by its ID.
	 *
	 * <p>
	 * Only {@link #registerControl(ReactCommandTarget) registered}, i.e. displayed, controls are
	 * found. A request that was sent for a control before the client unmounted it may arrive after
	 * the server has detached it; missing such a control is expected and therefore logged at debug
	 * level only.
	 * </p>
	 *
	 * @return The control, or {@code null} if not found.
	 */
	public ReactCommandTarget getControl(String controlId) {
		ReactCommandTarget control = _controls.get(controlId);
		if (control == null) {
			Logger.debug("Control '" + controlId + "' is not displayed in window '" + _windowName
				+ "' (queue@" + System.identityHashCode(this) + ", " + _controls.size()
				+ " controls registered).", SSEUpdateQueue.class);
		}
		return control;
	}

	/**
	 * Records the authoritative root control of this window's displayed tree.
	 *
	 * <p>
	 * Set when the window's page is rendered. This is the single root the headless interface projects
	 * from, following the displayed tree in display order.
	 * </p>
	 *
	 * @param rootControl
	 *        The window's root control.
	 */
	public void setRootControl(ReactControl rootControl) {
		_rootControl = rootControl;
	}

	/**
	 * Records the window name this queue serves, so diagnostics can identify the window.
	 *
	 * @param windowName
	 *        The window name.
	 */
	public void setWindowName(String windowName) {
		_windowName = windowName;
	}

	/**
	 * The authoritative root control of this window's displayed tree, or {@code null} if not set or
	 * the queue is {@link #shutdown() shut down}.
	 *
	 * @see #setRootControl(ReactControl)
	 */
	public ReactControl getRootControl() {
		return _rootControl;
	}

	/**
	 * The per-window {@link ScriptRecorder} that captures dispatched commands as replayable steps.
	 */
	public ScriptRecorder getRecorder() {
		return _recorder;
	}

	/**
	 * Hands the given file to the user of this window as a download.
	 *
	 * @see #deliverDownload(BinaryData, Runnable)
	 */
	public String deliverDownload(BinaryData data) {
		return deliverDownload(data, null);
	}

	/**
	 * Hands the given file to the user of this window as a download.
	 *
	 * <p>
	 * The file is kept until the client fetches it - once - from the {@code react-api/download}
	 * endpoint, which a {@link DownloadEvent} tells the client to do. A command that produces a
	 * file for the user, an export say, delivers it this way; the browser saves it under its
	 * {@link BinaryData#getName() name}. A file the client does not fetch within
	 * {@link #DOWNLOAD_TIMEOUT} is given up, and so is the oldest one when more than
	 * {@link #MAX_PENDING_DOWNLOADS} are waiting.
	 * </p>
	 *
	 * @param data
	 *        The file to deliver.
	 * @param discard
	 *        What releases the file - the deletion of a temporary file, say - once it is sent or
	 *        given up; {@code null} for a file nothing has to be released for.
	 * @return The key the client fetches the file under, see {@link #takeDownload(String)}.
	 */
	public String deliverDownload(BinaryData data, Runnable discard) {
		String key = _downloads.add(new PendingDownload(data, discard));
		String windowName = _windowName == null ? "" : _windowName;
		enqueue(DownloadEvent.create()
			.setUrl("react-api/download?windowName=" + URLEncoder.encode(windowName, StandardCharsets.UTF_8)
				+ "&key=" + key)
			.setFileName(data.getName()));
		return key;
	}

	/**
	 * Opens the given address for the user of this window, e.g. the homepage of an object the user
	 * chose.
	 *
	 * <p>
	 * The client receives an {@link OpenUrlEvent}. In a window of its own, the page of the
	 * application stays; in the window of the application, the address replaces the page, which
	 * then talks to the server no more, as after a {@link PageNavigationEvent}. A browser opens a
	 * window only shortly after a user's click, so the address is opened from a command the user
	 * triggered.
	 * </p>
	 *
	 * @param url
	 *        The address to open, as a link names it: absolute, or relative to the address of the
	 *        page.
	 * @param newWindow
	 *        Whether the address opens in a browser window (or tab) of its own instead of the
	 *        window of the application.
	 */
	public void openUrl(String url, boolean newWindow) {
		enqueue(OpenUrlEvent.create().setUrl(url).setNewWindow(newWindow));
	}

	/**
	 * Opens the overview of the keyboard shortcuts for the user of this window: the keys in force
	 * where the user is, with what they do.
	 *
	 * <p>
	 * The client receives a {@link ShowShortcutsEvent} and opens the overview the key {@code ?}
	 * opens.
	 * </p>
	 */
	public void showShortcuts() {
		enqueue(ShowShortcutsEvent.create());
	}

	/**
	 * Offers the user of this window an address the browser refused to open a window for, as a
	 * link in a notice of the window.
	 *
	 * <p>
	 * A browser opens a window only shortly after a click of the user, so an address
	 * {@link #openUrl(String, boolean) opened} after a long command, or behind a pop-up blocker, is
	 * refused. The client reports the refusal; the link in the notice is opened by the user's own
	 * click, which the browser does not refuse. The notice is shown through the
	 * {@link ReactContext#getErrorSink() error sink} of the window's
	 * {@link #getRootControl() root control}.
	 * </p>
	 *
	 * @param url
	 *        The refused address. Only a web address (<code>http</code> or <code>https</code>) is
	 *        offered: the client opens nothing else in a window, so anything else was not reported
	 *        by it.
	 */
	public void offerRefusedUrl(String url) {
		if (!isWebAddress(url)) {
			Logger.warn("Not offering a refused address that is no web address: " + url, SSEUpdateQueue.class);
			return;
		}
		ReactControl root = _rootControl;
		ErrorSink sink = root == null ? null : root.getReactContext().getErrorSink();
		if (sink == null) {
			Logger.warn("No notice to offer the refused address in: " + url, SSEUpdateQueue.class);
			return;
		}
		sink.showWarning(refusedUrlNotice(url));
	}

	/**
	 * The notice offering the given refused address as a link opening it in a window of its own.
	 */
	public static HTMLFragment refusedUrlNotice(String url) {
		return Fragments.concat(
			Fragments.message(I18NConstants.NOTICE_OPEN_URL_REFUSED),
			Fragments.text(" "),
			Fragments.a(
				Fragments.attributes(
					Fragments.href(url),
					Fragments.target(HTMLConstants.BLANK_VALUE),
					Fragments.attribute(HTMLConstants.REL_ATTR, NEW_WINDOW_REL)),
				Fragments.text(url)));
	}

	/**
	 * Copies the given text to the clipboard of the user of this window.
	 *
	 * <p>
	 * The client receives a {@link CopyTextEvent} and writes the text at once. A browser permits that
	 * only shortly after an action of the user, so the text is copied from a command the user
	 * triggered. The client reports the outcome, see {@link #handleCopyOutcome(String, boolean)}: a
	 * text the browser refused to copy is offered to the user in a dialog.
	 * </p>
	 *
	 * @param text
	 *        The text to copy, never {@code null}.
	 * @param confirm
	 *        Whether the user is told that the text was copied.
	 */
	public void copyText(String text, boolean confirm) {
		enqueue(CopyTextEvent.create().setKey(_copies.add(text)).setText(text).setConfirm(confirm));
	}

	/**
	 * Takes up the report of the client whether it copied a {@link #copyText(String, boolean) text}.
	 *
	 * <p>
	 * A success is confirmed with a notice in the {@link ReactContext#getErrorSink() error sink} of
	 * the window's {@link #getRootControl() root control}. After a refusal, a dialog of its
	 * {@link ReactContext#getDialogManager() dialog manager} shows the text with a button copying it:
	 * the browser does not refuse the copy the user's own click starts.
	 * </p>
	 *
	 * @param key
	 *        The {@link CopyTextEvent#getKey() key} of the text. A key without a waiting text -
	 *        already reported, or given up after {@link #COPY_TIMEOUT} - is logged and otherwise
	 *        ignored.
	 * @param copied
	 *        Whether the text was copied.
	 */
	public void handleCopyOutcome(String key, boolean copied) {
		String text = _copies.take(key);
		if (text == null) {
			Logger.warn("No text waits for the reported outcome of a copy: " + key, SSEUpdateQueue.class);
			return;
		}
		ReactControl root = _rootControl;
		ReactContext context = root == null ? null : root.getReactContext();
		if (copied) {
			ErrorSink sink = context == null ? null : context.getErrorSink();
			if (sink == null) {
				Logger.warn("No notice to confirm the copy of a text in.", SSEUpdateQueue.class);
				return;
			}
			sink.showInfo(Fragments.message(I18NConstants.NOTICE_TEXT_COPIED));
		} else {
			DialogManager dialogs = context == null ? null : context.getDialogManager();
			if (dialogs == null) {
				Logger.warn("No dialog to offer the text in that the browser refused to copy.", SSEUpdateQueue.class);
				return;
			}
			offerRefusedText(context, dialogs, text);
		}
	}

	/** Opens the dialog showing the given text with a button copying it. */
	private static void offerRefusedText(ReactContext context, DialogManager dialogs, String text) {
		AbstractFieldModel model = new AbstractFieldModel(text);
		model.setEditable(false);
		ReactTextInputControl field = new ReactTextInputControl(context, model);
		field.setMultiline(REFUSED_TEXT_ROWS);
		field.setPreformatted(true);

		Resources resources = Resources.getInstance();
		MessageDialogControl.openDialog(context, dialogs, resources.getString(I18NConstants.COPY_TEXT_REFUSED_TITLE),
			resources.getString(I18NConstants.COPY_TEXT_REFUSED_MESSAGE), field, null, null);
	}

	private static boolean isWebAddress(String url) {
		if (url == null) {
			return false;
		}
		try {
			String scheme = new URI(url).getScheme();
			return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
		} catch (URISyntaxException ex) {
			return false;
		}
	}

	/**
	 * Removes and returns the file {@link #deliverDownload(BinaryData, Runnable) delivered} under
	 * the given key, {@code null} if there is none - never delivered, already fetched, or given up.
	 *
	 * <p>
	 * The caller sends the file and then {@link PendingDownload#discard() discards} it.
	 * </p>
	 */
	public PendingDownload takeDownload(String key) {
		return _downloads.take(key);
	}

	/**
	 * Gives up every delivered file that has waited for the client longer than
	 * {@link #DOWNLOAD_TIMEOUT} at the given time.
	 *
	 * <p>
	 * Done whenever a file is delivered or fetched, and with every heartbeat of the window.
	 * </p>
	 *
	 * @param now
	 *        The current time in milliseconds.
	 */
	public void expireDownloads(long now) {
		_downloads.expire(now);
	}

	/**
	 * A file {@link SSEUpdateQueue#deliverDownload(BinaryData, Runnable) delivered} to the window,
	 * waiting for the client to fetch it.
	 *
	 * @param data
	 *        The file.
	 * @param release
	 *        What releases the file once it is sent or given up, {@code null} for nothing.
	 */
	public record PendingDownload(BinaryData data, Runnable release) {

		/**
		 * Releases the file: it has been sent, or will never be.
		 */
		public void discard() {
			if (release != null) {
				try {
					release.run();
				} catch (RuntimeException ex) {
					Logger.error("Releasing the download '" + data.getName() + "' failed.", ex, SSEUpdateQueue.class);
				}
			}
		}

	}

	/**
	 * Sets the SSE connection for this queue, replacing any existing one.
	 *
	 * <p>
	 * A queue that is {@link #shutdown() shut down} stays dead: the connection is closed at once, so
	 * that a client reconnecting while its window is torn down does not revive the window.
	 * </p>
	 *
	 * @return Whether the connection was accepted, {@code false} if the queue is shut down and the
	 *         connection was closed.
	 *
	 * @see #setConnection(AsyncContext, long)
	 */
	public boolean setConnection(AsyncContext asyncContext) {
		return setConnection(asyncContext, -1);
	}

	/**
	 * Sets the SSE connection for this queue, replacing any existing one, for a client that names
	 * the last event it received.
	 *
	 * <p>
	 * The connection receives the full state of the displayed controls, then the events written
	 * after {@code lastEventId} that address no displayed control, with their numbers, then a
	 * heartbeat numbered with the last event written. Events enqueued meanwhile wait until then.
	 * Nothing is replayed for a number from before the current {@link #beginPage() page}: it is the
	 * number of a stream of the page the window displayed before.
	 * </p>
	 *
	 * @param lastEventId
	 *        The number of the last event the client received, negative if unknown.
	 *
	 * @return Whether the connection was accepted, {@code false} if the queue is shut down and the
	 *         connection was closed.
	 *
	 * @see #setConnection(AsyncContext)
	 */
	public boolean setConnection(AsyncContext asyncContext, long lastEventId) {
		SSEConnection old;
		SSEConnection newConn = new SSEConnection(asyncContext);
		long base;
		List<Written> replay;
		synchronized (this) {
			if (_shutdown) {
				Logger.info("SSE connection REFUSED for window '" + _windowName + "' (queue@"
					+ System.identityHashCode(this) + "): the window is torn down.", SSEUpdateQueue.class);
				AsyncRequestListener.complete(asyncContext);
				return false;
			}
			old = _connection;
			_connection = newConn;
			_streamLostAt = 0;
			replay = replayAfter(lastEventId);
			// The client starts again from the state this connection sends and the events replayed
			// after it.
			forgetWritten();
			for (Written written : replay) {
				retain(written);
			}
			base = _lastSeq;
			_polling = false;
			answerWaitingPoll();
		}
		if (old != null) {
			// Diagnostic for "controls don't react": a second event stream for the SAME window
			// replaces the first, so the previously connected browser tab stops receiving state
			// patches (its clicks still POST, but updates never arrive). Expected on reconnect of a
			// single tab; suspicious if two live tabs share a window.
			Logger.warn("SSE connection REPLACED for window '" + _windowName + "' (queue@"
				+ System.identityHashCode(this) + "); the previous browser event stream is now closed.",
				SSEUpdateQueue.class);
			old.close();
		}
		// A first event at once, also for a window without controls: what tells the client that its
		// stream arrives. It carries the number the full state stands for: a page loaded anew starts
		// without a number, while the numbering of its window continues, and would take the number a
		// command answer names for events its stream did not bring.
		if (sendFullState(newConn) && sendReplay(newConn, replay)
			&& writeOrDisconnect(newConn, ID_FIELD + base + "\n" + HEARTBEAT_MESSAGE)) {
			newConn.markPrimed();
		}
		// Flush any events that were enqueued before the SSE connection was
		// established (e.g. RouteChangeEvent from initial RoutingParticipant
		// registration during control tree construction).
		flush();
		ensureHeartbeat();
		return true;
	}

	/**
	 * Clears the SSE connection if it matches the given async context.
	 *
	 * <p>
	 * The client counts as {@link #clientGoneSince(long) gone} from now on, until it connects again
	 * or polls. The heartbeat keeps running, so that it notices when the client stays away.
	 * </p>
	 */
	public void clearConnection(AsyncContext asyncContext) {
		SSEConnection current = _connection;
		if (current != null && current.getContext() == asyncContext) {
			// The stream has ended: a thread still holding the connection does not write to it.
			disconnect(current);
		}
	}

	/**
	 * Drops the given connection if it is still the current one, recording when the client was lost.
	 */
	private synchronized void dropConnection(SSEConnection connection, long now) {
		if (_connection != connection) {
			return;
		}
		_connection = null;
		if (!_polling) {
			_streamLostAt = now;
		}
	}

	/**
	 * The retained events after the given number that address no displayed control, for a stream
	 * whose client received the event with that number. Called while holding the lock.
	 */
	private List<Written> replayAfter(long lastEventId) {
		if (lastEventId < _pageStart) {
			// Unknown, or a number of the page before.
			return List.of();
		}
		if (lastEventId < _unreadableUpTo) {
			Logger.debug(() -> "Window '" + _windowName + "' reconnects after event " + lastEventId
				+ ", the events up to " + _unreadableUpTo + " are no longer held; the stream replays "
				+ "the full state and the events after them.", SSEUpdateQueue.class);
		}
		List<Written> result = new ArrayList<>();
		for (Written written : _written) {
			if (written.seq() > lastEventId && !addressesDisplayedControl(written.event())) {
				result.add(written);
			}
		}
		return result;
	}

	/**
	 * Writes the given events to the given connection with their numbers.
	 *
	 * @return Whether all were written.
	 */
	private boolean sendReplay(SSEConnection connection, List<Written> replay) {
		for (Written written : replay) {
			if (!writeOrDisconnect(connection, ID_FIELD + written.seq() + "\n" + toDataMessage(written.json()))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Sends the full state of all registered {@link ReactControl}s to the given connection.
	 *
	 * <p>
	 * This is called when a new SSE connection is established (including reconnects) to ensure the
	 * client has the current state of all controls, recovering any state that may have been lost
	 * while the connection was down.
	 * </p>
	 *
	 * <p>
	 * Since a control is registered exactly while it is displayed, this sends the state of the
	 * controls the window displays.
	 * </p>
	 *
	 * <p>
	 * Stops at the first write that fails: the connection is lost, and the state of the remaining
	 * controls is neither serialized nor written.
	 * </p>
	 *
	 * @return Whether the state of all controls was written.
	 */
	private boolean sendFullState(SSEConnection connection) {
		for (ReactCommandTarget control : _controls.values()) {
			if (connection.isClosed()) {
				return false;
			}
			if (control instanceof ReactControl rc) {
				StateEvent event = StateEvent.create()
					.setControlId(rc.getID())
					.setState(rc.stateAsJSON());
				String message = toDataMessage(toJson(event));
				if (message != null && !writeOrDisconnect(connection, message)) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Starts a new page of the window: the browser loads the window's page, for the first time or
	 * again.
	 *
	 * <p>
	 * Called before the page is rendered and before anything is enqueued for it. The page the
	 * browser displayed before is gone, or about to be: its event stream is closed, its waiting poll
	 * is answered without events, and what was written for it or still waits for it is dropped (see
	 * {@link #discardPendingEvents()}). From now on the queue holds events for the page being
	 * rendered: they wait until its client connects a stream or polls, and reach it numbered.
	 * </p>
	 *
	 * <p>
	 * Without this, the events the rendering enqueues - the title of the page's route, say - are
	 * written to the stream of the previous page, which the server still holds while the browser has
	 * already given it up, and are lost for the new page; and the first poll of a page would read
	 * what the previous page was sent, a navigation that made it leave included.
	 * </p>
	 */
	public void beginPage() {
		SSEConnection previous;
		synchronized (this) {
			clearPending();
			// A number of its own that no event carries: the numbers of the new page start above
			// every number the previous page received.
			_lastSeq++;
			_pageStart = _lastSeq;
			forgetWritten();
			previous = _connection;
			_connection = null;
			_polling = false;
			_streamLostAt = System.currentTimeMillis();
			// After forgetting what was written, the previous page's poll ends empty.
			answerWaitingPoll(true);
		}
		closeFileRequests();
		if (previous != null) {
			previous.close();
		}
	}

	/**
	 * Drops all events that are still waiting for a client.
	 *
	 * <p>
	 * Called when a page is (re)rendered from scratch: the rendered output carries the full state of
	 * every control, so a queued update from before that rendering is at best redundant and at worst
	 * describes a state the fresh page has already passed. Unlike a
	 * {@link #setConnection(jakarta.servlet.AsyncContext) reconnect} - which deliberately keeps
	 * pending events, because one-off events such as the logout reload are not part of any control
	 * state - a full page render replaces what the events would have delivered.
	 * </p>
	 */
	public void discardPendingEvents() {
		clearPending();
		synchronized (this) {
			forgetWritten();
		}
	}

	/**
	 * The number of events waiting for a client: enqueued, but not yet written to a connection.
	 *
	 * <p>
	 * An {@link #enqueue(SSEEvent) enqueued} event is removed only once it has been written, so
	 * without a {@link #setConnection(AsyncContext) connection} this counts everything the queue has
	 * been handed. That makes it the seam for observing what a control sends: a count that does not
	 * move across an interaction is the proof that no event was produced.
	 * </p>
	 *
	 * <p>
	 * A patch of a control that already has a patch waiting is merged into it and is not counted
	 * again, see {@link #enqueue(SSEEvent)}.
	 * </p>
	 */
	public int pendingEventCount() {
		return _pendingEvents.size();
	}

	/**
	 * Enqueues an event for delivery to the connected SSE client.
	 *
	 * <p>
	 * Outside an interaction the event is flushed immediately: an SSE (re)connection and background
	 * activity deliver state that nothing is about to revise. Within an open {@link DeliveryScope}
	 * the event only queues and this queue is noted as touched, so that delivery is
	 * {@link #settle() settled} once the interaction has completed. This includes the model events
	 * the heartbeat synthesizes, since it synthesizes them within an interaction.
	 * </p>
	 *
	 * <p>
	 * A {@link PatchEvent} of a {@link ReactControl} is merged into a patch of the same control that
	 * is still waiting, so that the client applies and renders what an interaction changes on a
	 * control at once, however many single changes it was made of. A form switching to edit mode
	 * changes the state of each of its fields several times. A {@link StateEvent} of the control
	 * ends the merging: the patches after it are applied after it. A patch whose values describe a
	 * change rather than a state is enqueued with {@link #enqueueSeparately(PatchEvent)}.
	 * </p>
	 */
	public void enqueue(SSEEvent event) {
		if (rejected()) {
			return;
		}
		addPending(event);
		deliver();
	}

	/** Whether this queue is shut down and takes no more events. */
	private boolean rejected() {
		if (_shutdown) {
			Logger.debug(() -> "Event rejected, the queue of window '" + _windowName + "' is shut down.",
				SSEUpdateQueue.class);
			return true;
		}
		return false;
	}

	/**
	 * Delivers the pending events now, or notes them for the end of the interaction that is open on
	 * the calling thread.
	 */
	private void deliver() {
		DeliveryScope scope = DeliveryScope.current();
		if (scope == null) {
			flush();
		} else if (scope.collect(this) && !_displayListeners.isEmpty()) {
			// The first update of this window within the interaction: the display of the window
			// changes, and its listeners look at it once it has settled.
			DeliveryScope.afterInteraction(this::notifyDisplayListeners);
		}
	}

	/**
	 * Enqueues a patch that is neither merged into a waiting patch of its control, nor has later
	 * patches merged into it.
	 *
	 * <p>
	 * For a patch whose values describe a change rather than a state: two of them must both reach
	 * the client, where merging would keep the later one only.
	 * </p>
	 *
	 * <p>
	 * Like {@link #enqueue(SSEEvent)}, this may be called from any thread. Called outside an
	 * interaction, the patch is written at once.
	 * </p>
	 *
	 * <p>
	 * The patch enters the queue through {@link #enqueue(SSEEvent)}, like every other event.
	 * </p>
	 *
	 * @see #enqueue(SSEEvent)
	 */
	public void enqueueSeparately(PatchEvent event) {
		synchronized (_mergeLock) {
			_separatePatches.add(event);
		}
		try {
			enqueue(event);
		} finally {
			synchronized (_mergeLock) {
				_separatePatches.remove(event);
			}
		}
	}

	/**
	 * Ends the merging into the waiting patch of the given control, because its full state is being
	 * written into an event of another control - the descriptor of a child in the state its parent
	 * sends.
	 *
	 * <p>
	 * The client applies such a descriptor to the child, replacing what it holds of the child's
	 * state. A later patch of the child merged into a patch waiting from before would reach the
	 * client ahead of the descriptor and be overwritten by the older state the descriptor carries:
	 * a toolbar emptied and filled again within one interaction would be left showing buttons the
	 * server has disposed of. A patch after this call is therefore enqueued after the event the
	 * descriptor is written into.
	 * </p>
	 *
	 * @param controlId
	 *        The id of the control whose full state is written.
	 */
	public void fullStateWritten(String controlId) {
		synchronized (_mergeLock) {
			_mergedPatches.remove(controlId);
		}
		EventWriter writer = _writer.get();
		if (writer != null) {
			writer.fullStateWritten(controlId);
		}
	}

	/**
	 * Enqueues the full state of the given control as a {@link StateEvent}.
	 *
	 * @see #enqueuePatch(ReactControl, Map, boolean)
	 */
	public void enqueueState(ReactControl control) {
		enqueueWritten(new StateUpdate(control, null, false),
			() -> stateEvent(control, control.stateAsJSON()));
	}

	/**
	 * Enqueues values of the given control as a {@link PatchEvent}, before all state updates sent
	 * while the values are being written.
	 *
	 * <p>
	 * Writing a control into the state of its parent displays it, and what is displayed may change
	 * other controls: a form contributes its commands to a toolbar that was written a moment before
	 * as another child of the same parent. The update of the toolbar has to reach the client after the
	 * update being written, whose older state of the toolbar would overwrite it otherwise.
	 * </p>
	 *
	 * <p>
	 * An update sent for a control whose full state is written afterwards into the same update is
	 * dropped: the state contains it.
	 * </p>
	 *
	 * <p>
	 * A value replaced before the event is sent does not reach the client, neither in an update of its
	 * control, nor in the full state of the control written into the update of another one: at the end
	 * of the interaction, the waiting events holding such a value are {@link #refresh() written anew}.
	 * </p>
	 *
	 * @param values
	 *        The values to send, by their key.
	 * @param transientValues
	 *        Whether some of the values are no part of the state of the control but describe a change.
	 *        The patch is then enqueued with {@link #enqueueSeparately(PatchEvent)}.
	 */
	public void enqueuePatch(ReactControl control, Map<String, Object> values, boolean transientValues) {
		enqueueWritten(new StateUpdate(control, values.keySet(), transientValues),
			() -> PatchEvent.create()
				.setControlId(control.getID())
				.setPatch(ReactControl.toJsonString(control.getReactContext(), values)));
	}

	private static StateEvent stateEvent(ReactControl control, String state) {
		return StateEvent.create().setControlId(control.getID()).setState(state);
	}

	private void enqueueWritten(StateUpdate update, Supplier<? extends SSEEvent> content) {
		EventWriter writer = new EventWriter(_writer.get(), update, waitingControls());
		List<StateUpdate> updates = new ArrayList<>();
		try {
			update.setEvent(write(writer, content));
			updates.add(update);
		} finally {
			// Also where writing failed: the other controls have changed.
			updates.addAll(writer.getDeferred());
			if (writer.getOuter() != null) {
				writer.getOuter().defer(updates);
			} else {
				updates.forEach(this::enqueueUpdate);
			}
		}
	}

	private <T> T write(EventWriter writer, Supplier<T> content) {
		_writer.set(writer);
		try {
			return content.get();
		} finally {
			if (writer.getOuter() == null) {
				_writer.remove();
			} else {
				_writer.set(writer.getOuter());
			}
		}
	}

	/** The IDs of the controls the {@link #_pendingEvents} address. */
	private Set<String> waitingControls() {
		Set<String> result = new HashSet<>();
		synchronized (_mergeLock) {
			for (SSEEvent event : _pendingEvents) {
				String controlId = addressedControl(event);
				if (controlId != null) {
					result.add(controlId);
				}
			}
		}
		return result;
	}

	private void enqueueUpdate(StateUpdate update) {
		SSEEvent event = update.getEvent();
		synchronized (_mergeLock) {
			_writtenUpdates.put(event, update);
			if (update.isBehindWaiting() && !update.isSeparate() && event instanceof PatchEvent patch) {
				MergedPatch waiting = _mergedPatches.remove(patch.getControlId());
				if (waiting != null) {
					if (waiting.dropReplaced(patch.getPatch())) {
						dropPending(waiting.getEvent());
					} else {
						StateUpdate former = _updates.get(waiting.getEvent());
						if (former != null) {
							former.dropped(update.getKeys());
						}
					}
				}
			}
		}
		try {
			if (update.isSeparate()) {
				enqueueSeparately((PatchEvent) event);
			} else {
				enqueue(event);
			}
		} finally {
			synchronized (_mergeLock) {
				_writtenUpdates.remove(event);
			}
		}
	}

	/** Removes a waiting event that is not to be sent. The caller holds the {@link #_mergeLock}. */
	private void dropPending(SSEEvent event) {
		_updates.remove(event);
		_pendingEvents.remove(event);
	}

	/**
	 * Notes that an entry of the state of the given control has another value, with or without an
	 * event telling the client.
	 *
	 * <p>
	 * An event that waits with the former value is {@link #refresh() written anew} before it is sent.
	 * </p>
	 */
	public void stateChanged(String controlId, String key) {
		synchronized (_mergeLock) {
			for (EventWriter writer = _writer.get(); writer != null; writer = writer.getOuter()) {
				writer.stateChanged(controlId, key);
			}
			for (StateUpdate update : _updates.values()) {
				update.stateChanged(controlId, key);
			}
		}
	}

	/**
	 * Writes the waiting events anew that hold a value replaced since they were written.
	 *
	 * <p>
	 * Every value sent is a current one then, also the state of a control sent as part of another one.
	 * A value that was replaced, withheld or removed within the interaction may be one the user is not
	 * to see: the count of an object is computed, for instance, before the check of the access to the
	 * object has withheld it.
	 * </p>
	 *
	 * <p>
	 * Called by the thread whose interaction produced the events, since writing reads the controls.
	 * Another thread sends no event that is to be written anew, see {@link #flush()}.
	 * </p>
	 *
	 * @return Whether an event was written anew, which may have changed controls again.
	 */
	boolean refresh() {
		List<StateUpdate> stale;
		synchronized (_mergeLock) {
			stale = _pendingEvents.stream().map(_updates::get)
				.filter(update -> update != null && update.isStale()).toList();
		}
		stale.forEach(this::rewrite);
		return !stale.isEmpty();
	}

	private void rewrite(StateUpdate stale) {
		ReactControl control = stale.getControl();
		String controlId = control.getID();
		SSEEvent event = stale.getEvent();
		// The changes the written state contains: applied to it, the client would make them twice.
		List<SSEEvent> changes;
		boolean full;
		synchronized (_mergeLock) {
			if (_updates.get(event) != stale) {
				return;
			}
			if (_controls.get(controlId) != control) {
				// Not displayed: the control is sent with its full state when it is displayed again.
				dropPending(event);
				return;
			}
			changes = _pendingEvents.stream().filter(this::isChange).toList();
			full = stale.getKeys() == null
				|| changes.stream().anyMatch(change -> controlId.equals(addressedControl(change)));
		}

		StateUpdate current = new StateUpdate(control, full ? null : stale.getKeys(), false);
		EventWriter writer = new EventWriter(_writer.get(), current, Set.of());
		String state;
		try {
			state = write(writer, () -> full ? control.stateAsJSON() : control.stateAsJSON(current.getKeys()));
		} catch (RuntimeException ex) {
			Logger.error("Failed to write the state of '" + controlId + "', its update is not sent.", ex,
				SSEUpdateQueue.class);
			synchronized (_mergeLock) {
				dropPending(event);
			}
			return;
		} finally {
			writer.getDeferred().forEach(this::enqueueUpdate);
		}

		synchronized (_mergeLock) {
			if (_updates.get(event) != stale) {
				return;
			}
			for (SSEEvent change : changes) {
				if (current.describes(addressedControl(change))) {
					dropPending(change);
				}
			}
			if (event instanceof PatchEvent patch && !full) {
				patch.setPatch(state);
				current.setEvent(event);
				MergedPatch waiting = _mergedPatches.get(controlId);
				if (waiting != null && waiting.getEvent() == event) {
					_mergedPatches.put(controlId, new MergedPatch(patch));
				}
			} else {
				// In place of the event, and of all other updates of the control.
				StateEvent replacement = stateEvent(control, state);
				current.setEvent(replacement);
				List<SSEEvent> waiting = new ArrayList<>(_pendingEvents);
				_pendingEvents.clear();
				for (SSEEvent other : waiting) {
					if (other == event) {
						_pendingEvents.add(replacement);
						_updates.remove(other);
					} else if (_updates.containsKey(other) && controlId.equals(addressedControl(other))) {
						_updates.remove(other);
					} else {
						_pendingEvents.add(other);
					}
				}
				_mergedPatches.remove(controlId);
			}
			_updates.put(current.getEvent(), current);
		}
	}

	/**
	 * Whether the given event holds values describing a change the state of its control contains, see
	 * {@link #enqueuePatch(ReactControl, Map, boolean)}.
	 *
	 * <p>
	 * A patch another thread {@link #enqueueSeparately(PatchEvent) enqueued} is none: its client
	 * recognizes by itself what a full state already contained, and may wait for each of them.
	 * </p>
	 */
	private boolean isChange(SSEEvent event) {
		StateUpdate update = _updates.get(event);
		return update != null && update.isSeparate();
	}

	/**
	 * What happens while the event of one {@link StateUpdate} is being written.
	 */
	private static final class EventWriter {

		private final EventWriter _outer;

		private final StateUpdate _update;

		/** The controls that were waiting for an event before, see {@link StateUpdate#isBehindWaiting()}. */
		private final Set<String> _waitingControls;

		private final List<StateUpdate> _deferred = new ArrayList<>();

		EventWriter(EventWriter outer, StateUpdate update, Set<String> waitingControls) {
			_outer = outer;
			_update = update;
			_waitingControls = waitingControls;
		}

		/** The writer during which this one is writing, {@code null} for none. */
		EventWriter getOuter() {
			return _outer;
		}

		/** The state updates sent while writing, in the order they were sent. */
		List<StateUpdate> getDeferred() {
			return _deferred;
		}

		void defer(List<StateUpdate> updates) {
			_deferred.addAll(updates);
		}

		void fullStateWritten(String controlId) {
			_update.addDescribed(controlId);
			if (_waitingControls.contains(controlId)) {
				_update.setBehindWaiting();
			}
			_deferred.removeIf(update -> update.addresses(controlId));
		}

		void stateChanged(String controlId, String key) {
			_update.stateChanged(controlId, key);
			for (StateUpdate update : _deferred) {
				update.stateChanged(controlId, key);
			}
		}
	}

	/**
	 * Adds the given event to the {@link #_pendingEvents}, merging a patch into a waiting patch of
	 * its control.
	 */
	private void addPending(SSEEvent event) {
		synchronized (_mergeLock) {
			if (event instanceof PatchEvent patch) {
				String controlId = patch.getControlId();
				if (_separatePatches.remove(patch)) {
					// In one step, so that no patch of another thread is merged into this one or this
					// one into it in between.
					_mergedPatches.remove(controlId);
					addWaiting(event);
					return;
				}
				MergedPatch waiting = _mergedPatches.get(controlId);
				if (waiting != null && waiting.merge(patch.getPatch())) {
					StateUpdate target = _updates.get(waiting.getEvent());
					StateUpdate update = _writtenUpdates.get(event);
					if (target != null && update != null) {
						target.merged(update);
					}
					return;
				}
				addWaiting(event);
				if (_controls.get(controlId) instanceof ReactControl) {
					// Only the state of a control is patched by name.
					_mergedPatches.put(controlId, new MergedPatch(patch));
				} else {
					_mergedPatches.remove(controlId);
				}
			} else {
				if (event instanceof StateEvent state) {
					_mergedPatches.remove(state.getControlId());
				}
				addWaiting(event);
			}
		}
	}

	private void addWaiting(SSEEvent event) {
		StateUpdate update = _writtenUpdates.get(event);
		if (update != null) {
			_updates.put(event, update);
		}
		_pendingEvents.add(event);
	}

	/**
	 * Drops all {@link #_pendingEvents}.
	 */
	private void clearPending() {
		synchronized (_mergeLock) {
			_pendingEvents.clear();
			_mergedPatches.clear();
			_updates.clear();
		}
	}

	/**
	 * Registers a listener told whenever an interaction has changed what this window displays.
	 *
	 * <p>
	 * The listener runs once the interaction has completed and before what it produced is delivered,
	 * see {@link DeliveryScope#afterInteraction(Runnable)}: it sees the display as it has settled -
	 * the tab selected, the frame pushed, the content replaced -, and what it changes in turn is
	 * delivered with the interaction. An interaction changes the display of a window exactly where
	 * it sends the window an update.
	 * </p>
	 *
	 * @param listener
	 *        The listener, see {@link #removeDisplayListener(Runnable)}.
	 */
	public void addDisplayListener(Runnable listener) {
		_displayListeners.add(listener);
	}

	/**
	 * Drops a listener registered by {@link #addDisplayListener(Runnable)}.
	 *
	 * @param listener
	 *        The listener to drop.
	 */
	public void removeDisplayListener(Runnable listener) {
		_displayListeners.remove(listener);
	}

	private void notifyDisplayListeners() {
		for (Runnable listener : _displayListeners) {
			listener.run();
		}
	}

	/**
	 * Delivers what an interaction produced for this window, dropping the updates that address
	 * controls the interaction stopped displaying.
	 *
	 * <p>
	 * An interaction both updates controls and decides which of them stay displayed: a control is
	 * patched by the listener chain of the channel a command wrote, while the container that
	 * replaces it is notified later in the same chain. An update addressed to a control the client
	 * is about to unmount would send the browser looking for data the server no longer serves, so it
	 * is dropped here, where it is known which controls the interaction leaves displayed. Nothing is
	 * lost: a control that becomes displayed again is serialized with its full state.
	 * </p>
	 *
	 * <p>
	 * Only the events that address a control - a {@link StateEvent} or a {@link PatchEvent} - can be
	 * dropped. Everything else is delivered as enqueued.
	 * </p>
	 *
	 * @see DeliveryScope
	 */
	void settle() {
		synchronized (_mergeLock) {
			_pendingEvents.removeIf(this::addressesRetiredControl);
			_mergedPatches.values().removeIf(waiting -> addressesRetiredControl(waiting.getEvent()));
			_updates.keySet().removeIf(this::addressesRetiredControl);
			for (StateUpdate update : _updates.values()) {
				if (update.isStale()) {
					Logger.error("The state of '" + update.getControl().getID()
						+ "' changes whenever it is written, its update is sent as it is.", SSEUpdateQueue.class);
					update.accept();
				}
			}
		}
		flush();
	}

	/**
	 * Whether the given event addresses a control that this window no longer displays, i.e. one
	 * that is not {@link #registerControl(ReactCommandTarget) registered}: a container detached or
	 * disposed it.
	 */
	private boolean addressesRetiredControl(SSEEvent event) {
		String controlId = addressedControl(event);
		return controlId != null && !_controls.containsKey(controlId);
	}

	/** The ID of the control whose state the given event updates, {@code null} for another event. */
	private static String addressedControl(SSEEvent event) {
		return event instanceof StateEvent state ? state.getControlId()
			: event instanceof PatchEvent patch ? patch.getControlId() : null;
	}

	/**
	 * Flushes all pending events to the connected SSE client.
	 *
	 * <p>
	 * An event is removed from the queue only after it has been written successfully. If the write
	 * fails (a dead or half-open connection), the event stays queued and is retried on the next
	 * {@link #setConnection(jakarta.servlet.AsyncContext) (re)connection}. This matters for one-off
	 * events such as the {@link PageNavigationEvent} of a login or logout: dropping such an event on a
	 * silently-broken connection would leave the action half-applied (e.g. a logout that never
	 * reloads the page), since reconnects only replay control state via {@link #sendFullState}, not
	 * one-off events.
	 * </p>
	 *
	 * <p>
	 * All waiting events are written as one message: an array of the events, numbered with the
	 * number of the last one, see {@link #toDataMessage(List)}. The client dispatches them in one
	 * task, so that it renders what they change once, not after each of them.
	 * </p>
	 *
	 * <p>
	 * Events holding a value that was replaced since they were written are {@link #refresh() written
	 * anew} first, where the calling thread has an interaction open. Another thread sends the events
	 * before the first one of them; the interaction that replaced the value sends the rest.
	 * </p>
	 *
	 * <p>
	 * Writing an event anew runs code of the application, so it happens before this queue is locked:
	 * another thread sending or asking for {@link #lastSeq()} does not wait for it.
	 * </p>
	 */
	public void flush() {
		if (DeliveryScope.isOpen()) {
			refresh();
		}
		sendPending();
	}

	/**
	 * Sends the {@link #_pendingEvents}, up to the first one that is to be {@link #refresh() written
	 * anew}.
	 *
	 * <p>
	 * Synchronized so that concurrent callers (enqueue, heartbeat, (re)connect) cannot interleave
	 * writes to the same connection or poll the same event twice.
	 * </p>
	 */
	private synchronized void sendPending() {
		SSEConnection conn = _connection;
		if (conn == null && !_polling) {
			return;
		}
		if (conn != null && !conn.isPrimed()) {
			// The connection is sending its full state and replay; the events follow them.
			return;
		}
		List<SSEEvent> events = new ArrayList<>();
		List<String> jsons = new ArrayList<>();
		synchronized (_mergeLock) {
			for (SSEEvent event : _pendingEvents) {
				StateUpdate update = _updates.get(event);
				if (update != null && update.isStale()) {
					break;
				}
				if (event instanceof PatchEvent patch) {
					// Written as it is now: a later patch of the control is delivered after it.
					MergedPatch waiting = _mergedPatches.get(patch.getControlId());
					if (waiting != null && waiting.getEvent() == patch) {
						_mergedPatches.remove(patch.getControlId());
					}
				}
				String json = toJson(event);
				if (json == null) {
					// Unserializable event: discard it, keeping it would block the queue forever.
					removePending(event);
					continue;
				}
				events.add(event);
				jsons.add(json);
			}
		}
		if (!events.isEmpty()) {
			long last = _lastSeq + events.size();
			if (conn != null && !writeOrDisconnect(conn, ID_FIELD + last + "\n" + toDataMessage(jsons))) {
				// Keep the events queued for retry on the next (re)connection.
				return;
			}
			// Written successfully - or, while the client polls, ready to be read: now remove them.
			for (int n = 0, cnt = events.size(); n < cnt; n++) {
				SSEEvent event = events.get(n);
				removePending(event);
				long seq = _lastSeq + 1;
				_lastSeq = seq;
				remember(new Written(seq, event, jsons.get(n)));
			}
		}
		answerWaitingPoll();
	}

	/**
	 * Removes the given event from the {@link #_pendingEvents}: the first one, unless a page
	 * starting meanwhile dropped it.
	 */
	private void removePending(SSEEvent event) {
		synchronized (_mergeLock) {
			_updates.remove(event);
			if (_pendingEvents.peek() == event) {
				_pendingEvents.poll();
			} else {
				_pendingEvents.remove(event);
			}
		}
	}

	/**
	 * Answers a poll of the client: the events after {@code after}, or - for the first poll, and
	 * whenever an event after {@code after} can no longer be read - the full state of the displayed
	 * controls, followed by the events written since the connection that address none of them.
	 *
	 * <p>
	 * A poll means the client has given up its stream: the connection is closed, and from now on
	 * events wait here until a poll reads them. With nothing to read, the poll is held open for up
	 * to {@link #POLL_HOLD_MILLIS} and answered by the next event.
	 * </p>
	 *
	 * <p>
	 * The answer is <code>{"last":n,"token":"...","events":[...]}</code>: the number to send as
	 * {@code after} next time, the {@link #getPollToken() token} to send instead of the session
	 * cookie, and the events in the format of the stream.
	 * </p>
	 *
	 * <p>
	 * A full answer reads the state of every displayed control, so the caller holds the window's
	 * interaction and its sub-session context for it, as for a {@link #setConnection(AsyncContext)
	 * connection}.
	 * </p>
	 *
	 * @param context
	 *        The poll request, in asynchronous mode.
	 * @param after
	 *        The number of the last event the client has.
	 * @param full
	 *        Whether the client asks for the full state.
	 */
	public void poll(AsyncContext context, long after, boolean full) {
		if (DeliveryScope.isOpen()) {
			refresh();
		}
		SSEConnection abandoned;
		boolean answerFull;
		long base;
		List<Written> written;
		synchronized (this) {
			abandoned = _connection;
			_connection = null;
			_polling = true;
			_streamLostAt = 0;
			_lastPoll = System.currentTimeMillis();
			// Only one poll per window waits: a second one means the client gave up the first.
			answerWaitingPoll(true);
			// What waited for a connection - a stream a proxy refuses never reaches the server - is
			// read by the poll.
			sendPending();
			acknowledge(after);
			answerFull = full || _unreadableUpTo > after;
			base = _lastSeq;
			written = answerFull ? List.copyOf(_written) : List.of();
			if (answerFull) {
				// Answered below: writing the controls runs code of the application, which must not
				// happen while this queue is locked.
			} else if (_lastSeq > after || _shutdown) {
				answer(context, answerAfter(after));
			} else {
				ScheduledFuture<?> timeout =
					POLL_TIMER.schedule(() -> expire(context), POLL_HOLD_MILLIS, TimeUnit.MILLISECONDS);
				_waitingPoll = new WaitingPoll(context, after, timeout);
			}
		}
		if (answerFull) {
			// Numbered with the last event sent before the states were written: what is sent
			// meanwhile is read by the next poll.
			answer(context, fullAnswer(written, after, base));
		}
		if (abandoned != null) {
			abandoned.close();
		}
		ensureHeartbeat();
	}

	/**
	 * The number of the last event written to the client, 0 if none yet.
	 */
	public synchronized long lastSeq() {
		return _lastSeq;
	}

	/**
	 * Whether a poll after the given number can only be answered with the full state: the queue no
	 * longer holds an event after it, see {@link #_unreadableUpTo}.
	 */
	public synchronized boolean needsFullState(long after) {
		return _unreadableUpTo > after;
	}

	/**
	 * Whether the client of this window polls instead of reading a stream.
	 */
	public synchronized boolean isPolling() {
		return _polling;
	}

	/**
	 * The token a poll of this window carries instead of the session cookie.
	 *
	 * <p>
	 * A poll that sends the cookie restarts the session's inactivity timeout, like every request: a
	 * page that polls would keep its session alive for as long as it is open. Polls therefore carry
	 * this token, which names the window, and leave the cookie out.
	 * </p>
	 */
	public String getPollToken() {
		String token = _pollToken;
		if (token == null) {
			synchronized (this) {
				token = _pollToken;
				if (token == null && !_shutdown) {
					byte[] bytes = new byte[16];
					RANDOM.nextBytes(bytes);
					token = HexFormat.of().formatHex(bytes);
					QUEUES_BY_POLL_TOKEN.put(token, this);
					_pollToken = token;
				}
			}
		}
		return token;
	}

	/**
	 * The queue the given poll token belongs to, {@code null} if none: the window or its session has
	 * ended.
	 *
	 * @see #getPollToken()
	 */
	public static SSEUpdateQueue forPollToken(String token) {
		return token == null ? null : QUEUES_BY_POLL_TOKEN.get(token);
	}

	/** Answers the waiting poll when its time is up and no event came. */
	private synchronized void expire(AsyncContext context) {
		if (_waitingPoll != null && _waitingPoll.context() == context) {
			answerWaitingPoll(true);
		}
	}

	/** Answers the waiting poll if there is something for it. Called while holding the lock. */
	private void answerWaitingPoll() {
		answerWaitingPoll(!_polling || _shutdown);
	}

	/** Called while holding the lock. */
	private void answerWaitingPoll(boolean evenIfEmpty) {
		WaitingPoll poll = _waitingPoll;
		if (poll == null || (!evenIfEmpty && _lastSeq <= poll.after())) {
			return;
		}
		_waitingPoll = null;
		poll.timeout().cancel(false);
		answer(poll.context(), answerAfter(poll.after()));
	}

	/**
	 * The events after the given number.
	 *
	 * <p>
	 * Where the queue no longer holds one of them - a waiting poll is answered after a flush wrote
	 * more than the queue retains -, the answer carries no events and repeats the given number, so
	 * that the client's next poll asks for the full state instead of continuing after a gap.
	 * </p>
	 *
	 * <p>
	 * Called while holding the lock.
	 * </p>
	 */
	private String answerAfter(long after) {
		if (_unreadableUpTo > after) {
			return pollAnswer(after, List.of());
		}
		List<String> events = new ArrayList<>();
		for (Written written : _written) {
			if (written.seq() > after) {
				events.add(written.json());
			}
		}
		return pollAnswer(_lastSeq, events);
	}

	/**
	 * The full state of the displayed controls, and those of the given events after the given number
	 * that address none of them.
	 *
	 * <p>
	 * Called without holding the lock: writing the controls runs code of the application.
	 * </p>
	 *
	 * @param base
	 *        The number of the last event sent before the states are written.
	 */
	private String fullAnswer(List<Written> written, long after, long base) {
		List<String> events = new ArrayList<>();
		for (ReactCommandTarget control : _controls.values()) {
			if (control instanceof ReactControl rc) {
				String json = toJson(StateEvent.create().setControlId(rc.getID()).setState(rc.stateAsJSON()));
				if (json != null) {
					events.add(json);
				}
			}
		}
		for (Written event : written) {
			// The full state is newer than every update written before it.
			if (event.seq() > after && !addressesDisplayedControl(event.event())) {
				events.add(event.json());
			}
		}
		return pollAnswer(base, events);
	}

	/** The answer to a poll with the given events, the last one numbered as given. */
	private String pollAnswer(long last, List<String> events) {
		String token = _pollToken;
		return "{\"last\":" + last + ",\"token\":\"" + (token == null ? "" : token) + "\",\"events\":["
			+ String.join(",", events) + "]}";
	}

	private void answer(AsyncContext context, String body) {
		try {
			PrintWriter writer = context.getResponse().getWriter();
			writer.write(body);
			writer.flush();
		} catch (IOException | RuntimeException ex) {
			Logger.info("A poll answer of window '" + _windowName + "' was not delivered: " + ex.getMessage(),
				SSEUpdateQueue.class);
		}
		AsyncRequestListener.complete(context);
	}

	/** Called while holding the lock. */
	private void remember(Written written) {
		retain(written);
		while (_writtenChars > MAX_RETAINED_CHARS && _written.size() > 1) {
			Written dropped = _written.removeFirst();
			_writtenChars -= dropped.json().length();
			// A replayed event may have a number below the last forgetting.
			_unreadableUpTo = Math.max(_unreadableUpTo, dropped.seq());
		}
	}

	/** Adds the given event to {@link #_written}. Called while holding the lock. */
	private void retain(Written written) {
		_written.addLast(written);
		_writtenChars += written.json().length();
	}

	/** Called while holding the lock. */
	private void acknowledge(long upTo) {
		while (!_written.isEmpty() && _written.peekFirst().seq() <= upTo) {
			_writtenChars -= _written.removeFirst().json().length();
		}
	}

	/**
	 * Forgets what was written: the client starts from a state that contains it - the full state a
	 * connection sends, a page rendered anew.
	 *
	 * <p>
	 * Whether that state reaches the client is not known: a stream may be held back as the one
	 * before it. A client that polls after a number from before the forgetting therefore reads the
	 * full state, never the events written since as their continuation. A client that received the
	 * state continues with the numbers written after the forgetting.
	 * </p>
	 *
	 * <p>
	 * Called while holding the lock.
	 * </p>
	 */
	private void forgetWritten() {
		_written.clear();
		_writtenChars = 0;
		_unreadableUpTo = _lastSeq;
	}

	/**
	 * Whether the given event updates a control this window displays, whose full state therefore
	 * supersedes it.
	 */
	private boolean addressesDisplayedControl(SSEEvent event) {
		if (event instanceof StateEvent state) {
			return _controls.containsKey(state.getControlId());
		}
		if (event instanceof PatchEvent patch) {
			return _controls.containsKey(patch.getControlId());
		}
		return false;
	}
	/**
	 * Shuts down this queue, cancelling the heartbeat and a pending
	 * {@link #requestModelSync(long) model synchronization}, closing the connection, and clearing
	 * all state.
	 *
	 * <p>
	 * The events still held back by an interaction are delivered first, as at its end: the interaction
	 * a session ends in - a command terminating it - would otherwise never tell the browser to reload.
	 * Without a client they are discarded.
	 * </p>
	 *
	 * <p>
	 * The queue lets go of everything of its window: the controls, the
	 * {@link #getRootControl() root control}, the {@link #getDialogManager() dialog manager}, the
	 * {@link #getRouteManager() route manager} and the window context the heartbeat synthesizes
	 * model events in. Whoever still references a shut down queue - the container may keep a
	 * listener of an ended stream - does not keep the window's tree and the model scope its
	 * controls observe with it.
	 * </p>
	 */
	public void shutdown() {
		if (_shutdown) {
			return;
		}
		try {
			settle();
		} finally {
			release();
		}
	}

	/** Closes the connection and lets go of everything of the window, see {@link #shutdown()}. */
	private void release() {
		_shutdown = true;
		synchronized (_syncLock) {
			if (_syncTask != null) {
				_syncTask.cancel(false);
				_syncTask = null;
			}
		}
		synchronized (this) {
			if (_heartbeatTask != null) {
				_heartbeatTask.cancel(false);
				_heartbeatTask = null;
			}
			// A waiting poll ends now; the next one finds the token gone and reloads the page.
			answerWaitingPoll(true);
			String token = _pollToken;
			if (token != null) {
				QUEUES_BY_POLL_TOKEN.remove(token, this);
			}
			_written.clear();
			_writtenChars = 0;
		}
		SSEConnection conn = _connection;
		_connection = null;
		if (conn != null) {
			conn.close();
		}
		clearPending();
		closeFileRequests();
		_controls.clear();
		_outsidePageRoots.clear();
		_rootControl = null;
		_dialogManager = null;
		_pendingQuestion = null;
		_routeManager = null;
		_sessionContext = null;
		_windowRegistry = null;
		_downloads.clear();
		_copies.clear();
	}

	/**
	 * Sets the window context for model event synthesis during heartbeat.
	 *
	 * @param windowName
	 *        The window name this queue serves.
	 * @param sessionContext
	 *        The session context for subsession lookup.
	 * @param registry
	 *        The window registry for event synthesis.
	 */
	public void setWindowContext(String windowName, TLSessionContext sessionContext,
			ReactWindowRegistry registry) {
		_windowName = windowName;
		_sessionContext = sessionContext;
		_windowRegistry = registry;
	}

	/**
	 * The sub-session of the browser window this queue serves, or {@code null} if it has none.
	 *
	 * <p>
	 * That is the sub-session the window's session context holds under the window's name. A queue
	 * without {@link #setWindowContext(String, TLSessionContext, ReactWindowRegistry) window context}
	 * - not served to a window yet - or one that is {@link #shutdown() shut down} has none, and so
	 * has a window whose sub-session was removed from its session.
	 * </p>
	 */
	public TLSubSessionContext getWindowSubSession() {
		TLSessionContext sessionCtx = _sessionContext;
		String windowName = _windowName;
		if (sessionCtx == null || windowName == null) {
			return null;
		}
		return sessionCtx.getSubSession(windowName);
	}

	private synchronized void ensureHeartbeat() {
		if (_shutdown) {
			// A queue that is torn down is never revived, not by a client that reconnects late.
			return;
		}
		if (!SchedulerService.Module.INSTANCE.isActive()) {
			// No scheduler outside a running application, e.g. in a test of the queue alone.
			return;
		}
		if (_heartbeatTask == null || _heartbeatTask.isDone()) {
			_heartbeatTask = SchedulerService.getInstance().scheduleAtFixedRate(
				this::sendHeartbeat, HEARTBEAT_INTERVAL_SECONDS, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
		}
	}

	/** Stops the heartbeat. Done exactly once by whoever finds it still running. */
	private synchronized void stopHeartbeat() {
		if (_heartbeatTask != null) {
			_heartbeatTask.cancel(false);
			_heartbeatTask = null;
		}
	}

	/**
	 * Since when this queue has had no client, {@code 0} if it has one at the given time.
	 *
	 * <p>
	 * The client is present while its event stream is connected, or while it polls: a poll waits,
	 * or the last poll arrived less than {@link #POLL_ORPHAN_MILLIS} ago. It is gone otherwise, and
	 * gone since
	 * </p>
	 * <ul>
	 * <li>the moment its event stream was lost (it ended, or a write to it failed), for a client
	 * that read a stream,</li>
	 * <li>the moment it was orphaned, the last poll plus {@link #POLL_ORPHAN_MILLIS}, for a client
	 * that polled.</li>
	 * </ul>
	 * <p>
	 * A stream connecting or a poll arriving makes the client present again. A rendered page whose
	 * client never arrives - no stream connects and no poll comes - counts as gone since the page was
	 * rendered, see {@link #expectClient(long)}. A queue that neither had a client nor rendered a page
	 * answers {@code 0}.
	 * </p>
	 *
	 * @param now
	 *        The current time in milliseconds.
	 * @return The time in milliseconds since which the client is gone, or {@code 0} if it is
	 *         present.
	 */
	public synchronized long clientGoneSince(long now) {
		if (_connection != null) {
			return 0;
		}
		if (_polling) {
			if (_waitingPoll != null) {
				return 0;
			}
			long orphanedAt = _lastPoll + POLL_ORPHAN_MILLIS;
			return now < orphanedAt ? 0 : orphanedAt;
		}
		return _streamLostAt;
	}

	/**
	 * Announces that a client is to arrive: the window's page was just rendered, and its client
	 * connects a stream or polls within seconds.
	 *
	 * <p>
	 * Unless a client is present, the client counts as {@link #clientGoneSince(long) gone} from the
	 * given time on, and the heartbeat is started, so that a page whose client never arrives - the
	 * tab was closed while it loaded, its script did not run - is torn down like a window whose
	 * client went away. The client arriving makes it present. A present client is left as it is.
	 * </p>
	 *
	 * @param now
	 *        The current time in milliseconds, the time the page was rendered.
	 */
	public void expectClient(long now) {
		synchronized (this) {
			if (_shutdown || _connection != null || isPollingClientAlive(now)) {
				return;
			}
			// The rendered page starts a client of its own, which streams or polls afresh.
			_polling = false;
			_streamLostAt = now;
		}
		ensureHeartbeat();
	}

	/**
	 * Whether a client is present at the given time: its event stream is connected, or it polls and
	 * was heard of recently.
	 *
	 * <p>
	 * This is when the {@link #sendHeartbeat() heartbeat} synthesizes the model events of the
	 * window.
	 * </p>
	 *
	 * <p>
	 * Reads the client state without taking the lock of this queue, which a {@link #flush()} holds
	 * while it writes to the client, so that a committing thread never waits for the network. The
	 * answer may therefore be slightly stale.
	 * </p>
	 *
	 * @param now
	 *        The current time in milliseconds.
	 */
	public boolean hasClient(long now) {
		return _connection != null || isPollingClientAlive(now);
	}

	/**
	 * Whether a client polls and was heard of recently. Exact while holding the lock, see
	 * {@link #hasClient(long)} otherwise.
	 */
	private boolean isPollingClientAlive(long now) {
		return _polling && (_waitingPoll != null || now - _lastPoll < POLL_ORPHAN_MILLIS);
	}

	/**
	 * Sends one heartbeat, as the scheduler does every {@link #HEARTBEAT_INTERVAL_SECONDS} seconds.
	 *
	 * <p>
	 * Expires the downloads that were not fetched in time. While a client is present, synthesizes
	 * the model events of the window and delivers the pending events, unless another thread's
	 * interaction holds the window, see {@link #deliverModelEventsIfPossible()}, and writes the
	 * heartbeat message to its stream. While the client is gone, reports its absence, see
	 * {@link #checkAbandoned(long)}.
	 * </p>
	 */
	public void sendHeartbeat() {
		long now = System.currentTimeMillis();
		expireDownloads(now);
		_copies.expire(now);
		SSEConnection conn = _connection;
		boolean polled;
		synchronized (this) {
			polled = isPollingClientAlive(now);
		}
		if (conn != null) {
			deliverModelEventsIfPossible();
			writeOrDisconnect(conn, HEARTBEAT_MESSAGE);
		} else if (polled) {
			// No heartbeat for a polling client - a poll ends by itself - but the model events of
			// the window are synthesized as for a stream.
			deliverModelEventsIfPossible();
		}
		if (clientGoneSince(now) != 0) {
			checkAbandoned(now);
		}
	}

	/**
	 * Reports the absence of this queue's client to its window's {@link ReactWindowRegistry}, which
	 * tears the window down once the client has been {@link #clientGoneSince(long) gone} for
	 * {@link ReactWindowRegistry#DISCONNECT_GRACE_MILLIS}.
	 *
	 * <p>
	 * Called by the heartbeat, which runs on a thread without a session context. The registry is
	 * therefore asked in the window's own sub-session, which is what the teardown of the window
	 * disposes its controls in; a window without a sub-session - its page was never rendered, or a
	 * login replaced the session context holding it - is torn down in a system context. Tearing the
	 * window down {@link #shutdown() shuts} this queue down, which stops the heartbeat.
	 * </p>
	 *
	 * <p>
	 * A queue without window context - not served to a window of a registry, see
	 * {@link #setWindowContext(String, TLSessionContext, ReactWindowRegistry)} - has nothing to be
	 * torn down through: once its client has been gone for the grace period, only its heartbeat
	 * stops. So does the heartbeat of a queue whose window the registry no longer knows.
	 * </p>
	 *
	 * @param now
	 *        The current time in milliseconds.
	 */
	public void checkAbandoned(long now) {
		ReactWindowRegistry registry = _windowRegistry;
		TLSessionContext sessionCtx = _sessionContext;
		String windowName = _windowName;
		if (registry == null || sessionCtx == null || windowName == null) {
			long goneSince = clientGoneSince(now);
			if (goneSince != 0 && now - goneSince >= ReactWindowRegistry.DISCONNECT_GRACE_MILLIS) {
				stopHeartbeat();
			}
			return;
		}
		boolean gone;
		TLSubSessionContext subSession = sessionCtx.getSubSession(windowName);
		if (subSession == null) {
			gone = ThreadContext.inContextOrSystem(SSEUpdateQueue.class,
				() -> registry.tearDownIfAbandoned(windowName, now));
		} else {
			gone = ThreadContextManager.inContext(subSession, () -> registry.tearDownIfAbandoned(windowName, now));
		}
		if (gone) {
			// Done by the shutdown of a torn-down window already; a window the registry no longer
			// knows has no one else to stop it.
			stopHeartbeat();
		}
	}

	/**
	 * Requests that the model events of this queue's window are synthesized and delivered to its
	 * client soon, because a commit reaches the listeners of the window's model scope.
	 *
	 * <p>
	 * The request is served on the {@link SchedulerService}, never on the calling thread, which is
	 * typically the thread that made the commit. A synchronization synthesizes the model events of
	 * the window and delivers the pending events of this queue, see
	 * {@link #deliverModelEventsIfPossible()}. Synchronizations of a window start at most once per
	 * interval:
	 * </p>
	 * <ul>
	 * <li>A request when the last synchronization started at least the given interval ago is served
	 * at once.</li>
	 * <li>A request within the interval is served the interval after the last synchronization
	 * started.</li>
	 * <li>Requests while a synchronization is scheduled are served by that synchronization.</li>
	 * <li>A request while a synchronization runs is served by another synchronization the interval
	 * after it started, since the running one may have missed its commit.</li>
	 * <li>A synchronization that finds the window busy - another thread holds the session's
	 * {@link Interaction} - is repeated the interval after it started.</li>
	 * </ul>
	 *
	 * <p>
	 * May be called by any thread concurrently. A queue that is {@link #shutdown() shut down}, or a
	 * queue outside a running application without a {@link SchedulerService}, ignores the request.
	 * </p>
	 *
	 * @param intervalMillis
	 *        The minimum time between the starts of two synchronizations of this window, in
	 *        milliseconds.
	 */
	public void requestModelSync(long intervalMillis) {
		if (_shutdown) {
			return;
		}
		if (!SchedulerService.Module.INSTANCE.isActive()) {
			// No scheduler outside a running application, e.g. in a test of the queue alone.
			return;
		}
		synchronized (_syncLock) {
			_syncInterval = intervalMillis;
			if (_syncRunning) {
				_syncAgain = true;
				return;
			}
			if (_syncTask != null) {
				// Served by the scheduled synchronization.
				return;
			}
			scheduleModelSync();
		}
	}

	/**
	 * Schedules the next model synchronization, the {@link #_syncInterval} after the last one
	 * started. Called while holding {@link #_syncLock}.
	 */
	private void scheduleModelSync() {
		if (_shutdown) {
			return;
		}
		long delay = Math.max(0, _lastSyncStart + _syncInterval - System.currentTimeMillis());
		_syncTask = SchedulerService.getInstance().schedule(this::runModelSync, delay, TimeUnit.MILLISECONDS);
	}

	/**
	 * Runs a model synchronization scheduled by {@link #requestModelSync(long)}.
	 */
	private void runModelSync() {
		synchronized (_syncLock) {
			_syncTask = null;
			if (_shutdown) {
				return;
			}
			_syncRunning = true;
			_syncAgain = false;
			_lastSyncStart = System.currentTimeMillis();
		}
		boolean synchronizedModel = true;
		try {
			synchronizedModel = deliverModelEventsIfPossible();
		} catch (RuntimeException ex) {
			Logger.error("Failed to deliver the model events of window '" + _windowName + "'.", ex,
				SSEUpdateQueue.class);
		} finally {
			synchronized (_syncLock) {
				_syncRunning = false;
				if (_syncAgain || !synchronizedModel) {
					_syncAgain = false;
					scheduleModelSync();
				}
			}
		}
	}

	/**
	 * Synthesizes the model events of this queue's window in its sub-session and delivers the
	 * pending events of this queue.
	 *
	 * <p>
	 * Both happen within an {@link Interaction}, like every other change of the window's controls:
	 * a commit is never delivered to a control tree that a request is building or changing, and the
	 * events are delivered when the interaction closes, see {@link DeliveryScope}. This does not
	 * wait for that request: while another thread holds the session's interaction, nothing is
	 * synthesized and nothing is written, since the events that interaction holds back are only
	 * delivered once it knows which controls stay displayed. The commit is delivered by the next
	 * request of the window, by the next heartbeat, or by repeating a
	 * {@link #requestModelSync(long) synchronization}.
	 * </p>
	 *
	 * <p>
	 * A window without sub-session - its page was never rendered - synthesizes nothing. A queue
	 * without window context has no interaction to wait for and is flushed directly.
	 * </p>
	 *
	 * @return {@code false} if the window was busy, so that nothing was synthesized or delivered
	 *         although there may be something to; {@code true} otherwise.
	 */
	private boolean deliverModelEventsIfPossible() {
		ReactWindowRegistry registry = _windowRegistry;
		String windowName = _windowName;
		if (registry == null) {
			flush();
			return true;
		}
		TLSubSessionContext subSession = getWindowSubSession();
		Supplier<Boolean> deliver = () -> {
			try (Interaction interaction = registry.tryBeginInteraction(0)) {
				if (interaction == null) {
					// The window is busy.
					return false;
				}
				if (subSession != null) {
					registry.synthesizeModelEvents(windowName);
				}
				// Delivered when the interaction closes, together with what was synthesized.
				DeliveryScope.current().collect(this);
				return true;
			}
		};
		if (subSession == null) {
			return deliver.get();
		}
		return ThreadContextManager.inContext(subSession, deliver::get);
	}

	/**
	 * Writes a message to the given connection, clearing it if the write fails.
	 *
	 * <p>
	 * A connection that is {@link SSEConnection#isClosed() closed} - lost by an earlier write,
	 * ended, replaced or given up - is not written to. A thread may still hold it: the heartbeat, a
	 * {@link #setConnection(AsyncContext) connection} sending the full state, a flush. The loss of a
	 * connection is therefore reported once, by the write that notices it.
	 * </p>
	 *
	 * @return Whether the message was written; {@code false} if the connection is closed or was lost
	 *         with this write.
	 */
	private boolean writeOrDisconnect(SSEConnection connection, String message) {
		if (connection.isClosed()) {
			return false;
		}
		try {
			writeToConnection(connection.getContext(), message);
			return true;
		} catch (IOException ex) {
			// The client is gone.
			disconnect(connection);
			return false;
		} catch (RuntimeException ex) {
			// The container has ended the request in another thread, its context and response then
			// answer with a runtime exception.
			Logger.info("An event of window '" + _windowName + "' was not delivered, its stream is given up: "
				+ ex.getClass().getName() + ": " + ex.getMessage(), SSEUpdateQueue.class);
			disconnect(connection);
			return false;
		}
	}

	/** Gives up a connection that has ended: it is not written to again. */
	private void disconnect(SSEConnection connection) {
		connection.markClosed();
		dropConnection(connection, System.currentTimeMillis());
	}

	/**
	 * Writes a complete SSE message to a connection.
	 *
	 * <p>
	 * Synchronizes on the {@link AsyncContext} to prevent interleaving between heartbeat writes and
	 * event writes from different threads.
	 * </p>
	 *
	 * @throws IOException
	 *         If the write fails, indicating a dead connection.
	 */
	private static void writeToConnection(AsyncContext ctx, String message) throws IOException {
		synchronized (ctx) {
			PrintWriter writer = ctx.getResponse().getWriter();
			writer.write(message);
			writer.flush();
			if (writer.checkError()) {
				throw new IOException("SSE write failed (PrintWriter error flag set).");
			}
		}
	}

	private static String toDataMessage(String json) {
		if (json == null) {
			return null;
		}
		return "data: " + json + "\n\n";
	}

	/**
	 * The data of a message carrying the given events: the event itself if it is one, otherwise the
	 * array of them, which the client tells from an event by its first element being an array.
	 */
	private static String toDataMessage(List<String> jsons) {
		if (jsons.size() == 1) {
			return toDataMessage(jsons.get(0));
		}
		return toDataMessage("[" + String.join(",", jsons) + "]");
	}

	private static String toJson(SSEEvent event) {
		try {
			StringW sw = new StringW();
			try (JsonWriter jsonWriter = new JsonWriter(sw)) {
				event.writeTo(jsonWriter);
			}
			return sw.toString();
		} catch (IOException ex) {
			Logger.error("Failed to serialize SSE event to JSON.", ex, SSEUpdateQueue.class);
			return null;
		}
	}

	/**
	 * Wraps an {@link AsyncContext} for an SSE connection.
	 *
	 * <p>
	 * A connection is closed once: when a write to it fails, when its stream ends, or when the queue
	 * gives it up. A closed connection is not written to again.
	 * </p>
	 */
	static final class SSEConnection {

		private final AsyncContext _context;

		private final AtomicBoolean _closed = new AtomicBoolean();

		private volatile boolean _primed;

		SSEConnection(AsyncContext context) {
			_context = context;
		}

		AsyncContext getContext() {
			return _context;
		}

		/**
		 * Whether this connection is no longer written to.
		 */
		boolean isClosed() {
			return _closed.get();
		}

		/**
		 * Marks this connection as no longer written to.
		 */
		void markClosed() {
			_closed.set(true);
		}

		/**
		 * Whether this connection has received its full state, its replay and its numbered
		 * heartbeat, so that events are written to it.
		 */
		boolean isPrimed() {
			return _primed;
		}

		/**
		 * Marks this connection as {@link #isPrimed() primed}.
		 */
		void markPrimed() {
			_primed = true;
		}

		/**
		 * Marks this connection as closed and ends its stream.
		 */
		void close() {
			markClosed();
			AsyncRequestListener.complete(_context);
		}
	}

}
