/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.basic.listener.Registration;

/**
 * Lets a test handler observe the conversation of its window, as a started {@link ConversationFrames}
 * does, and looks up the handler a window's conversation tells.
 */
public final class Observers {

	private static final Map<ChatEventHandler, Registration> OBSERVING = new ConcurrentHashMap<>();

	private Observers() {
		// Static helpers only.
	}

	/**
	 * Lets the given handler observe the conversation its window shows, and the one it shows next
	 * ({@link TaskProgressTracker#observe(ChatEventHandler)}).
	 */
	public static void register(ChatEventHandler handler) {
		Registration before = OBSERVING.put(handler, handler.getTracker().observe(handler));
		if (before != null) {
			before.dispose();
		}
	}

	/** Ends what {@link #register(ChatEventHandler)} started; a no-op for a handler not observing. */
	public static void unregister(ChatEventHandler handler) {
		Registration registration = OBSERVING.remove(handler);
		if (registration != null) {
			registration.dispose();
		}
	}

	/**
	 * The handler of the given window that the conversation the window shows tells what its runs do,
	 * <code>null</code> for none.
	 */
	public static ChatEventHandler find(TaskProgressTracker window) {
		for (ChatEventHandler handler : window.runtime().handlers()) {
			if (handler.getTracker() == window) {
				return handler;
			}
		}
		return null;
	}
}
