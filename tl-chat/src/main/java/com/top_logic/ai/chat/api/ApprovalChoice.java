/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatState;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.approval.ApprovalMode;

/**
 * The last position a person gave the auto-approve switch, stored on their
 * {@link PersonalConfiguration}.
 *
 * <p>
 * The switch belongs to the person: a new chat starts with the position the person chose last, in
 * whichever chat and window. A chat that exists keeps the mode stored with it (#658). The choice is
 * one for the whole account: it says how much the person wants to be asked.
 * </p>
 */
public final class ApprovalChoice {

	/** {@link PersonalConfiguration} key. Namespaced so it cannot collide with another setting. */
	public static final String KEY = "tl-chat.approvalMode";

	private ApprovalChoice() {
		// Utility
	}

	/** The current person's last choice, {@link ApprovalMode#MANUAL} while they made none. */
	public static ApprovalMode load() {
		try {
			PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
			if (pc != null && pc.getJSONValue(KEY) instanceof String stored) {
				return ApprovalMode.valueOf(stored);
			}
		} catch (RuntimeException ex) {
			Logger.debug("Approval choice could not be read: " + ex.getMessage(), ApprovalChoice.class);
		}
		return ApprovalMode.MANUAL;
	}

	/**
	 * Stores {@code mode} as the current person's last choice.
	 *
	 * <p>
	 * Stored at once: a value set without
	 * {@link PersonalConfiguration#storePersonalConfiguration()} is lost when the session unbinds.
	 * </p>
	 */
	public static void save(ApprovalMode mode) {
		try {
			PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
			if (pc == null || mode.name().equals(pc.getJSONValue(KEY))) {
				return;
			}
			pc.setJSONValue(KEY, mode.name());
			PersonalConfiguration.storePersonalConfiguration();
		} catch (RuntimeException ex) {
			Logger.warn("Approval choice could not be stored: " + ex.getMessage(), ex, ApprovalChoice.class);
		}
	}
	/**
	 * Sets the approval mode of the chat {@code sessionId}: on the state of the conversation, on the
	 * copies its running runs hold, in the stored chat, and on the account's other places showing
	 * it.
	 *
	 * @param origin
	 *        The chat UI the switch was turned in, which is not told; <code>null</code> tells every
	 *        one.
	 */
	public static void applyToChat(ChatEventHandler origin, Person person, String sessionId,
			ApprovalMode approvalMode) {
		// The chat named, not the one the window shows, and without switching to it. The mode is
		// stored below; a state of the chat in memory is brought in line here, and one that is not
		// in memory reads the stored mode when it is loaded.
		ConversationRuntime runtime = ConversationRuntimes.find(sessionId);
		ChatState held = runtime == null ? null : runtime.loadedChatState();
		if (held != null) {
			held.setApprovalMode(approvalMode);
		}
		// A run of the chat reads the switch at every approval, from the state it was started with
		// (#943).
		for (ChatState running : PendingInteractionRegistry.chatsOf(person, sessionId)) {
			running.setApprovalMode(approvalMode);
		}
		// Only the switch writes the mode: a window saving its chat's settings leaves it alone, so that
		// no window writes back the one it opened the chat with (#658).
		ChatHistoryService.setApprovalMode(
			ChatHistoryService.findAccessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE),
			approvalMode);
		if (runtime == null) {
			return;
		}
		for (ChatEventHandler other : runtime.handlersOf(person)) {
			if (other == origin) {
				continue;
			}
			try {
				other.sendApprovalMode(approvalMode);
			} catch (RuntimeException ex) {
				Logger.error("Could not tell a window that the approval mode of chat " + sessionId
					+ " changed.", ex, ApprovalChoice.class);
			}
		}
	}

}
