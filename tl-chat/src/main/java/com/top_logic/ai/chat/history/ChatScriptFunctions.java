/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.history;

import java.util.Date;

import com.top_logic.ai.chat.layout.ChatStart;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.ExecutionStatus;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.Resources;

/**
 * TL-Script functions about chats.
 *
 * <p>
 * Example usage in TL-Script - the state of a chat as a row class of the chat list:
 * </p>
 *
 * <pre>
 * s -> switch {
 *     chatActivity($s) == "waiting": "is-waiting";
 *     chatActivity($s) == "news": "has-news";
 *     chatActivity($s) == "running": "is-working";
 *     chatActivity($s) == "queued": "is-queued";
 *     default: null;
 * }
 * </pre>
 */
@ScriptPrefix("chat")
public class ChatScriptFunctions extends TLScriptFunctions {

	/** {@link #activity(Object)}: a question or an approval of a run of the chat waits for the user. */
	public static final String WAITING = "waiting";

	/** {@link #activity(Object)}: a subagent of the chat ended since a window last showed the chat. */
	public static final String NEWS = "news";

	/** {@link #activity(Object)}: a run of the chat works - the agent or one of its subagents. */
	public static final String RUNNING = "running";

	/** {@link #activity(Object)}: a message of the chat waits for a free worker, and no run works. */
	public static final String QUEUED = "queued";

	/**
	 * What goes on in a chat that the user may not see: whether something waits for them, a
	 * subagent has finished since they last looked, an agent still works there, or a message waits for
	 * its run.
	 *
	 * <p>
	 * Subagents outlive the window that started them, so a chat the user has left can still work,
	 * finish or need an answer. This is what a chat list shows about each chat. The answers are
	 * ranked: something that waits for the user comes first, then a result they have not seen, then
	 * work in progress, then a message whose run has not started because every worker is busy.
	 * </p>
	 *
	 * <p>
	 * "Seen" means a window of the owner showed the chat: when the user opens it, leaves it, or has it
	 * open while the subagent ends.
	 * </p>
	 *
	 * @param session
	 *        The chat, a {@code tl.ai.execution:AgentSession}.
	 * @return {@code "waiting"}, {@code "news"}, {@code "running"} or {@code "queued"};
	 *         <code>null</code> when none of them applies, or when the argument is no chat.
	 */
	public static String activity(Object session) {
		if (!(session instanceof AgentSession chat)) {
			return null;
		}
		Person user = TLContext.currentUser();
		Date newsSeen = ChatHistoryService.newsSeen(chat);
		TLClassifier running = TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier();
		TLClassifier waitsForWorker = ExecutionStatus.waitingClassifier();
		boolean working = false;
		boolean queued = false;
		boolean news = false;
		for (TLObject referer : chat.tReferers(TlAiExecutionFactory.getSessionAgentExecutionAttr())) {
			AgentExecution execution = (AgentExecution) referer;
			if (running.equals(execution.getStatus())) {
				if (waitsFor(execution, user)) {
					return WAITING;
				}
				working = true;
			} else if (waitsForWorker.equals(execution.getStatus())) {
				queued = true;
			} else if (execution.getParentExecution() != null && endedAfter(execution, newsSeen)) {
				news = true;
			}
		}
		return news ? NEWS : working ? RUNNING : queued ? QUEUED : null;
	}

