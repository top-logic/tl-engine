/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.StoredApprovalCallback;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;

/**
 * The approval callback of a chat run: asks the person through the stored request, or approves by
 * itself while the chat is switched to {@link ApprovalMode#AUTO_APPROVE}.
 *
 * <p>
 * The switch is read at every call, not when the run starts: a person who switches auto-approve on
 * during a turn is not asked for the next write of that turn, and one who switches it off is
 * (#943). The switch ({@code ChatControl#CMD_SET_APPROVAL_MODE}) brings the run's own {@link ChatState} in line, from
 * whatever window of the account it is sent.
 * </p>
 *
 * <p>
 * The wait itself is the one of every channel ({@link StoredApprovalCallback}). An approval "for
 * this conversation" is written into the run's own chat on the run's thread, before the call runs:
 * that chat's next runs are given the set. The tool is the one the run asked about, never one that
 * a client names.
 * </p>
 */
final class ChatApprovalCallback implements ApprovalCallback {

	private final StoredApprovalCallback _stored;

	private final ChatState _chat;

	/**
	 * Creates a {@link ChatApprovalCallback}.
	 *
	 * @param runStore
	 *        The store of the run's turn; used where the asking thread has no store bound.
	 * @param chat
	 *        The run's own chat, whose switch decides at every call.
	 */
	ChatApprovalCallback(UserInteractionStore runStore, ChatState chat) {
		_stored = new StoredApprovalCallback(runStore);
		_chat = chat;
	}

	@Override
	public ApprovalResult requestApproval(ApprovalRequest request) {
		try (ApprovalWait wait = open(request)) {
			return wait.await();
		}
	}

	@Override
	public ApprovalWait open(ApprovalRequest request) {
		if (_chat.approvalMode() == ApprovalMode.AUTO_APPROVE) {
			return ApprovalResult.Approved::new;
		}
		ApprovalWait stored = _stored.open(request);
		return new ApprovalWait() {
			@Override
			public ApprovalResult await() {
				ApprovalResult result = stored.await();
				if (result instanceof ApprovalResult.ApprovedForSession) {
					_chat.addApprovedTool(request.toolName());
				}
				return result;
			}

			@Override
			public void close() {
				stored.close();
			}
		};
	}
}
