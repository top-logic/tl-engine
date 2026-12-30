/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.impl.ModelChangeSummary;

/**
 * The server-side state of a single browser window.
 *
 * <p>
 * Holds everything that lives as long as the window does: the {@link #getQueue() update queue} its
 * client is served from, the {@link #getOrCreateModelScope() model scope} its controls observe, and
 * the {@link #getRootControl() control tree} it currently displays. A programmatically opened window
 * additionally brings the {@link #getControlProvider() provider} that builds its content, the
 * {@link #getModel() model} to build it from and its display {@link #getOptions() options}; a window
 * the browser opened by itself has none of those.
 * </p>
 */
public class WindowEntry {

	private final String _windowId;

	private final String _openerWindowId;

	private final ReactControlProvider _controlProvider;

	private final Object _model;

	private volatile ReactControl _rootControl;

	private final WindowOptions _options;

	private final Runnable _closeCallback;

	private volatile Runnable _blockedCallback;

	private boolean _connected;

	private final SSEUpdateQueue _queue;

	private volatile GlobalModelEventForwarder _modelScope;

	/**
	 * Whether the window was torn down and its model scope released.
	 *
	 * @see #releaseModelScope()
	 */
	private boolean _modelScopeReleased;

	/**
	 * When the window's page was reported as unloaded, or {@code 0} while it is displayed.
	 *
	 * @see #markUnloaded()
	 */
	private volatile long _unloadedAt;

	/**
	 * The token of the page the window currently displays, or {@code null} while none was rendered.
	 *
	 * @see #getPageLoad()
	 */
	private volatile String _pageLoad;

	/**
	 * Whether the tree this entry holds must be replaced instead of being rendered again.
	 *
	 * @see #requestRebuild()
	 */
	private volatile boolean _rebuildRequested;

	/**
	 * Whether the {@link #_rebuildRequested requested} rebuild throws away unsaved changes.
	 *
	 * @see #isUnsavedDiscarded()
	 */
	private volatile boolean _unsavedDiscarded;

	/**
	 * @see #getFocusCount()
	 */
	private final AtomicInteger _focusCount = new AtomicInteger();

	/**
	 * Creates a new {@link WindowEntry} with a control provider and model.
	 *
	 * @param windowId
	 *        The unique ID for this window.
	 * @param openerWindowId
	 *        The window ID of the opener.
	 * @param controlProvider
	 *        The factory that creates the control tree for this window.
	 * @param model
	 *        The model passed to the factory.
	 * @param options
	 *        The window display options.
	 * @param closeCallback
	 *        Optional callback invoked when the window is closed, or null.
	 */
	public WindowEntry(String windowId, String openerWindowId, ReactControlProvider controlProvider,
			Object model, WindowOptions options, Runnable closeCallback) {
		_windowId = windowId;
		_openerWindowId = openerWindowId;
		_controlProvider = controlProvider;
		_model = model;
		_options = options;
		_closeCallback = closeCallback;
		_queue = new SSEUpdateQueue();
		_queue.setWindowName(windowId);
	}

	/**
	 * Creates a new {@link WindowEntry} without a control provider.
	 *
	 * @param windowId
	 *        The unique ID for this window.
	 * @param openerWindowId
	 *        The window ID of the opener.
	 * @param options
	 *        The window display options.
	 * @param closeCallback
	 *        Optional callback invoked when the window is closed, or null.
	 */
	public WindowEntry(String windowId, String openerWindowId, WindowOptions options,
			Runnable closeCallback) {
		this(windowId, openerWindowId, null, null, options, closeCallback);
	}

	/** The unique ID for this window. */
	public String getWindowId() {
		return _windowId;
	}

	/** The window ID of the opener. */
	public String getOpenerWindowId() {
		return _openerWindowId;
	}

	/** The control tree for this window. */
	public ReactControl getRootControl() {
		return _rootControl;
	}

	/**
	 * Sets the control tree for this window.
	 *
	 * <p>
	 * The tree handed over is the one this window displays from now on, so it answers a
	 * {@link #requestRebuild() requested rebuild}: the mark is cleared.
	 * </p>
	 */
	public void setRootControl(ReactControl rootControl) {
		_rootControl = rootControl;
		_rebuildRequested = false;
		_unsavedDiscarded = false;
	}

	/** The factory that creates the control tree for this window. */
	public ReactControlProvider getControlProvider() {
		return _controlProvider;
	}

