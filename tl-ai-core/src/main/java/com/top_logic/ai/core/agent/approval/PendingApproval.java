/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.Objects;

/**
 * A tool approval that is waiting for a user decision.
 *
 * <p>
 * The counterpart of {@link UserInteractionRequest} for approvals: a UI discovers the approval
 * through {@link UserInteractionStore#getPendingApprovals()} and answers it through
 * {@link UserInteractionStore#end(String, InteractionAnswer, Runnable)} without having observed the
 * {@link com.top_logic.ai.core.agent.event.AgentEvent.ApprovalRequired} event that announced it.
 * </p>
 *
 * <p>
 * An approval is kept in its own shape rather than as a {@link UserInteractionRequest} because an
 * approval UI needs what only {@link ApprovalRequest} carries: the tool name, its arguments and its
 * {@link com.top_logic.ai.tool.api.ToolMode}.
 * </p>
 *
 * @param request   The approval the agent loop is waiting on.
 * @param createdAt Creation timestamp in milliseconds.
 * @param askedBy   The background subagent that asks, or <code>null</code> when the run the user
 *                  started asks; see {@link UserInteractionStore#asker()}.
 */
public record PendingApproval(ApprovalRequest request, long createdAt, InteractionAsker askedBy) {

	/** */
	public PendingApproval {
		Objects.requireNonNull(request);
	}

	/**
	 * The ID to pass to {@link UserInteractionStore#end(String, InteractionAnswer, Runnable)} to
	 * answer this approval.
	 */
	public String id() {
		return request.approvalRequestId();
	}
}