	/**
	 * A new chat of the current user that is not stored yet, optionally with a message the user has
	 * not sent yet.
	 *
	 * <p>
	 * Show the result to let the user begin a chat: write it to the {@code input} channel of a
	 * {@code <chat-conversation>}, or let {@code <show-object/>} open the place of the application
	 * that displays a conversation. The first message stores the chat, and the channel then holds the
	 * stored one. A chat without a message leaves nothing behind. {@code transient()} tells a chat
	 * that is not stored yet from a stored one.
	 * </p>
	 *
	 * <p>
	 * A {@code text} stands in the composer of every place that shows the new chat, unsent: the user
	 * reads it, may change it, and sends it. It is the draft of the current user only.
	 * </p>
	 *
	 * <p>
	 * Example - a command of a page that puts a question about the selected object into a new chat
	 * and shows that chat:
	 * </p>
	 *
	 * <pre>
	 * &lt;generic-command inputs="item"&gt;
	 *   &lt;execute-script function="chatNew($item, {'en': 'Please explain this.', 'de': 'Bitte erkläre das.'}.internationalize())"&gt;
	 *     &lt;with-result&gt;
	 *       &lt;show-object/&gt;
	 *     &lt;/with-result&gt;
	 *   &lt;/execute-script&gt;
	 * &lt;/generic-command&gt;
	 * </pre>
	 *
	 * @param subject
	 *        What the chat is about. Empty for the object in the {@code subject} channel of the
	 *        {@code <chat-conversation>} at the time of the first message, if any.
	 * @param text
	 *        The message that stands unsent in the composer, a text or an internationalized text;
	 *        empty for none.
	 * @return The transient {@code tl.ai.execution:AgentSession}.
	 */
	@Name("new")
	@Label("New chat")
	public static TLObject newChat(TLObject subject, Object text) {
		Person user = TLContext.currentUser();
		TLObject session = ChatHistoryService.newDraft(user, subject);
		String draft = textOf(text);
		if (!draft.isEmpty()) {
			ConversationRuntimes.of(session).setDraft(user, draft, null);
		}
		return session;
	}

	/**
	 * Starts a chat of the current user: a new conversation about the given object, whose first
	 * message is sent at once, as if the user had typed it into the chat.
	 *
	 * <p>
	 * For a command giving an order - "work on this" - rather than waiting for the user to type.
	 * The conversation is about the given object from its start, so that what answers conversations
	 * about such objects answers the first message too. The run works for the current window and
	 * belongs to the conversation: show the result - write it to the {@code input} channel of a
	 * {@code <chat-conversation>}, or let {@code <show-object/>} open the place of the application
	 * that displays a conversation - and that place shows the answer as it is written.
	 * </p>
	 *
	 * <p>
	 * Example - a command that has the agent work on the selected object and shows the chat:
	 * </p>
	 *
	 * <pre>
	 * &lt;generic-command inputs="item"&gt;
	 *   &lt;execute-script function="chatStart($item, {'en': 'Check this order.', 'de': 'Prüfe diesen Auftrag.'}.internationalize())"&gt;
	 *     &lt;with-result&gt;
	 *       &lt;show-object/&gt;
	 *     &lt;/with-result&gt;
	 *   &lt;/execute-script&gt;
	 * &lt;/generic-command&gt;
	 * </pre>
	 *
	 * <p>
	 * Refused if the message cannot be sent - the agent policy refuses it, the installation has no
	 * room for a run -, if the message is empty, and if a run of an agent executes the call, for
	 * example in the script of a tool. Nothing is kept then.
	 * </p>
	 *
	 * @param subject
	 *        What the conversation is about, empty for nothing.
	 * @param text
	 *        The first message, a text or an internationalized text.
	 * @return The new conversation, a {@code tl.ai.execution:AgentSession}.
	 */
	@Label("Start a chat with a message")
	public static AgentSession start(TLObject subject, @Mandatory Object text) {
		return ChatStart.start(TLContextManager.getSubSession(), TLContext.currentUser(), subject, textOf(text));
	}

	/** The given text of a script, in the language of the current user. */
	private static String textOf(Object text) {
		if (text == null) {
			return "";
		}
		if (text instanceof ResKey key) {
			return Resources.getInstance().getString(key);
		}
		return text.toString();
	}

	/** Whether a question or an approval of the given run waits for the given account. */
	private static boolean waitsFor(AgentExecution execution, Person user) {
		TLClassifier pending = TlAiExecutionFactory.getPENDINGInteractionStateClassifier();
		for (TLObject referer : execution.tReferers(TlAiExecutionFactory.getExecutionInteractionRequestAttr())) {
			InteractionRequest request = (InteractionRequest) referer;
			if (pending.equals(request.getState())
				&& (request.getResponder() == null || request.getResponder().equals(user))) {
				return true;
			}
		}
		return false;
	}

	private static boolean endedAfter(AgentExecution execution, Date time) {
		Date ended = execution.getEndedAt();
		return ended != null && (time == null || ended.after(time));
	}
}
