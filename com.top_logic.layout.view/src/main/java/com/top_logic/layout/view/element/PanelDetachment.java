/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.scripting.ReactWindowReplay;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.util.Resources;

/**
 * A {@link PanelElement.Config#getDetachable() detachable} panel of the main window, which the user
 * can show in a browser window of its own and bring back.
 *
 * <p>
 * Detached, the panel leaves its place: its content is disposed, and the window builds the panel
 * anew in a {@link ViewContext#inWindow(ReactContext) context of its own} that shares the channels
 * of the main window, so the two stay coupled through them. Brought back - by its button in the
 * window, by an entry of the {@link DetachedPanels app-bar menu}, or by closing the window - the
 * window's panel is disposed and the content built anew in its place. Only what lives in channels
 * (and what is stored for the user) survives the move; a panel holding unsaved changes is not moved
 * before the user saved or discarded them.
 * </p>
 *
 * <p>
 * The window's panel and the content in the main window never exist at the same time: they share
 * the channel namespace of the view, in which a channel declared inside the panel is registered by
 * either.
 * </p>
 */
public class PanelDetachment {

	/** The smallest size of the window opened for a panel, in pixels. */
	private static final int MIN_WINDOW_SIZE = 320;

	private final PanelElement _element;

	private final ViewContext _origin;

	private final DetachedPanels _panels;

	private final ReactPanelControl _panel;

	private final Supplier<ReactControl> _body;

	private final DirtyChannel _dirty;

	private final String _title;

	/**
	 * The window the panel is shown in, {@code null} while it is in its place.
	 */
	private String _windowId;

	/**
	 * The panel built in the window, {@code null} while none is built.
	 */
	private ReactControl _windowContent;

	/**
	 * What the panel built in the window holds unsaved, {@code null} while none is built.
	 */
	private DirtyChannel _windowDirty;

	/**
	 * Creates a {@link PanelDetachment} and offers detaching in the given panel.
	 *
	 * @param element
	 *        The panel element, built anew in the window.
	 * @param origin
	 *        The context the panel was built in, in the main window.
	 * @param panels
	 *        The detached panels of the application shell.
	 * @param panel
	 *        The panel control in the main window.
	 * @param title
	 *        The title of the panel, for the window and the app-bar menu; {@code null} or empty for
	 *        none.
	 * @param body
	 *        Builds the body of the panel anew in the main window.
	 * @param dirty
	 *        What the panel holds unsaved in the main window.
	 */
	PanelDetachment(PanelElement element, ViewContext origin, DetachedPanels panels, ReactPanelControl panel,
			String title, Supplier<ReactControl> body, DirtyChannel dirty) {
		_element = element;
		_origin = origin;
		_panels = panels;
		_panel = panel;
		_title = title == null || title.isBlank() ? null : title;
		_body = body;
		_dirty = dirty;
		panel.setPopOutHandler(this::detach);
		panel.addCleanupAction(this::dispose);
	}

	/**
	 * The panel element shown.
	 */
	PanelElement getElement() {
		return _element;
	}

	/**
	 * The title of the panel, in the language of the current user.
	 */
	public String getTitle() {
		return _title != null ? _title : Resources.getInstance().getString(I18NConstants.DETACHED_PANEL_UNTITLED);
	}

	/**
	 * Whether the panel is shown in a window of its own.
	 */
	public boolean isDetached() {
		return _windowId != null;
	}

	/**
	 * Shows the panel in a browser window of its own.
	 *
	 * <p>
	 * A panel holding unsaved changes asks the user to save or discard them first.
	 * </p>
	 *
	 * @param width
	 *        The width of the panel in pixels as displayed, for the size of the window; {@code 0} if
	 *        unknown.
	 * @param height
	 *        The height of the panel in pixels as displayed, for the size of the window; {@code 0}
	 *        if unknown.
	 */
	void detach(int width, int height) {
		if (_windowId != null) {
			focus();
			return;
		}
		if (_dirty.hasDirtyHandlers()) {
			throw new ChannelVetoException(_dirty.getDirtyHandlers(), () -> detach(width, height));
		}
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (registry == null) {
			return;
		}
		WindowOptions options = new WindowOptions()
			.setTitle(getTitle())
			.setCloseWithOpener(true);
		if (width > 0) {
			options.setWidth(Math.max(MIN_WINDOW_SIZE, width));
		}
		if (height > 0) {
			options.setHeight(Math.max(MIN_WINDOW_SIZE, height));
		}
		String windowId = registry.openWindow(_origin, this::createWindowContent, null, options, this::windowClosed);
		_windowId = windowId;
		WindowEntry window = registry.getWindow(windowId);
		if (window != null) {
			window.setBlockedCallback(this::windowBlocked);
		}

		// Hidden first, so that the client never shows the panel without its content.
		_panel.setDetached(true);
		ReactControl body = _panel.getChild();
		_panel.setChild(null);
		if (body != null) {
			ContentControls.retire(body);
		}
		_panels.add(this);
	}

