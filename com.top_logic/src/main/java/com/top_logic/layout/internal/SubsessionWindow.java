/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.internal;

import java.util.concurrent.ScheduledFuture;

import com.top_logic.knowledge.gui.layout.LayoutConfig;
import com.top_logic.layout.ContentHandler;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LayoutContext;
import com.top_logic.layout.UpdateWriter;

/**
 * Browser window of a user session that is managed in the {@link ContentHandlersRegistry} of the
 * session.
 * 
 * @see Factory
 */
public interface SubsessionWindow extends LayoutContext, ContentHandler {

	/**
	 * Enables or disables global state changes in this window.
	 * 
	 * @param enabled
	 *        Whether to enable or disable updates.
	 * @return The former enable state.
	 * 
	 * @see #checkUpdate(Object)
	 */
	boolean enableUpdate(boolean enabled);

	/**
	 * Adds the pending updates of the content of this window to the given {@link UpdateWriter}.
	 * 
	 * <p>
	 * Does nothing, as long as the content of the window has not been created.
	 * </p>
	 * 
	 * @param context
	 *        The current interaction.
	 * @param updates
	 *        The receiver of the updates.
	 */
	void revalidate(DisplayContext context, UpdateWriter updates);

	/**
	 * Algorithm creating the {@link SubsessionWindow}s of an application.
	 * 
	 * @see LayoutConfig#getWindowFactory()
	 */
	interface Factory {

		/**
		 * Creates a window whose content is loaded with the first request.
		 * 
		 * @param registry
		 *        The registry managing the window.
		 * @param windowId
		 *        The identifier of the window.
		 * @param rootLayoutName
		 *        The name of the layout to load as content of the window.
		 * @param cancelTimer
		 *        Timer that drops the window, if it is not requested in time. The window cancels it
		 *        with the first request.
		 */
		SubsessionWindow createWindow(ContentHandlersRegistry registry, WindowId windowId, String rootLayoutName,
				ScheduledFuture<?> cancelTimer);

	}

}
