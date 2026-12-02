/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * A tool approval that is waiting for a user decision.
 *
 * <p>
 * The counterpart of {@link UserInteractionRequest} for approvals: it pairs the
 * {@link ApprovalRequest} the agent loop raised with the future its thread is parked on, so that
 * the run can find what it waits for through {@link UserInteractionStore#getPendingApprovals()}. A
 * channel does not answer it here: the one way to answer is
 * {@link com.top_logic.ai.core.interaction.Interactions#answer(String, com.top_logic.knowledge.wrap.person.Person, com.top_logic.ai.core.interaction.Answer)},
 * with the {@link #id()}, which is also the id of the stored request.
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
 * @param future    The future the agent thread blocks on. Completed with the user's response
 *                  string (see {@link ApprovalResult}).
 */
public record PendingApproval(ApprovalRequest request, long createdAt, CompletableFuture<String> future) {

	/** */
	public PendingApproval {
		Objects.requireNonNull(request);
		Objects.requireNonNull(future);
	}

	/**
	 * The id of this approval, which is also the id of its stored request.
	 */
	public String id() {
		return request.approvalRequestId();
	}
}
