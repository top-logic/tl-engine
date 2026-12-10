/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

/**
 * Result of a user approval request.
 *
 * <p>When the agent loop pauses for user approval on a tool call, the outcome is one of:</p>
 * <ul>
 *   <li>{@link Approved} — tool executes this once</li>
 *   <li>{@link ApprovedForSession} — tool executes, and future calls to this tool
 *       are auto-approved for the remainder of this agent loop run</li>
 *   <li>{@link Rejected} — tool fails; optional comment forwarded to the LLM</li>
 *   <li>{@link TimedOut} — no response within the timeout; treated as rejection</li>
 *   <li>{@link Cancelled} — the run was stopped while it waited; the tool does not execute</li>
 * </ul>
 *
 * @see ApprovalCallback
 */
public sealed interface ApprovalResult {

	/**
	 * User approved the tool call. Execution proceeds.
	 *
	 * @param answeredVia
	 *        The way the decision came, for example a chat window; <code>null</code> when the
	 *        callback knows no such way, e.g. when it approves by itself.
	 */
	record Approved(String answeredVia) implements ApprovalResult {
	}

	/**
	 * User approved the tool call and all future calls to this tool in this session.
	 *
	 * <p>The agent loop caches this decision and skips approval for subsequent
	 * calls to the same tool name within the current run.</p>
	 *
	 * @param answeredVia
	 *        The way the decision came; <code>null</code> when the callback knows no such way.
	 */
	record ApprovedForSession(String answeredVia) implements ApprovalResult {
	}

	/**
	 * User rejected the tool call.
	 *
	 * @param userComment optional comment from the user explaining the rejection;
	 *                    may be empty but never {@code null}
	 * @param answeredVia
	 *        The way the decision came; <code>null</code> when the callback knows no such way.
	 */
	record Rejected(String userComment, String answeredVia) implements ApprovalResult {

		/** */
		public Rejected {
			if (userComment == null) {
				userComment = "";
			}
		}
	}

	/**
	 * Approval timed out — no user response within the allotted time.
	 *
	 * <p>Treated as a rejection by the agent loop.</p>
	 */
	record TimedOut() implements ApprovalResult {
	}

	/**
	 * The run was stopped while it waited for the approval.
	 *
	 * <p>The agent loop does not execute the tool; the stop itself ends the run.</p>
	 */
	record Cancelled() implements ApprovalResult {
	}
}
