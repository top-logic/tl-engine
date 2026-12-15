/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

/**
 * Observer of the requests of a {@link UserInteractionStore}: every approval and question a run
 * asks, and every end of one.
 *
 * <p>
 * The store calls a listener on the thread that asks or ends, so a listener must not block. Its
 * failure is logged and changes neither the run nor what the other listeners are told. A listener
 * is told of a request when it can already be answered through
 * {@link UserInteractionStore#end(String, InteractionAnswer, Runnable)}, and of its end exactly
 * once, after the request was announced. It gets the data of the request, but nothing that lets
 * the waiting run go.
 * </p>
 *
 * @see UserInteractionStore#addListener(InteractionListener)
 */
public interface InteractionListener {

	/**
	 * A run waits for the decision on a tool approval.
	 */
	default void approvalAsked(PendingApproval approval) {
		// Not interested.
	}

	/**
	 * A run waits for the answer to a question.
	 */
	default void questionAsked(UserInteractionRequest question) {
		// Not interested.
	}

	/**
	 * A request ended: it was answered, timed out, or its run was stopped.
	 *
	 * <p>
	 * Called before the waiting run is let go, so that the end of a request is reported before
	 * anything the run asks next.
	 * </p>
	 *
	 * @param requestId
	 *        The id of the ended {@link PendingApproval} or {@link UserInteractionRequest}.
	 * @param answer
	 *        How it ended.
	 */
	default void ended(String requestId, InteractionAnswer answer) {
		// Not interested.
	}
}
