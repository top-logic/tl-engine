/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.time.Duration;

import com.top_logic.basic.Logger;
import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;

/**
 * The approval callback of a chat run: asks the person in the chat, or approves by itself while the
 * chat is switched to {@link ApprovalMode#AUTO_APPROVE}.
 *
 * <p>
 * The switch is read at every call, not when the run starts: a person who switches auto-approve on
 * during a turn is not asked for the next write of that turn, and one who switches it off is
 * (#943). The switch ({@code ChatControl#CMD_SET_APPROVAL_MODE}) brings the run's own {@link ChatState} in line, from
 * whatever window of the account it is sent.
 * </p>
 *
 * <p>
 * The wait is registered in {@link #open(ApprovalRequest)}, which the agent loop calls before it
 * announces the request, so an answer that comes the moment the card is shown finds the run waiting
 * (#944).
 * </p>
 */
final class ChatApprovalCallback implements ApprovalCallback {

	private final UserInteractionStore _runStore;

	private final ChatState _chat;

	private final boolean _hasChat;

	/**
	 * Creates a {@link ChatApprovalCallback}.
	 *
	 * @param runStore
	 *        The store of the run's turn; used where the asking thread has no store bound.
	 * @param chat
	 *        The run's own chat, whose switch decides at every call.
	 * @param hasChat
	 *        See {@link #hasChat()}.
	 */
	ChatApprovalCallback(UserInteractionStore runStore, ChatState chat, boolean hasChat) {
		_runStore = runStore;
		_chat = chat;
		_hasChat = hasChat;
	}

	/**
	 * Whether the run was started in a chat window, not by a {@code HeadlessChatRun}, whatever its
	 * approval mode: a person who switched auto-approve on still sees the chat.
	 */
	@Override
	public boolean hasChat() {
		return _hasChat;
	}

	/**
	 * The person of the chat, or whoever answers for the account of a run without a window.
	 *
	 * <p>
	 * Independent of the chat's approval mode, because {@link #open(ApprovalRequest)} asks in every
	 * mode for a call the person has to confirm. A run without a window that approves automatically
	 * has nobody to ask; its context is not
	 * {@link com.top_logic.ai.core.agent.ToolContext#attended() attended}.
	 * </p>
	 */
	@Override
	public boolean asksPerson() {
		return true;
	}

	@Override
	public ApprovalResult requestApproval(ApprovalRequest request) {
		try (ApprovalWait wait = open(request)) {
			return wait.await();
		}
	}

	@Override
	public ApprovalWait open(ApprovalRequest request) {
		if (!request.confirmEveryCall() && _chat.approvalMode() == ApprovalMode.AUTO_APPROVE) {
			return () -> new ApprovalResult.Approved(null);
		}
		Logger.debug(() -> "Approval requested for tool '" + request.toolName()
			+ "' (mode=" + request.mode() + ", approvalRequestId="
			+ request.approvalRequestId() + "). Blocking until user responds.",
			ChatApprovalCallback.class);
		// The store bound on the asking thread, not the one this run was started with: a background
		// subagent inherits this callback, and it asks through its job's own store, which outlives
		// this run's turn. On the run's own thread both are the same.
		UserInteractionStore bound = UserInteractionStoreBinding.getStore();
		UserInteractionStore store = bound != null ? bound : _runStore;
		store.registerApproval(request);
		return new ApprovalWait() {
			private boolean _awaited;

			@Override
			public ApprovalResult await() {
				_awaited = true;
				// Stopping the asking run ends this wait - the lead, or the background subagent that
				// asks on its own thread with its own token.
				InteractionAnswer answer = store.await(request.approvalRequestId(), request.timeout());
				Logger.info("Approval for '" + request.toolName() + "' ended: " + answer.state() + " "
					+ answer.response(), ChatApprovalCallback.class);
				return approvalResult(answer);
			}

			@Override
			public void close() {
				if (!_awaited) {
					// The loop never waited: end the request and take its answer out of the store.
					store.end(request.approvalRequestId(), InteractionAnswer.cancelled(), null);
					store.await(request.approvalRequestId(), Duration.ZERO);
				}
			}
		};
	}

	/**
	 * Maps how an approval request ended to an {@link ApprovalResult}.
	 */
	private static ApprovalResult approvalResult(InteractionAnswer answer) {
		return switch (answer.state()) {
			case RESOLVED -> decision(answer);
			case TIMED_OUT -> new ApprovalResult.TimedOut();
			case CANCELLED -> new ApprovalResult.Cancelled();
			case PENDING -> throw new IllegalStateException("A pending state does not end a request.");
		};
	}

	private static ApprovalResult decision(InteractionAnswer answer) {
		String response = answer.response();
		if (response == null) {
			return new ApprovalResult.TimedOut();
		}
		return switch (response) {
			case AccountRuns.APPROVED -> new ApprovalResult.Approved(answer.answeredVia());
			case AccountRuns.APPROVED_FOR_SESSION -> new ApprovalResult.ApprovedForSession(answer.answeredVia());
			case AccountRuns.REJECTED -> new ApprovalResult.Rejected(answer.comment(), answer.answeredVia());
			default -> new ApprovalResult.Rejected(response, answer.answeredVia());
		};
	}
}
