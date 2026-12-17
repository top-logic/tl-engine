/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.internal;

import com.top_logic.layout.ContentHandlersRegistry;

/**
 * Gives tests access to the windows of a {@link ContentHandlersRegistry}.
 */
public class WindowRegistryAccess {

	/**
	 * Registers a window without content, like the first request to a window with that name does.
	 */
	public static SubsessionHandler registerWindow(ContentHandlersRegistry registry, String windowName) {
		SubsessionHandler result = new SubsessionHandler(registry, new WindowId(windowName), "root", null);
		SubsessionHandler existing = ((WindowRegistry<SubsessionHandler>) registry).registerIfAbsent(windowName, result);
		if (existing != null) {
			throw new IllegalStateException("Window exists: " + windowName);
		}
		return result;
	}

}
