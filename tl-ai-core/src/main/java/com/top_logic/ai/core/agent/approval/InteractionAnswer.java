/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.Objects;

import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;

/**
 * How a request of a {@link UserInteractionStore} ended.
 *
 * @param state
 *        How the request ended: {@link InteractionState#RESOLVED} when somebody answered it,
 *        {@link InteractionState#TIMED_OUT} when nobody answered in time,
 *        {@link InteractionState#CANCELLED} when the asking run was stopped. Never
 *        {@link InteractionState#PENDING}, which is no end.
 * @param response
 *        For an approval the decision (for the chat: {@code APPROVED},
 *        {@code APPROVED_FOR_SESSION} or {@code REJECTED}); for a question the answer, for a
 *        choice the picked labels. May be empty when the user only wrote in their own words;
 *        <code>null</code> for a request nobody answered.
 * @param comment
 *        Why an approval was rejected; may be <code>null</code>.
 * @param ownWords
 *        For a choice question: what the user wrote in their own words, instead of picking an
 *        option or beside the options they picked; <code>null</code> if they wrote nothing. Kept
 *        apart from {@link #response()}, so that the answer says which part the user picked and
 *        which part the user wrote: a typed text is not one of the labels.
 * @param answeredVia
 *        The way the answer came, for example a chat window or the calling agent of an A2A task;
 *        <code>null</code> when it is not known or nobody answered.
 *
 * @see UserInteractionStore#end(String, InteractionAnswer, Runnable)
 */
public record InteractionAnswer(InteractionState state, String response, String comment, String ownWords,
		String answeredVia) {

	private static final InteractionAnswer TIMED_OUT =
		new InteractionAnswer(InteractionState.TIMED_OUT, null, null, null, null);

	private static final InteractionAnswer CANCELLED =
		new InteractionAnswer(InteractionState.CANCELLED, null, null, null, null);

	/** */
	public InteractionAnswer {
		Objects.requireNonNull(state, "The state of an answer must not be null.");
		if (state == InteractionState.PENDING) {
			throw new IllegalArgumentException("A pending state does not end a request.");
		}
	}

	/**
	 * The answer somebody gave.
	 *
	 * @see #InteractionAnswer(InteractionState, String, String, String, String)
	 */
	public static InteractionAnswer resolved(String response, String comment, String ownWords, String answeredVia) {
		return new InteractionAnswer(InteractionState.RESOLVED, response, comment, ownWords, answeredVia);
	}

	/** The end of a request nobody answered in time. */
	public static InteractionAnswer timedOut() {
		return TIMED_OUT;
	}

	/** The end of a request whose run was stopped. */
	public static InteractionAnswer cancelled() {
		return CANCELLED;
	}
}
