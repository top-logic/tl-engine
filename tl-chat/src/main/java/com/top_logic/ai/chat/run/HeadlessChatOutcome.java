/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.Objects;

import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;

/**
 * How a {@link HeadlessChatRun} ended.
 *
 * @param status
 *        How the run ended.
 * @param stopReason
 *        Why the agent loop of the run stopped; <code>null</code> for a run that has no result of
 *        the agent loop, see
 *        {@link com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState#getStopReason()}.
 * @param answer
 *        The answer of the agent, <code>null</code> when there is none.
 * @param session
 *        The chat session the run was recorded in, <code>null</code> when none was recorded.
 * @param taskId
 *        The id of the run in its chat, <code>null</code> when the send was refused.
 * @param error
 *        The exception the run failed with, <code>null</code> when it failed with none.
 * @param reason
 *        Why a run that failed without an exception failed, or why it was refused;
 *        <code>null</code> otherwise.
 */
public record HeadlessChatOutcome(Status status, StopReason stopReason, String answer, TLObject session,
		String taskId, Throwable error, ResKey reason) {

	/** How a {@link HeadlessChatRun} ended. */
	public enum Status {

		/** The agent finished and its answer is complete ({@link StopReason#COMPLETE}). */
		COMPLETED,

		/**
		 * The run worked and ended in order, but without a complete answer: at one of its limits,
		 * without an answer, with a response its validator rejected, or beyond the model's context
		 * window.
		 */
		INCOMPLETE,

		/**
		 * The run was stopped: by the caller's token, or by the cancellation of the run itself - its
		 * cancel marker, the stop button of a chat, the agent activity monitor.
		 */
		STOPPED,

		/**
		 * The run failed: with an exception, or in its model provider. Or it did not run: a limit
		 * of the installation refused it, when it was sent or when it was about to start.
		 */
		FAILED;
	}

	/** Checks the status. */
	public HeadlessChatOutcome {
		Objects.requireNonNull(status, "An outcome needs a status.");
	}

	/**
	 * What went wrong, for a message to the user; <code>null</code> when nothing did.
	 *
	 * <p>
	 * The reason of the {@link #error()} for a run that failed with an exception, otherwise the
	 * {@link #reason()}.
	 * </p>
	 */
	public ResKey problem() {
		return error != null ? ExceptionUtil.reasonKey(error) : reason;
	}
}
