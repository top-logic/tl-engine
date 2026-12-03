/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.routing;

import com.top_logic.basic.Logger;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.protocol.RouteResumeEvent;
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
	 * Asks the user about the unsaved changes that refused a URL, and lets the client make the
	 * refused move again once they answered.
	 *
	 * <p>
	 * The move belongs to the browser: the client knows whether the URL is an entry of its history
	 * to travel to or an address to move to, and the display then takes it up like any other move of
	 * the user. Reaching the URL from the server instead would leave a second history entry for a page
	 * the history already holds.
	 * </p>
	 *
	 * <p>
	 * The {@link RouteResumeEvent} is enqueued from the dialog button the user pressed and reaches
	 * the client when that command's interaction closes. Where the user cancels, nothing is sent and
	 * the display stays as it is.
	 * </p>
	 *
	 * @param queue
	 *        The update queue of the window whose display refused the URL.
	 * @param url
	 *        The refused URL (without leading slash, with the page path and the query string).
	 * @param veto
	 *        The refusal, naming the handlers of the unsaved changes.
	 */
	public static void askAndResume(SSEUpdateQueue queue, String url, ChannelVetoException veto) {
		DialogManager dialogManager = queue.getDialogManager();
		ReactControl root = queue.getRootControl();
		ReactContext context = root != null ? root.getReactContext() : null;
		if (dialogManager == null || context == null) {
			Logger.warn("Nothing can ask about the unsaved changes refusing url '" + url
				+ "', which is therefore not reached.", RefusedNavigation.class);
			return;
		}

		DirtyConfirmDialogControl.openDialog(context, dialogManager, veto.getDirtyHandlers(),
			() -> queue.enqueue(RouteResumeEvent.create().setUrl(url)), null);
	}

}
