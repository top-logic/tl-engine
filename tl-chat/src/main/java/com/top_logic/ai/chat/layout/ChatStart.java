/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.List;

import com.top_logic.ai.chat.api.ApprovalChoice;
import com.top_logic.ai.chat.api.SendRefusal;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.util.error.TopLogicException;

/**
 * Starts a chat on the server: a new conversation about a given object, whose first message is
 * sent the way the browser sends one.
 *
 * <p>
 * For a command that gives an order rather than a chat the user types into - "work on this" from a
 * button of the page. The conversation is created with its subject, so that a
 * {@link com.top_logic.ai.chat.backend.ConversationBackendResolver} deciding from the subject
 * answers the first message, and it is sent through the chat of the window the command runs in:
 * a chat element of that name that shows the conversation receives the run as it is written, offers
 * the stop and shows it busy, as after a message typed into it, also one that the window displays
 * only later.
 * </p>
 *
 * <p>
 * Which conversation a {@code <chat-conversation>} shows is up to its {@code input} channel: a
 * command of a React view writes the started conversation there. A command of the classic UI has no
 * channel of the view; there, the component embedding the view writes it ({@code <follow-chat>} of
 * the module {@code tl-chat-classic}), told by the
 * {@link TaskProgressTracker#getActiveSessionId() active session} of the
 * window's chat.
 * </p>
 */
public final class ChatStart {

	private ChatStart() {
		// Static utility.
	}

	/**
	 * Creates a conversation about the given subject and sends its first message.
	 *
	 * @param window
	 *        The sub-session of the window whose chat sends the message.
	 * @param conversation
	 *        The chat of that window that sends the message - the {@code chat-id} of the chat
	 *        elements showing it.
	 * @param owner
	 *        The account the conversation belongs to, the one acting in the window.
	 * @param subject
	 *        What the conversation is about, <code>null</code> for nothing.
	 * @param text
	 *        The first message.
	 * @return The new conversation, a run answering the message is in progress.
	 * @throws TopLogicException
	 *         If the message cannot be sent: the agent policy refuses it, the installation has no
	 *         room for a run. The conversation is not kept then. Also if a background run executes
	 *         this call, for example in the script of a tool or in a fact of its agent.
	 */
	public static AgentSession start(TLSubSessionContext window, String conversation, Person owner,
			TLObject subject, String text) {
		if (RunSecurityBinding.executesBackgroundRun()) {
			// The chat run is attended and asks with the owner's approval mode, so it would be wider
			// than the run that executes this call: the background allowlist would not bound it.
			throw new TopLogicException(I18NConstants.ERROR_STARTED_IN_BACKGROUND_RUN);
		}
		String message = text == null ? "" : text.trim();
		if (message.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_EMPTY_MESSAGE);
		}
		AgentSession session = (AgentSession) ChatHistoryService.createSession(title(message), owner,
			ApprovalChoice.load(), subject);
		if (session == null) {
			throw new TopLogicException(I18NConstants.ERROR_CHAT_NOT_CREATED);
		}
		// The session was written in a transaction of the store's writer thread, at a revision newer
		// than this thread's read view.
		HistoryUtils.updateSessionRevision();

		boolean sent = false;
		try {
			// A conversation a backend answers runs no agent of this application, so the agent
			// policy does not apply to it, as for a message of the browser.
			if (ConversationBackendService.backendFor(session.getSubject()) == null) {
				SendRefusal refusal = SendRefusal.forRun(owner, ChatProcessor.ChatRunOptions.DEFAULT);
				if (refusal != null) {
					throw new TopLogicException(I18NConstants.ERROR_NOT_SENT__REASON.fill(refusal.reason()));
				}
			}
			// The window's chat of that name for the owner, registered for the chat elements of that
			// name when the window has not displayed one yet.
			TaskProgressTracker tracker = ChatSessionRegistry.tracker(window, conversation, owner);
			String sessionId = session.tHandle().getObjectName().toExternalForm();
			if (!tracker.setActiveSessionId(sessionId, owner)) {
				throw new TopLogicException(I18NConstants.ERROR_CHAT_NOT_CREATED);
			}
			ChatProcessor.SendResult result = ChatProcessor.sendMessage(tracker, window, owner.getName(),
				message, List.of(), ChatProcessor.ChatRunOptions.DEFAULT);
			if (result.getTaskId() == null) {
				throw new TopLogicException(I18NConstants.ERROR_NOT_SENT__REASON.fill(
					result.getReason() == null ? "" : result.getReason()));
			}
			sent = true;
			return session;
		} finally {
			if (!sent) {
				ChatHistoryService.deleteSession(session);
			}
		}
	}

	/** The title of a chat named after its first message, as the browser names a chat it creates. */
	static String title(String message) {
		String plain = message.trim().replaceAll("\\s+", " ");
		return plain.length() > MAX_TITLE ? plain.substring(0, MAX_TITLE) + "…" : plain;
	}

	/** Length of a title taken from a message, before it is cut. */
	private static final int MAX_TITLE = 72;

}
