/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.basic.listener.Registration;

/**
 * Lets a test handler observe a conversation, as a started {@link ConversationFrames} does, and
 * looks up the handler of a chat control that observes one.
 */
public final class Observers {

	private static final Map<ChatEventHandler, Registration> OBSERVING = new ConcurrentHashMap<>();

	private Observers() {
		// Static helpers only.
	}

	/**
	 * Lets the given handler observe the conversation of the given runtime
	 * ({@link ConversationRuntime#addHandler(ChatEventHandler)}).
	 */
	public static void register(ConversationRuntime runtime, ChatEventHandler handler) {
		Registration before = OBSERVING.put(handler, runtime.addHandler(handler));
		if (before != null) {
			before.dispose();
		}
	}

	/** Ends what {@link #register(ConversationRuntime, ChatEventHandler)} started; a no-op otherwise. */
	public static void unregister(ChatEventHandler handler) {
		Registration registration = OBSERVING.remove(handler);
		if (registration != null) {
			registration.dispose();
		}
	}

	/**
	 * The {@link ConversationFrames} of a chat control that observes the conversation of the given
	 * runtime, <code>null</code> for none.
	 */
	public static ConversationFrames find(ConversationRuntime runtime) {
		if (runtime == null) {
			return null;
		}
		for (ChatEventHandler handler : runtime.handlers()) {
			if (handler instanceof ConversationFrames frames) {
				return frames;
			}
		}
		return null;
	}
}
