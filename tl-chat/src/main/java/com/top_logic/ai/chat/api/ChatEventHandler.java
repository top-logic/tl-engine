/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.util.List;

import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.chat.api.messages.MessageCompleteEvent;
import com.top_logic.ai.chat.api.messages.ProviderErrorEvent;
import com.top_logic.ai.chat.api.messages.RunWaitingEvent;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;

/**
 * A chat UI that observes the runs of a conversation, registered with its
 * {@link com.top_logic.ai.chat.layout.ConversationRuntime}.
 *
 * <p>
 * Beyond the raw {@link AgentEvent} stream inherited from {@link AgentEventListener}, a chat UI
 * needs two notifications that {@link ChatProcessor} produces itself rather than the agent loop:
 * the rendered final assistant message and an unrecoverable provider error. Those are
 * {@link #sendMessageComplete(MessageCompleteEvent)} and
 * {@link #sendProviderError(ProviderErrorEvent)}.
 * </p>
 *
 * <p>
 * {@link ConversationFrames} is the implementation used by this module's chat controls. An application
 * that renders its chat differently implements this interface and registers it with the runtime of
 * the conversation it shows
 * ({@link com.top_logic.ai.chat.layout.ConversationRuntime#addHandler(ChatEventHandler)});
 * {@link ChatProcessor} tells
 * the observers of a conversation's {@link com.top_logic.ai.chat.layout.ConversationRuntime} what
 * its runs do, and therefore reaches it in exactly the same places.
 * </p>
 */
public interface ChatEventHandler extends AgentEventListener {

	/**
	 * Whether this handler can still deliver events.
	 *
	 * <p>
	 * A handler whose underlying connection is gone returns {@code false} and is no longer told what
	 * a run does.
	 * </p>
	 */
	boolean isActive();

	/**
	 * Delivers a piece of the answer, together with where in the run's text it ends.
	 *
	 * <p>
	 * A window that opens the conversation while the run is writing is first shown what has been
	 * streamed so far, and then receives the deltas - on another connection, so some of the first
	 * ones may already be in what it was shown. The position tells it which: <code>end</code> counts
	 * every character of text the run has streamed up to and including this delta, and the
	 * snapshot says how far it reaches in the same count (issue #544).
	 * </p>
	 *
	 * <p>
	 * Default: the delta as an ordinary event, for a chat UI that never shows a snapshot.
	 * </p>
	 *
	 * @param delta
	 *        The piece of text.
	 * @param end
	 *        How many characters of text the run has streamed, this delta included.
	 */
	default void onTextDelta(AgentEvent.TextDelta delta, long end) {
		onEvent(delta);
	}

	/**
	 * The turn a run answers, as it is when the run starts.
	 *
	 * @param turnId
	 *        The {@link Turn#id() id} of the turn, by which a window recognizes a turn its transcript
	 *        contains already; empty where the turn is not known.
	 * @param userText
	 *        What the user said in the message of the turn; empty for a message with attachments only,
	 *        and for a turn no message of the user started.
	 * @param turnNumber
	 *        The {@link Turn#turnNumber() number} of the turn in its conversation, or zero where it is
	 *        not known.
	 * @param edited
	 *        Whether the message is an {@link Turn#edited() edited} one.
	 * @param fromUser
	 *        Whether a message of the user started the turn.
	 * @param files
	 *        The files of the message.
	 */
	record AnsweredTurn(String turnId, String userText, int turnNumber, boolean edited, boolean fromUser,
			List<Part.FilePart> files) {

		/** The turn of a run of which no turn is known. */
		public static final AnsweredTurn UNKNOWN = new AnsweredTurn("", "", 0, false, false, List.of());

	}

	/**
	 * Delivers the start of a run, together with the turn it answers.
	 *
	 * <p>
	 * The window the message was sent from shows the message already; every other window showing the
	 * conversation learns of it only here, and needs it to show the answer as a turn of its own, in
	 * place of the turns that were removed for it.
	 * </p>
	 *
	 * <p>
	 * Default: the start as an ordinary event, for a chat UI that shows only the runs it started.
	 * </p>
	 *
	 * @param started
	 *        The start of the run.
	 * @param turn
	 *        The turn the run answers.
	 */
	default void onRunStarted(AgentEvent.RunStarted started, AnsweredTurn turn) {
		onEvent(started);
	}

	/**
	 * Delivers a message of the user that was just sent into the conversation, from any window. Its run
	 * has not started yet.
	 *
	 * <p>
	 * Called on the thread of the send. Must not block.
	 * </p>
	 *
	 * <p>
	 * Default: nothing. A chat UI that does not show it gets the message with the start of its run, see
	 * {@link #onRunStarted(AgentEvent.RunStarted, AnsweredTurn)}.
	 * </p>
	 *
	 * @param message
	 *        The turn the message opens.
	 */
	default void sendMessageSent(AnsweredTurn message) {
		// Shown with the start of its run.
	}

