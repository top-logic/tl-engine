/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.routing;

import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.overlay.CoveringDialogs;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.protocol.RouteResumeEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;

/**
 * Handling of a URL the display refuses to take up.
 *
 * <p>
 * The browser has moved to a URL by itself - over the back and forward buttons, or over an address
 * the user typed - and the display does not follow: a page holding unsaved changes refuses to be
 * left ({@link ChannelVetoException}), or the URL cannot be resolved at all. The display keeps the
 * page it shows, and the client is to show the address of that page again. Where unsaved changes
 * refused the URL, the user is asked what is to become of them, and the client makes the refused
 * move again once they answered.
 * </p>
 *
 * <p>
 * A move of the browser {@link #leavesPage(RouteManager, String) leaves the page} together with the
 * dialogs opened on it: unsaved input in an open dialog refuses the move like a form of the page
 * does ({@link #refuseForDialogs(SSEUpdateQueue)}), and once the move is taken up, the dialogs are
 * closed ({@link #closeDialogs(SSEUpdateQueue)}). A move started by a command of the application is
 * no move of the browser: whether it leads to a place the {@link CoveringDialogs dialogs cover}, so
 * that they are to be closed, is up to that command.
 * </p>
 */
public class RefusedNavigation {

	private RefusedNavigation() {
		// Static utility.
	}

	/**
	 * Ends the adoption of a URL the display does not take up, and answers with the URL of the page
	 * the display is left on.
	 *
	 * <p>
	 * The client shows the URL that was not reached, so it is to be told the address of the page it
	 * is left on instead - by the caller, together with the refusal. That address is what the
	 * {@link RouteManager} records as shown from now on, without which the user's next navigation
	 * would be reported as a replacement of it rather than as a history entry.
	 * </p>
	 *
	 * @return The URL of the page the display keeps.
	 *
	 * @see RouteManager#cancelAdoption()
	 */
	public static String restoreUrl(RouteManager routeManager) {
		routeManager.cancelAdoption();

		return routeManager.currentUrl();
	}

	/**
	 * Whether the browser moving to the given URL leaves the page the display shows.
	 *
	 * <p>
	 * Any URL other than the one the client {@link RouteManager#shownUrl() shows} leaves the page,
	 * also one leading to another route of the same view. A reload of the URL shown stays on the
	 * page: it keeps the dialogs open and asks nothing about their input.
	 * </p>
	 *
	 * <p>
	 * The URL is compared with the one the client was told rather than with the one the display
	 * {@link RouteManager#currentUrl() composes}: a reloaded page has its tree detached by the
	 * unload of the old page, and a detached tree composes no URL.
	 * </p>
	 *
	 * @param routeManager
	 *        The route manager of the window, before the URL is handed to it.
	 * @param url
	 *        The URL the browser moved to (without leading slash, with the page path and the query
	 *        string).
	 */
	public static boolean leavesPage(RouteManager routeManager, String url) {
		return !url.equals(routeManager.shownUrl());
	}

	/**
	 * Refuses a move of the browser that {@link #leavesPage(RouteManager, String) leaves the page}
	 * while a dialog opened on it holds unsaved changes.
	 *
	 * <p>
	 * Called before the URL is taken up, so that the refusal is handled exactly like the veto of a
	 * form of the page, and leaves the display as it is.
	 * </p>
	 *
	 * @param queue
	 *        The update queue of the window.
	 * @throws ChannelVetoException
	 *         If an open dialog of the window {@link DialogManager#dirtyHandlers() holds unsaved
	 *         changes}, naming their handlers.
	 */
	public static void refuseForDialogs(SSEUpdateQueue queue) throws ChannelVetoException {
		DialogManager dialogManager = queue.getDialogManager();
		if (dialogManager == null) {
			return;
		}
		List<StateHandler> dirty = dialogManager.dirtyHandlers();
		if (!dirty.isEmpty()) {
			// The browser makes the move again once the user has decided, see askAndResume().
			throw new ChannelVetoException(dirty, () -> {
				// Nothing to retry on the server.
			});
		}
	}

