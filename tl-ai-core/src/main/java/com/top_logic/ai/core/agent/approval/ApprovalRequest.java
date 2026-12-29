/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;

import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Data sent to the user when a tool call needs approval.
 *
 * <p>Contains everything the approval UI needs to display: tool name, arguments,
 * risk level (mode), a human-readable reason, and a timeout.</p>
 *
 * @param approvalRequestId unique ID for this approval request (used to correlate SSE events with
 *                          the UI response)
 * @param toolName          name of the tool requesting approval
 * @param toolCallId        unique ID of the tool call from the LLM
 * @param arguments         deserialized arguments the tool would receive
 * @param mode              the tool's {@link ToolMode} (indicates scope of change)
 * @param displayReason     human-readable reason shown in the approval dialog
 * @param summary           what the call changes, in the user's language, or <code>null</code> when
 *                          the tool's commit message is the same for every call (see
 *                          {@link com.top_logic.ai.core.tools.ToolCatalog#approvalSummary})
 * @param timeout           maximum time to wait for user response
 *                          (see {@link InteractionTimeoutService#approvalTimeout()})
 * @param confirmEveryCall  whether the person decides about this one call only: the tool asks at
 *                          {@link com.top_logic.ai.tool.api.Tool#confirmEveryCall() every call}, so
 *                          an approval for the whole chat is not offered and no automatic approval
 *                          answers the request
 * @param preview           what the call will send, which the card shows in addition to the arguments,
 *                          or <code>null</code> when the arguments say it all (see
 *                          {@link com.top_logic.ai.tool.api.Tool#approvalPreview})
 *
 * @see ApprovalCallback
 */
public record ApprovalRequest(
		String approvalRequestId,
		String toolName,
		String toolCallId,
		Map<String, Object> arguments,
		ToolMode mode,
		String displayReason,
		String summary,
		Duration timeout,
		boolean confirmEveryCall,
		ApprovalPreview preview) {

	/** */
	public ApprovalRequest {
		Objects.requireNonNull(approvalRequestId);
		Objects.requireNonNull(toolName);
		Objects.requireNonNull(toolCallId);
		Objects.requireNonNull(arguments);
		Objects.requireNonNull(mode);
		Objects.requireNonNull(displayReason);
		Objects.requireNonNull(timeout);
	}

	/** A request without a {@link #preview()}. */
	public ApprovalRequest(String approvalRequestId, String toolName, String toolCallId,
			Map<String, Object> arguments, ToolMode mode, String displayReason, String summary, Duration timeout,
			boolean confirmEveryCall) {
		this(approvalRequestId, toolName, toolCallId, arguments, mode, displayReason, summary, timeout,
			confirmEveryCall, null);
	}

	/** A request of a tool that does not demand a confirmation of every call. */
	public ApprovalRequest(String approvalRequestId, String toolName, String toolCallId,
			Map<String, Object> arguments, ToolMode mode, String displayReason, String summary, Duration timeout) {
		this(approvalRequestId, toolName, toolCallId, arguments, mode, displayReason, summary, timeout, false);
	}

	/** A request without a {@link #summary()}. */
	public ApprovalRequest(String approvalRequestId, String toolName, String toolCallId,
			Map<String, Object> arguments, ToolMode mode, String displayReason, Duration timeout) {
		this(approvalRequestId, toolName, toolCallId, arguments, mode, displayReason, null, timeout);
	}
}