	/** The model passed to the factory. */
	public Object getModel() {
		return _model;
	}

	/** The window display options. */
	public WindowOptions getOptions() {
		return _options;
	}

	/** Optional callback invoked when the window is closed, or null. */
	public Runnable getCloseCallback() {
		return _closeCallback;
	}

	/**
	 * Callback invoked when the browser refused to open the window, e.g. because of a pop-up
	 * blocker, or {@code null}.
	 *
	 * <p>
	 * The callback runs before the window is {@link ReactWindowRegistry#windowClosed(String)
	 * closed}, so the {@link #getCloseCallback() close callback} follows it.
	 * </p>
	 *
	 * @see ReactWindowRegistry#windowBlocked(String)
	 */
	public Runnable getBlockedCallback() {
		return _blockedCallback;
	}

	/**
	 * @see #getBlockedCallback()
	 */
	public void setBlockedCallback(Runnable blockedCallback) {
		_blockedCallback = blockedCallback;
	}

	/**
	 * The queue delivering events to this window's client.
	 *
	 * <p>
	 * Created with the window and shut down when it is torn down, so a queue never outlives the window
	 * it belongs to.
	 * </p>
	 */
	public SSEUpdateQueue getQueue() {
		return _queue;
	}

	/**
	 * The sub-session this window displays, or {@code null} if it displays none.
	 *
	 * <p>
	 * A window displays the sub-session its session context holds under the window's name, once its
	 * page was served, see {@link SSEUpdateQueue#getWindowSubSession()}. A tree rendered for no
	 * browser window in a sub-session borrowed from a window - a view rendered headlessly to check
	 * it - does not make that sub-session one of another window.
	 * </p>
	 */
	public TLSubSessionContext getSubSession() {
		return _queue.getWindowSubSession();
	}

	/**
	 * The {@link ModelScope} this window's controls observe, created on first access.
	 *
	 * <p>
	 * Each window gets its own {@link GlobalModelEventForwarder} with an independent update-chain
	 * cursor, so events synthesized for one window are not dispatched to another.
	 * </p>
	 *
	 * <p>
	 * A window whose scope was {@link #releaseModelScope() released} answers a released scope: it
	 * accepts listeners but delivers no events to them and holds no cursor on the update chain. A
	 * caller still holding the entry of a torn-down window therefore cannot make it observe the model
	 * again.
	 * </p>
	 */
	public synchronized ModelScope getOrCreateModelScope() {
		if (_modelScope == null) {
			_modelScope = GlobalModelEventForwarder.createForWindow();
			if (_modelScopeReleased) {
				_modelScope.release();
			}
		}
		return _modelScope;
	}

	/**
	 * Releases the {@link #getOrCreateModelScope() model scope} of this window, which is what a
	 * torn-down window does.
	 *
	 * <p>
	 * The scope gives up its cursor on the update chain of the knowledge base, so that no commit made
	 * after the teardown is kept in memory on behalf of this window, whoever still references the
	 * scope. A released scope delivers no events anymore. Safe to call for a window that never created
	 * a scope, and more than once.
	 * </p>
	 */
	public synchronized void releaseModelScope() {
		_modelScopeReleased = true;
		GlobalModelEventForwarder forwarder = _modelScope;
		if (forwarder != null) {
			forwarder.release();
		}
	}

	/**
	 * Synthesizes the model events pending for this window, if it observes the model at all.
	 */
	public void synthesizeModelEvents() {
		GlobalModelEventForwarder forwarder = _modelScope;
		if (forwarder != null) {
			forwarder.synthesizeModelEvents();
		}
	}

	/**
	 * Whether the summarized change reaches a listener of this window's
	 * {@link #getOrCreateModelScope() model scope}.
	 *
	 * <p>
	 * A window that has not created its scope observes nothing and is not affected; the scope is not
	 * created by asking. May be called from any thread, see
	 * {@link GlobalModelEventForwarder#isAffectedBy(ModelChangeSummary)}.
	 * </p>
	 *
	 * @param change
	 *        The change built with {@link GlobalModelEventForwarder#configuredSettings()}.
	 */
	public boolean isAffectedBy(ModelChangeSummary change) {
		GlobalModelEventForwarder forwarder = _modelScope;
		return forwarder != null && forwarder.isAffectedBy(change);
	}

