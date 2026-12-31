/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.Objects;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.scripting.ReactWindowReplay;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.command.DialogScope;
import com.top_logic.layout.view.command.SelectionCommands;
import com.top_logic.util.Resources;

/**
 * An element of the main window - a {@link PanelElement.Config#getDetachable() detachable panel},
 * or any other element that offers it - which the user can show in a browser window of its own
 * and bring back.
 *
 * <p>
 * Detached, the element leaves its {@link Place place}: its content is disposed, and the window
 * builds the element anew in a {@link ViewContext#inWindow(ReactContext) context of its own} that
 * shares the channels of the main window, so the two stay coupled through them. Brought back - by
 * its button in the window, by an entry of the {@link DetachedPanels app-bar menu}, or by closing
 * the window - the window's element is disposed and the content built anew in its place. Only what
 * lives in channels (and what is stored for the user) survives the move; an element holding unsaved
 * changes is not moved before the user saved or discarded them.
 * </p>
 *
 * <p>
 * The window's element and the content in the main window never exist at the same time: they share
 * the channel namespace of the view, in which a channel declared inside the element is registered
 * by either.
 * </p>
 *
 * <p>
 * An element offering it builds its control in the context {@link #context(UIElement, ViewContext)}
 * returns. In that context, {@link #shownIn(UIElement, ViewContext)} tells whether the element is
 * built in a window of its own - it then offers to {@link #dock() go back} - and otherwise
 * {@link #inPlace(UIElement, ViewContext, Supplier, Place)} creates the detachment of the element in
 * its place, whose {@link #detach(int, int)} the element's button calls.
 * </p>
 */
public class ViewDetachment {

	/**
	 * The place of a detachable element in the main window.
	 */
	public interface Place {

		/**
		 * The element is about to leave its place, or to come back to it.
		 *
		 * <p>
		 * Called before anything changes: refused by an exception, the element stays where it is, in
		 * its place or in its window. With a {@link ChannelVetoException}, the whole move is made
		 * once the user has saved or discarded the unsaved changes.
		 * </p>
		 *
		 * <p>
		 * A window the user closed is a fact that cannot be refused. The element is
		 * {@link #comeBack() back} already when this is called; refused with a
		 * {@link ChannelVetoException}, the user is asked, and it is called again whenever unsaved
		 * changes are settled, until it is accepted or the element is detached again. Any other
		 * failure is logged.
		 * </p>
		 *
		 * @param detached
		 *        Whether the element is going to be shown in a window of its own.
		 */
		default void moving(boolean detached) {
			// Nobody has to agree.
		}

		/**
		 * The element is shown in a window of its own: its content is disposed, and the place takes
		 * no room in the layout around it.
		 */
		void leave();

		/**
		 * The element is back: its content is built anew, and the place takes its room again.
		 * Nothing happens for a place that did not leave.
		 */
		void comeBack();
	}

	/** The smallest size of the window opened for an element, in pixels. */
	private static final int MIN_WINDOW_SIZE = 320;

	private final UIElement _element;

	private final ViewContext _origin;

	private final DetachedPanels _panels;

	private final Place _place;

	private final DirtyChannel _dirty;

	private final Supplier<String> _title;

	/**
	 * The title of the element while it is shown in its window, {@code null} for none: taken when
	 * it leaves its place, which it may not know any more afterwards, and {@link #titleChanged(String)
	 * changed} by the element in the window.
	 */
	private String _detachedTitle;

	/**
	 * The window the element is shown in, {@code null} while it is in its place.
	 */
	private String _windowId;

	/**
	 * The element built in the window, {@code null} while none is built.
	 */
	private ReactControl _windowContent;

	/**
	 * What the element built in the window holds unsaved, {@code null} while none is built.
	 */
	private DirtyChannel _windowDirty;

	private boolean _disposed;