	/**
	 * Delivers the start of a lead turn no message of the user started, but the news of subagents.
	 *
	 * <p>
	 * Default: an ordinary event, for a chat UI that shows only the runs it started.
	 * </p>
	 *
	 * @param woken
	 *        Which subagents reported back.
	 * @param turnId
	 *        The {@link com.top_logic.ai.core.session.Turn#id() id} of the turn, by which a window
	 *        recognizes a turn its transcript contains already.
	 */
	default void onLeadWoken(AgentEvent.LeadWoken woken, String turnId) {
		onEvent(woken);
	}

	/**
	 * Delivers the final assistant message of a completed run, already rendered to HTML.
	 *
	 * <p>
	 * Not part of the {@link AgentEvent} stream: the HTML is produced by {@link ChatProcessor}
	 * after the run finishes.
	 * </p>
	 */
	void sendMessageComplete(MessageCompleteEvent event);

	/**
	 * Delivers an error that aborted the run before the agent loop could report it as an
	 * {@link com.top_logic.ai.core.agent.event.AgentEvent.ProviderError}.
	 */
	void sendProviderError(ProviderErrorEvent event);

	/**
	 * The account this chat UI belongs to - whose windows share what a run asks its user.
	 *
	 * <p>
	 * A pending approval or question is addressed to an account, and every window of that account
	 * may list it and answer it. This is what makes a window one of them, and it decides who is told
	 * when such a request ends.
	 * </p>
	 *
	 * <p>
	 * Default: unknown. A chat UI that does not say whose it is is never told that a request ended.
	 * </p>
	 */
	default Person getAccount() {
		return null;
	}

	/**
	 * Called in place of {@link #onEvent(AgentEvent)} for an approval the run asks another account
	 * than the one of this chat UI for, and for its end: the UI shows it, and offers no decision.
	 */
	default void onAnothersApproval(AgentEvent event) {
		// Nothing to answer here.
	}

	/**
	 * Tells this chat UI that an approval or question of a run of its {@link #getAccount() account}
	 * ended: answered in any window or on another way of the application, timed out, or stopped.
	 *
	 * <p>
	 * A pending request belongs to the account, so every window of that account may list it and
	 * answer it, and every one of them is told when it ends, the window of the asking run as well.
	 * The windows of other accounts are told the end of an approval, which they show without a
	 * decision ({@link #onAnothersApproval(AgentEvent)}).
	 * That window may in addition hear the end of an approval from the run's own
	 * {@link com.top_logic.ai.core.agent.event.AgentEvent.ApprovalResolved}, before or after this.
	 * </p>
	 *
	 * <p>
	 * Called on the thread that ends the request, which may be the asking run's own thread, before
	 * the run goes on. Must not block.
	 * </p>
	 *
	 * <p>
	 * Default: nothing. A chat UI that never lists requests has nothing to take back.
	 * </p>
	 */
	default void sendInteractionResolved(InteractionResolvedEvent event) {
		// Nothing to take back.
	}

	/**
	 * Tells this chat UI that the approval mode of the chat it shows was changed in another window
	 * of the account.
	 *
	 * <p>
	 * The mode is a setting of the conversation, stored with it the moment it is switched (#658).
	 * A window that keeps showing the old mode would let its user believe every write is still
	 * confirmed - or switch it back without meaning to.
	 * </p>
	 *
	 * <p>
	 * Default: nothing. A chat UI that shows no approval switch has nothing to update.
	 * </p>
	 *
	 * @param mode
	 *        The chat's approval mode now.
	 */
	default void sendApprovalMode(ApprovalMode mode) {
		// No switch to update.
	}

	/**
	 * Says that subagents' news waits for the user's next message, because the lead has been started
	 * for such news as often as it may between two messages of the user.
	 *
	 * @param wakes
	 *        How many turns were started since the user's last message.
	 */
	default void sendWakesExhausted(int wakes) {
		// A window that draws no subagents has nothing to say.
	}

	/**
	 * Says that the run of a send waits for a free worker of the installation, and at which place;
	 * or, with {@link RunWaitingEvent#getPosition() position} {@code 0}, that it waits no longer.
	 *
	 * <p>
	 * Default: nothing. A chat UI that does not show the notice leaves the user with a busy composer
	 * until the run starts.
	 * </p>
	 */
	default void sendRunWaiting(RunWaitingEvent event) {
		// No notice to show.
	}

	/**
	 * Tells this chat UI that the account changed what it has not sent yet in the conversation: the
	 * text, in another place showing it, or the files, in any place.
	 *
	 * <p>
	 * Called on the thread of the change. Must not block.
	 * </p>
	 *
	 * @param event
	 *        The unsent text and files as they stand now.
	 * @param textChanged
	 *        Whether the text changed; <code>false</code> when only the files did, so that a place
	 *        whose composer holds newer text than the server keeps it.
	 *
	 * <p>
	 * Default: nothing, for a chat UI without a composer.
	 * </p>
	 */
	default void sendDraft(DraftEvent event, boolean textChanged) {
		// No composer.
	}

	/**
	 * Tells this chat UI that a chat UI started or stopped observing the conversation.
	 *
	 * <p>
	 * Called on the thread that registers or unregisters the other chat UI. Must not block.
	 * </p>
	 *
	 * <p>
	 * Default: nothing.
	 * </p>
	 */
	default void observersChanged() {
		// Nothing depends on the others.
	}
}
