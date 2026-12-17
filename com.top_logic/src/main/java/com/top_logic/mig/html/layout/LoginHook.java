/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.mig.html.layout;

import com.top_logic.layout.internal.SubsessionHandler;

/**
 * Plugin to execute some action when a user logged in.
 * 
 * @implNote The plugin is executed when the {@link MainLayout} is initialized.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public interface LoginHook {

	/**
	 * Handles the login of the user.
	 * 
	 * <p>
	 * When the hook is executed, the {@link MainLayout} is already initialized.
	 * </p>
	 * @param mainLayout
	 *        The {@link MainLayout} in which the user was logged in.
	 * @param callback
	 *        The callback to call when the login hook was processed. The callback must be executed
	 *        when this login hook was completely processed to ensure that the remaining
	 *        {@link LoginHook} are executed.
	 */
	void handleLogin(MainLayout mainLayout, Runnable callback);

	/**
	 * Handles a link that is opened in a window whose {@link MainLayout} is already initialized.
	 * 
	 * <p>
	 * The window keeps its state and its user, who may be logged in or anonymous. A hook that displays the target of the link itself sets
	 * {@link SubsessionHandler#BOOKMARK_HANDLED}. The link is then neither resolved as bookmark, nor
	 * does it require a login. The link of a window being opened is handled by
	 * {@link #handleLogin(MainLayout, Runnable)} instead.
	 * </p>
	 * 
	 * <p>
	 * By default, the link is left to the remaining hooks.
	 * </p>
	 * 
	 * @param mainLayout
	 *        The {@link MainLayout} of the window the link is opened in.
	 * @param callback
	 *        The callback to call when the link was processed, see
	 *        {@link #handleLogin(MainLayout, Runnable)}.
	 */
	default void handleLink(MainLayout mainLayout, Runnable callback) {
		callback.run();
	}

}

