/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * Connects channels of the view a {@link ReactViewComponent} displays with the classic component
 * or other state of the window outside of that view.
 *
 * @see ReactViewComponent.Config#getViewBindings()
 */
public interface ViewBinding {

	/**
	 * Connects the given view.
	 *
	 * <p>
	 * Called once for each control tree the component builds, after the tree is built and before it
	 * is displayed, within an {@link Interaction} of the window. A binding that changes a channel
	 * later on, from a thread that does not serve a React command of the window, has to open an
	 * interaction of {@link ViewContext#getWindowRegistry()} itself.
	 * </p>
	 *
	 * @param component
	 *        The component that displays the view.
	 * @param context
	 *        The context the view was created in; resolves the channels the view declares.
	 * @return Ends the connection. Disposed together with the control tree, not when the component is
	 *         hidden.
	 */
	Registration bind(LayoutComponent component, ViewContext context);

}
