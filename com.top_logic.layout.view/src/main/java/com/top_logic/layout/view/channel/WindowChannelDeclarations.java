/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;
import java.util.Map;

/**
 * An element that declares window channels, see {@link WindowChannels}.
 *
 * <p>
 * The view containing such an element creates the declared channels together with its own channels
 * and registers them in the window before it binds any of them. So the channels of that view, the
 * window channels themselves and everything inside the view may read a window channel.
 * </p>
 *
 * @see com.top_logic.layout.view.element.AppShellElement
 */
public interface WindowChannelDeclarations {

	/**
	 * The window channels this element declares, by name, in declaration order.
	 */
	List<Map.Entry<String, ChannelFactory>> getWindowChannels();

}