	/**
	 * Waits for unsaved changes to be settled, to tell the place that the element came back;
	 * {@code null} while the place knows.
	 */
	private Registration _returnPending;

	private ViewDetachment(UIElement element, ViewContext origin, DetachedPanels panels, Place place,
			Supplier<String> title, DirtyChannel dirty) {
		_element = element;
		_origin = origin;
		_panels = panels;
		_place = place;
		_title = title;
		_dirty = dirty;
	}

	/**
	 * The context to build a detachable element in.
	 *
	 * <p>
	 * Tells the element where it is built - in its place, or in a window of its own - and gives it
	 * a dirty-tracked scope of its own, so that it knows whether it holds unsaved changes before it
	 * moves. Where the element can neither leave its place (outside an {@code <app-shell>}, which
	 * lists the detached elements) nor is built in a window of its own, the given context is
	 * returned.
	 * </p>
	 *
	 * @param element
	 *        The element to build.
	 * @param context
	 *        The context the element is to be built in.
	 * @return The context to build the element in.
	 */
	public static ViewContext context(UIElement element, ViewContext context) {
		ViewDetachment shownIn = context.getScope(ViewDetachment.class);
		if (shownIn != null && shownIn._element != element) {
			shownIn = null;
		}
		DetachedPanels panels = context.getScope(DetachedPanels.class);
		if (shownIn == null && panels == null) {
			// Neither in a window of its own, nor in a place where it could leave for one.
			return context;
		}
		ViewContext result = context
			.withScope(Site.class, new Site(element, context, panels, shownIn))
			// An element of the same configuration in the content is not the one in the window.
			.withScope(ViewDetachment.class, null);
		result.setDirtyChannel(new DirtyChannel(context.getDirtyChannel()));
		return result;
	}

	/**
	 * The detachment whose window the given element is built in.
	 *
	 * <p>
	 * Such an element offers to {@link #dock() go back} instead of opening a window.
	 * </p>
	 *
	 * @param element
	 *        The element being built.
	 * @param context
	 *        The context the element is built in, below the one
	 *        {@link #context(UIElement, ViewContext)} returned.
	 * @return The detachment, {@code null} if the element is not built in a window of its own.
	 */
	public static ViewDetachment shownIn(UIElement element, ViewContext context) {
		Site site = site(element, context);
		if (site == null || site.shownIn() == null) {
			return null;
		}
		ViewDetachment result = site.shownIn();
		result._windowDirty = context.getDirtyChannel();
		return result;
	}

	/**
	 * Creates the detachment of the given element, built in its place.
	 *
	 * <p>
	 * The element calls {@link #detach(int, int)} from its button and {@link #dispose()} when its
	 * control is disposed.
	 * </p>
	 *
	 * @param element
	 *        The element being built.
	 * @param context
	 *        The context the element is built in, below the one
	 *        {@link #context(UIElement, ViewContext)} returned.
	 * @param title
	 *        The title of the element in the language of the current user, for the window and the
	 *        app-bar menu, asked whenever it is needed; it may answer {@code null} or an empty
	 *        string for none.
	 * @param place
	 *        The place of the element.
	 * @return The detachment, {@code null} if the element cannot leave its place here - outside an
	 *         {@code <app-shell>}, or in a window of its own.
	 */
	public static ViewDetachment inPlace(UIElement element, ViewContext context, Supplier<String> title,
			Place place) {
		Site site = site(element, context);
		if (site == null || site.shownIn() != null || site.panels() == null) {
			return null;
		}
		return new ViewDetachment(element, site.origin(), site.panels(), place, title, context.getDirtyChannel());
	}

	private static String nonBlank(String title) {
		return title == null || title.isBlank() ? null : title;
	}

	private static Site site(UIElement element, ViewContext context) {
		Site site = context.getScope(Site.class);
		return site != null && site.element() == element ? site : null;
	}

