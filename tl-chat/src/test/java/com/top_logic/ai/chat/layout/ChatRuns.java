/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.UUID;

import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Registers a run on a conversation the way {@link ChatProcessor} does, for a test that needs a run
 * in flight without starting an agent.
 */
public final class ChatRuns {

	private ChatRuns() {
		// Static helpers only.
	}

	/**
	 * Registers a processing run of the given account on the given conversation, with an interaction
	 * store of its own and the conversation's {@link ChatState} of that account.
	 *
	 * <p>
	 * The run is not put among the account's runs ({@link PendingInteractionRegistry}); a test that
	 * answers or stops it registers it there itself.
	 * </p>
	 */
	public static AIProcessingState start(ConversationRuntime runtime, Person account) {
		AIProcessingState state = new AIProcessingState();
		state.setCurrentTaskId(UUID.randomUUID().toString());
		state.setSessionId(runtime.sessionId());
		state.setChatState(runtime.chatState(account));
		state.setRuntime(runtime);
		state.setAccount(account);
		state.setUserInteractionStore(new UserInteractionStore());
		state.startProcessing();
		add(runtime, state);
		return state;
	}

	/** Registers the given run on the given conversation, under its task id. */
	public static void add(ConversationRuntime runtime, AIProcessingState state) {
		state.setRuntime(runtime);
		runtime.addRun(state.getCurrentTaskId(), state);
	}
}