	/**
	 * The number of times the client was asked to focus the window.
	 *
	 * @see ReactWindowRegistry#windowClosed(String, int)
	 */
	public int getFocusCount() {
		return _focusCount.get();
	}

	/**
	 * Counts another request to focus the window.
	 *
	 * @return The {@link #getFocusCount() number} of the request.
	 */
	int nextFocus() {
		return _focusCount.incrementAndGet();
	}

	/**
	 * Records that the window's page was unloaded, which is also what a reload does.
	 *
	 * @see #getUnloadedAt()
	 */
	public void markUnloaded() {
		_unloadedAt = System.currentTimeMillis();
	}

	/**
	 * Records that the window is displaying a page again.
	 */
	public void markDisplayed() {
		_unloadedAt = 0;
	}

	/**
	 * When the window's page was reported as unloaded, or {@code 0} while it is displayed.
	 *
	 * <p>
	 * A reload reports an unload as well, so this only says that nothing is displayed right now - not
	 * that the window is gone. How long that is tolerated is the registry's decision.
	 * </p>
	 */
	public long getUnloadedAt() {
		return _unloadedAt;
	}

	/**
	 * The token of the page the window currently displays, or {@code null} while none was rendered.
	 *
	 * <p>
	 * Each rendering of the window's page is issued a token of its own, which the page reports back
	 * when it is unloaded. It tells the report of the page on the screen apart from the report of a
	 * page that was already replaced: the unload of a reloaded page may arrive only after the reload
	 * has rendered the page that replaces it.
	 * </p>
	 *
	 * @see ReactWindowRegistry#issuePageLoad(String)
	 * @see ReactWindowRegistry#windowUnloaded(String, String)
	 */
	public String getPageLoad() {
		return _pageLoad;
	}

	/**
	 * Sets the token of the page the window displays from now on.
	 *
	 * @see #getPageLoad()
	 */
	public void setPageLoad(String pageLoad) {
		_pageLoad = pageLoad;
	}

	/**
	 * Demands that the tree this entry holds is replaced rather than rendered again.
	 *
	 * <p>
	 * The tree is built from the state of the session it belongs to - the personal configuration
	 * above all - and keeps what it read from that state in its controls. Once that state is gone,
	 * rendering the tree again would put it back on the screen and write it out once more, so the
	 * window is told to reload and this mark tells the renderer of that reload to build the page from
	 * scratch: it disposes the tree found here and installs the replacement through
	 * {@link #setRootControl(ReactControl)}, which clears the mark again.
	 * </p>
	 *
	 * @implNote Nothing is disposed here. The tree is torn down by whoever renders the window next,
	 *           which owns the request thread and the interaction the disposal needs; the caller
	 *           typically runs inside the very tree it asks to be replaced.
	 *
	 * @see #isRebuildRequested()
	 * @see #requestRebuildKeepingUnsaved()
	 */
	public void requestRebuild() {
		_unsavedDiscarded = true;
		_rebuildRequested = true;
	}

	/**
	 * Demands that the tree this entry holds is replaced, as {@link #requestRebuild()} does, but only
	 * once the user has decided about the unsaved changes it holds.
	 *
	 * <p>
	 * For a tree that is outdated but still valid, such as one displayed in the former language of
	 * the user. Until the user has decided, the tree is rendered again and the demand stays.
	 * </p>
	 *
	 * @see #isUnsavedDiscarded()
	 */
	public void requestRebuildKeepingUnsaved() {
		_rebuildRequested = true;
	}

	/**
	 * Whether the {@link #getRootControl() tree} this entry holds has to be disposed and replaced by a
	 * freshly built one instead of being rendered again.
	 *
	 * @see #requestRebuild()
	 */
	public boolean isRebuildRequested() {
		return _rebuildRequested;
	}

	/**
	 * Whether the {@link #isRebuildRequested() requested} rebuild replaces the tree whatever unsaved
	 * changes it holds, without asking the user about them.
	 *
	 * @see #requestRebuild()
	 * @see #requestRebuildKeepingUnsaved()
	 */
	public boolean isUnsavedDiscarded() {
		return _unsavedDiscarded;
	}

	/** Whether the browser window has connected via SSE. */
	public boolean isConnected() {
		return _connected;
	}

	/** Marks this window as connected. */
	public void markConnected() {
		_connected = true;
	}
}