	/**
	 * The title of the element, in the language of the current user.
	 */
	public String getTitle() {
		String title = _windowId != null ? _detachedTitle : _title.get();
		return title != null && !title.isBlank() ? title
			: Resources.getInstance().getString(I18NConstants.DETACHED_PANEL_UNTITLED);
	}

	/**
	 * Called by the element in the window when its title changed: the window and the entries of the
	 * {@link DetachedPanels app-bar menu} show the new one.
	 *
	 * @param title
	 *        The new title in the language of the current user; {@code null} or empty for none.
	 */
	public void titleChanged(String title) {
		String windowId = _windowId;
		if (windowId == null) {
			return;
		}
		String newTitle = nonBlank(title);
		if (Objects.equals(newTitle, _detachedTitle)) {
			return;
		}
		_detachedTitle = newTitle;
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (registry != null) {
			registry.setWindowTitle(windowId, getTitle());
		}
		_panels.titleChanged(this);
	}

	/**
	 * Whether the element is shown in a window of its own.
	 */
	public boolean isDetached() {
		return _windowId != null;
	}

	/**
	 * Shows the element in a browser window of its own.
	 *
	 * <p>
	 * An element holding unsaved changes asks the user to save or discard them first, and so does a
	 * place whose {@link Place#moving(boolean) move} touches unsaved changes elsewhere; no window is
	 * opened before. An element shown in a window already brings that window to the front.
	 * </p>
	 *
	 * @param width
	 *        The width of the element in pixels as displayed, for the size of the window;
	 *        {@code 0} if unknown.
	 * @param height
	 *        The height of the element in pixels as displayed, for the size of the window;
	 *        {@code 0} if unknown.
	 */
	public void detach(int width, int height) {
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
		try {
			_place.moving(true);
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(() -> detach(width, height));
		}
		if (_disposed || _windowId != null) {
			// Decided by who was told of the move.
			return;
		}
		returnTold();
		_detachedTitle = nonBlank(_title.get());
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
		_place.leave();
		_panels.add(this);
	}

	/**
	 * Brings the window of the element to the front.
	 */
	public void focus() {
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		if (_windowId != null && registry != null) {
			registry.focusWindow(_windowId);
		}
	}

	/**
	 * Brings the element back to its place and closes its window.
	 *
	 * <p>
	 * An element holding unsaved changes in its window asks the user to save or discard them first,
	 * and so does a place whose {@link Place#moving(boolean) move} touches unsaved changes
	 * elsewhere; the window stays open until then.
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
		ReactWindowRegistry registry = _origin.getWindowRegistry();
		try {
			inMainWindow(registry, () -> _place.moving(false));
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(this::dock);
		}
		if (!windowId.equals(_windowId)) {
			// Decided by who was told of the move.
			return;
		}
		_windowId = null;
		if (registry != null) {
			// Disposes the element of the window, before it is built anew in the main window.
			registry.closeWindow(windowId);
		}
		TeardownScope.run(() -> {
			disposeWindowContent();
			inMainWindow(registry, this::restore);
		});
	}

	/**
	 * Builds the element in its window.
	 */
	private ReactControl createWindowContent(ReactContext windowContext, Object model) {
		// A window built anew - after its content was discarded - replaces the element it built before.
		disposeWindowContent();
		ViewContext context = _origin.inWindow(windowContext)
			// The window has no area to maximize into, and the element is detached there already.
			.withScope(ReactMaximizeRootControl.class, null)
			.withScope(DetachedPanels.class, null)
			// In the window, the element is no part of the list it was taken from.
			.withScope(SelectionCommands.class, null)
			// Nor of the dialog, which does not cover anything in the window.
			.withScope(DialogScope.class, null)
			.withScope(ViewDetachment.class, this);
		ReactControl result = ViewUnitControl.create(context, ctx -> (ReactControl) ctx.createControl(_element));
		_windowContent = result;
		return result;
	}

