/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.chat.api.ChatEventHandler;
import com.top_logic.ai.chat.api.messages.InteractionResolvedEvent;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.basic.Logger;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Tells every window of an account showing a conversation that an approval or a question of a run
 * of the conversation ended, so that each window closes the card: on an answer from any window or from the application, on the
 * timeout, and on the stop of the run.
 *
 * <p>
 * Added to the store of every chat run ({@link ChatProcessor}) and of every background subagent
 * ({@link PendingInteractionRegistry#subagentListener}) before it asks anything, because it tells
 * an approval's end from a question's by what it was told was asked.
 * </p>
 *
 * <p>
 * The run's own window is told as well: for a question the run has no event of its own, and the
 * window that answered may not be the one that shows the card.
 * </p>
 *
 * <p>
 * Holds no window: the windows are the observers of the conversation's {@link ConversationRuntime}
 * at every end, so a window opened after the request was asked is told too, and the store of a
 * background subagent, which outlives the window that started it, keeps nothing of that window in
 * memory. A window that shows another conversation is not told; it reads what waits when it shows
 * this one again (the {@code run_state} frame).
 * </p>
 *
 * <p>
 * The {@link InteractionResolvedEvent#getOutcome() outcome} of an approval is the decision
 * ({@code APPROVED}, {@code APPROVED_FOR_SESSION}, {@code REJECTED}) or the end without one
 * ({@code TIMED_OUT}, {@code CANCELLED}). That of a question is only the end, as an
 * {@link InteractionState} name ({@code RESOLVED}, {@code TIMED_OUT}, {@code CANCELLED}): the
 * answer of a question is no business of the windows that did not give it.
 * </p>
 */
public final class ChatWindowsInteractionListener implements InteractionListener {

	private final Person _account;

	private final ConversationRuntime _runtime;

	/** The approvals asked and not yet ended, to tell an approval's end from a question's. */
	private final Set<String> _openApprovals = ConcurrentHashMap.newKeySet();

	/**
	 * Creates a {@link ChatWindowsInteractionListener}.
	 *
	 * @param account
	 *        The account the run's requests are addressed to. Its windows are told the end of every
	 *        request, the windows of other accounts the end of an approval.
	 * @param runtime
	 *        The conversation whose observers are told; <code>null</code> for a run without a chat
	 *        window, whose ends no window is told of.
	 */
	public ChatWindowsInteractionListener(Person account, ConversationRuntime runtime) {
		_account = Objects.requireNonNull(account);
		_runtime = runtime;
	}

	@Override
	public void approvalAsked(PendingApproval approval) {
		_openApprovals.add(approval.id());
	}

	@Override
	public void ended(String requestId, InteractionAnswer answer) {
		if (_runtime == null) {
			_openApprovals.remove(requestId);
			return;
		}
		boolean approval = _openApprovals.remove(requestId);
		InteractionResolvedEvent event = InteractionResolvedEvent.create()
			.setRequestId(requestId)
			.setOutcome(outcome(approval, answer));
		// An approval stands in the transcript of whoever reads the chat, a question only with its account.
		for (ChatEventHandler window : approval ? _runtime.handlers() : _runtime.handlersOf(_account)) {
			try {
				window.sendInteractionResolved(event);
			} catch (RuntimeException ex) {
				Logger.error("Could not tell a window that request " + requestId + " ended.", ex,
					ChatWindowsInteractionListener.class);
			}
		}
	}

	private static String outcome(boolean approval, InteractionAnswer answer) {
		if (approval && answer.state() == InteractionState.RESOLVED) {
			return answer.response();
		}
		return answer.state().name();
	}
}