	/**
	 * Brings the window of the panel to the front.
	 */
	public void focus() {
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (_windowId != null && registry != null) {
			registry.focusWindow(_windowId);
		}
	}

	/**
	 * Brings the panel back to its place and closes its window.
	 *
	 * <p>
	 * A panel holding unsaved changes in its window asks the user to save or discard them first.
	 * </p>
	 */
	public void dock() {
		String windowId = _windowId;
		if (windowId == null) {
			return;
		}
		if (_windowDirty != null && _windowDirty.hasDirtyHandlers()) {
			throw new ChannelVetoException(_windowDirty.getDirtyHandlers(), this::dock);
		}
		_windowId = null;
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (registry != null) {
			// Disposes the panel of the window, before it is built anew in the main window.
			registry.closeWindow(windowId);
		}
		disposeWindowContent();
		restoreInMainWindow(registry);
	}

	/**
	 * Builds the panel in its window.
	 */
	private ReactControl createWindowContent(ReactContext windowContext, Object model) {
		// A window built anew - after its content was discarded - replaces the panel it built before.
		disposeWindowContent();
		ViewContext context = _origin.inWindow(windowContext)
			// The window has no area to maximize into, and the panel is detached there already.
			.withScope(ReactMaximizeRootControl.class, null)
			.withScope(DetachedPanels.class, null)
			.withScope(PanelDetachment.class, this);
		ReactControl result = ViewUnitControl.create(context, ctx -> (ReactControl) ctx.createControl(_element));
		_windowContent = result;
		return result;
	}

	/**
	 * Called for the panel built in the window, with what it holds unsaved.
	 */
	void windowPanelBuilt(DirtyChannel dirty) {
		_windowDirty = dirty;
	}

	/**
	 * The window of the panel was closed, by the user or because its page went away: the panel
	 * comes back to its place.
	 */
	private void windowClosed() {
		if (_windowId == null) {
			// Brought back already.
			return;
		}
		_windowId = null;
		// The panel of the window is disposed only after this callback, but shares the channel
		// namespace with the content built anew in the main window.
		disposeWindowContent();
		restoreInMainWindow(_origin.getWindowRegistry());
	}

	/**
	 * The browser refused to open the window of the panel: the user learns why the panel stays.
	 *
	 * <p>
	 * The window is closed afterwards, which brings the panel back.
	 * </p>
	 */
	private void windowBlocked() {
		ErrorSink errorSink = _origin.getErrorSink();
		if (errorSink != null) {
			errorSink.showWarning(Fragments.message(I18NConstants.DETACH_WINDOW_BLOCKED));
		}
	}

	private void disposeWindowContent() {
		ReactControl content = _windowContent;
		_windowContent = null;
		_windowDirty = null;
		if (content != null) {
			content.cleanupTree();
		}
	}

	/**
	 * Builds the panel anew in its place, in the context of the main window: the request bringing it
	 * back may serve its window.
	 */
	private void restoreInMainWindow(ReactWindowRegistry registry) {
		if (registry == null || !ReactWindowReplay.inWindow(registry, _origin.getWindowName(), this::restore)) {
			restore();
		}
	}

	private void restore() {
		_panels.remove(this);
		if (!_panel.isDetached()) {
			return;
		}
		_panel.setChild(_body.get());
		_panel.setDetached(false);
	}

	/**
	 * The panel in the main window is disposed: its window goes as well.
	 */
	private void dispose() {
		_panels.remove(this);
		String windowId = _windowId;
		_windowId = null;
		if (windowId == null) {
			return;
		}
		disposeWindowContent();
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (registry == null) {
			return;
		}
		try {
			registry.closeWindow(windowId);
		} catch (RuntimeException ex) {
			// The panel is disposed with its window, e.g. when the session ends: nothing to show.
			Logger.warn("Failed to close the window of a detached panel.", ex, PanelDetachment.class);
		}
	}

}
