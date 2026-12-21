/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.InvisibleReactControl;

/**
 * Server side of {@link WindowChannelsElement}: keeps channels of its view in the window's
 * {@link WindowChannels} for as long as the view exists.
 */
public class WindowChannelsControl extends InvisibleReactControl {

	/** Creates a {@link WindowChannelsControl}. */
	public WindowChannelsControl(ReactContext context) {
		super(context);
	}

	/**
	 * Puts a channel into the {@link WindowChannels} of the given window, until this control is
	 * disposed.
	 *
	 * @param window
	 *        The sub-session of the browser window. <code>null</code> does nothing.
	 */
	public void publish(TypedAnnotatable window, String name, ViewChannel channel) {
		if (window == null) {
			return;
		}
		WindowChannels.publish(window, name, channel);
		addCleanupAction(() -> WindowChannels.withdraw(window, name, channel));
	}

}