	/**
	 * Closes the dialogs of the page a move of the browser has left.
	 *
	 * <p>
	 * Every {@link DialogHandle#isClosable() closable} dialog is cancelled, whether it holds input or
	 * not: what it was opened on is no longer displayed.
	 * </p>
	 *
	 * @param queue
	 *        The update queue of the window.
	 */
	public static void closeDialogs(SSEUpdateQueue queue) {
		DialogManager dialogManager = queue.getDialogManager();
		if (dialogManager != null) {
			CoveringDialogs.ofPage(dialogManager).close();
		}
	}

	/**
	 * Asks the user about the unsaved changes that refused a URL, and lets the client make the
	 * refused move again once they answered.
	 *
	 * <p>
	 * The move belongs to the browser: the client knows whether the URL is an entry of its history
	 * to travel to or an address to move to, and the display then takes it up like any other move of
	 * the user. Reaching the URL from the server instead would leave a second history entry for a page
	 * the history already holds. The client is told how to make the move by the given
	 * {@link RouteResumeEvent}: the displayed tree takes up the URL, or the URL
	 * {@link RouteResumeEvent#isLoad() loads} a page of its own - another view file, for instance,
	 * which replaces the tree once nothing in it is left unsaved.
	 * </p>
	 *
	 * <p>
	 * The event is enqueued from the dialog button the user pressed and reaches the client when that
	 * command's interaction closes. Where the user cancels, nothing is sent and the display stays as
	 * it is.
	 * </p>
	 *
	 * <p>
	 * Once the user saved or discarded, the dialogs of the page are {@link #closeDialogs(SSEUpdateQueue)
	 * closed} right away: their input is settled, and a dialog whose input was discarded has nothing
	 * left to display, also when the resumed move is refused again by a form of the page.
	 * </p>
	 *
	 * <p>
	 * The question replaces one that is still {@link SSEUpdateQueue#getPendingQuestion() open} about
	 * an earlier move: a reload keeps the dialogs of the page, and only the last move is the one the
	 * user wants to make.
	 * </p>
	 *
	 * @param queue
	 *        The update queue of the window whose display refused the URL.
	 * @param veto
	 *        The refusal, naming the handlers of the unsaved changes. The unsaved changes of the open
	 *        dialogs, which the move would close, are asked about together with them.
	 * @param resume
	 *        The event telling the client to make the refused move again.
	 */
	public static void askAndResume(SSEUpdateQueue queue, ChannelVetoException veto, SSEEvent resume) {
		DialogManager dialogManager = queue.getDialogManager();
		ReactControl root = queue.getRootControl();
		ReactContext context = root != null ? root.getReactContext() : null;
		if (dialogManager == null || context == null) {
			Logger.warn("Nothing can ask about the unsaved changes refusing a move of the browser, which is"
				+ " therefore not made: " + resume, RefusedNavigation.class);
			return;
		}

		// The move would close the dialogs, so their unsaved changes are asked about as well - each
		// handler once, also one of a dialog that is bound to the page and vetoed the move itself.
		List<StateHandler> handlers =
			List.copyOf(CoveringDialogs.ofPage(dialogManager).dirtyHandlersWith(veto.getDirtyHandlers()));

		closePendingQuestion(queue);

		DialogHandle question = DirtyConfirmDialogControl.openQuestion(context, dialogManager, handlers, () -> {
			// The user decided to leave the page: a dialog whose input was saved or discarded has
			// nothing left to show, and must not stay behind should the move be refused once more.
			// A dialog that fails to close does not keep the browser from moving on.
			TeardownScope.run(() -> {
				closeDialogs(queue);
				queue.enqueue(resume);
			});
		}, null);
		queue.setPendingQuestion(question);
	}

	/**
	 * Closes the question about an earlier move. A failure is logged and does not keep the question
	 * about the current move from being asked.
	 */
	private static void closePendingQuestion(SSEUpdateQueue queue) {
		DialogHandle pending = queue.getPendingQuestion();
		if (pending == null) {
			return;
		}
		try {
			pending.close(DialogResult.cancelled());
		} catch (RuntimeException | Error ex) {
			Logger.error("Failed to close the question about an earlier move of the browser.", ex,
				RefusedNavigation.class);
		}
	}

}
