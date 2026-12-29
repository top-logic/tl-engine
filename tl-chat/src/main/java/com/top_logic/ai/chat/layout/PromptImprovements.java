/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.concurrent.atomic.AtomicReference;

import com.top_logic.ai.tool.api.CancellationToken;

/**
 * The prompt improvement of one composer: the agent that improves its drafts, and the improvement in
 * progress.
 *
 * <p>
 * A composer has at most one improvement in progress; a new request makes the one before stale.
 * Improvements are independent of the runs of the conversation.
 * </p>
 *
 * @see PromptImprovementProcessor
 */
public final class PromptImprovements {

	/** Configured prompt-improver agent name, or {@code null} when the feature is disabled. */
	private volatile String _agentName;

	/** Current prompt-improvement run. */
	private final AtomicReference<PromptImprovementState> _state = new AtomicReference<>();

	/**
	 * Creates a {@link PromptImprovements}.
	 *
	 * @param agentName
	 *        The name of the agent that improves the drafts, <code>null</code> when prompt improvement
	 *        is disabled.
	 */
	public PromptImprovements(String agentName) {
		_agentName = agentName;
	}

	/**
	 * Returns the administrator-configured prompt-improver agent name, or {@code null} when prompt
	 * improvement is disabled.
	 */
	public String getAgentName() {
		return _agentName;
	}

	/**
	 * Stores the administrator-configured prompt-improver agent name.
	 *
	 * @param agentName
	 *        The configured agent name, or {@code null} to disable prompt improvement.
	 */
	public void setAgentName(String agentName) {
		_agentName = agentName;
	}

	/**
	 * Returns the current prompt-improvement run, or {@code null} if none is active.
	 */
	public PromptImprovementState getState() {
		return _state.get();
	}

	/**
	 * Installs a prompt-improvement run and returns the previously installed run, if any.
	 */
	public PromptImprovementState replaceState(PromptImprovementState state) {
		return _state.getAndSet(state);
	}

	/**
	 * Clears the given prompt-improvement run only if it is still current.
	 *
	 * @return Whether the run was current and has been cleared.
	 */
	public boolean clearState(PromptImprovementState state) {
		return _state.compareAndSet(state, null);
	}

	/**
	 * Cancels the current prompt-improvement run when its request ID matches.
	 *
	 * @param requestId
	 *        The request ID supplied by the client.
	 * @return Whether a matching run was found and cancelled.
	 */
	public boolean cancel(String requestId) {
		PromptImprovementState state = _state.get();
		if (state == null || requestId == null || !requestId.equals(state.getRequestId())) {
			return false;
		}
		state.getCancellationToken().cancel();
		return true;
	}

	/**
	 * Cancels the improvement in progress, whatever its request.
	 */
	public void cancel() {
		PromptImprovementState state = _state.get();
		if (state != null) {
			state.getCancellationToken().cancel();
		}
	}

	/**
	 * State of one prompt-improvement request.
	 */
	public static final class PromptImprovementState {

		private final String _requestId;

		private final CancellationToken _cancellationToken;

		/**
		 * Creates a prompt-improvement state.
		 *
		 * @param requestId
		 *        Correlation ID of the browser request.
		 * @param cancellationToken
		 *        Token that cooperatively cancels this run.
		 */
		public PromptImprovementState(String requestId, CancellationToken cancellationToken) {
			_requestId = requestId;
			_cancellationToken = cancellationToken;
		}

		/** Returns the correlation ID of this request. */
		public String getRequestId() {
			return _requestId;
		}

		/** Returns the cancellation token of this run. */
		public CancellationToken getCancellationToken() {
			return _cancellationToken;
		}
	}
}