	/**
	 * The window of the element was closed, by the user or because its page went away: the element
	 * comes back to its place. The window is gone, so nobody is asked before.
	 */
	private void windowClosed() {
		if (_windowId == null) {
			// Brought back already.
			return;
		}
		_windowId = null;
		// The element of the window is disposed only after this callback, but shares the channel
		// namespace with the content built anew in the main window.
		TeardownScope.run(() -> {
			disposeWindowContent();
			inMainWindow(_origin.getWindowRegistry(), () -> {
				restore();
				tellReturn();
			});
		});
	}

	/**
	 * Tells the place that the element came back. Where that touches unsaved changes, the user is
	 * asked about them; who keeps them is not asked again, the place is told once they are settled.
	 */
	private void tellReturn() {
		try {
			_place.moving(false);
		} catch (ChannelVetoException ex) {
			DirtyChannel dirty = _origin.getDirtyChannel();
			if (dirty != null && _returnPending == null) {
				_returnPending = dirty.root().addSettledListener(this::retellReturn);
			}
			DirtyConfirmDialogControl.openDialog(_origin, ex.withContinuation(this::continueReturn));
			return;
		}
		returnTold();
	}

	private void continueReturn() {
		if (!_disposed && _windowId == null) {
			tellReturn();
		}
	}

	/**
	 * Tells the place once more, when what settled the unsaved changes is complete: a form reports
	 * them settled while it still ends its edit.
	 */
	private void retellReturn() {
		DeliveryScope.afterInteraction(() -> inMainWindow(_origin.getWindowRegistry(), () -> {
			if (_returnPending == null) {
				return;
			}
			try {
				_place.moving(false);
			} catch (ChannelVetoException ex) {
				// Other unsaved changes are left.
				return;
			} catch (RuntimeException ex) {
				// Refused for good. Whoever settled the changes has nothing to do with it.
				Logger.error("The place of a detached element refuses its return.", ex, ViewDetachment.class);
			}
			returnTold();
		}));
	}

	private void returnTold() {
		if (_returnPending != null) {
			_returnPending.dispose();
			_returnPending = null;
		}
	}

	/**
	 * The browser refused to open the window of the element: the user learns why the element stays.
	 *
	 * <p>
	 * The window is closed afterwards, which brings the element back.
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
	 * Runs the given action in the context of the main window: the request bringing the element back
	 * may serve its window.
	 */
	private void inMainWindow(ReactWindowRegistry registry, Runnable action) {
		if (registry == null || !ReactWindowReplay.inWindow(registry, _origin.getWindowName(), action)) {
			action.run();
		}
	}

	/**
	 * Builds the element anew in its place.
	 */
	private void restore() {
		_panels.remove(this);
		_place.comeBack();
	}

	/**
	 * The element in the main window is disposed: its window goes as well.
	 */
	public void dispose() {
		_disposed = true;
		returnTold();
		_panels.remove(this);
		String windowId = _windowId;
		_windowId = null;
		if (windowId == null) {
			return;
		}
		TeardownScope.run(() -> {
			disposeWindowContent();
			ReactWindowRegistry registry = _origin.getWindowRegistry();
			if (registry == null) {
				return;
			}
			try {
				registry.closeWindow(windowId);
			} catch (RuntimeException ex) {
				// The element is disposed with its window, e.g. when the session ends: nothing to show.
				Logger.warn("Failed to close the window of a detached element.", ex, ViewDetachment.class);
			}
		});
	}

	/**
	 * Where a detachable element is built.
	 *
	 * @param element
	 *        The element the site is meant for; an element in its content ignores it.
	 * @param origin
	 *        The context the element is built in.
	 * @param panels
	 *        The detached elements of the application shell, {@code null} in a window of its own.
	 * @param shownIn
	 *        The detachment whose window the element is built in, {@code null} in its place.
	 */
	private record Site(UIElement element, ViewContext origin, DetachedPanels panels, ViewDetachment shownIn) {
		// Pure data.
	}

}
