/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.ai.core.execution.AgentExecutionStore.NewInteraction;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.InteractionRequest;

/**
 * Persistence of human-in-the-loop requests as {@link InteractionRequest} rows.
 *
 * <p>
 * Used by the agent loop (tool approvals) and the ask-user tool (questions/choices). A run waits
 * only on a request that is stored and addressed: the row is stored before anybody is told of the
 * request, because a channel answers through the row, and a run that cannot store it has nobody to
 * ask and must not wait. Rows are only written when the current run is recorded (an
 * {@link AgentExecution} exists) and the {@link AgentExecutionStore} is active. The end of a wait is
 * recorded best-effort: a failure is logged and never disturbs the interaction itself.
 * </p>
 */
public final class InteractionRecorder {

	private InteractionRecorder() {
		// Static utility
	}

	/**
	 * Stores a pending interaction of the run behind {@code handle}, after writing down what the run
	 * has recorded so far (#598).
	 *
	 * <p>
	 * The run is about to park its thread on a person, and a restart during that wait must not take
	 * the turn with it - see {@link ExecutionHandle#checkpoint()}. The checkpoint is queued on the
	 * store's writer before the interaction row, so it is written by the time the wait begins.
	 * </p>
	 *
	 * @see #begin(AgentExecution, NewInteraction)
	 */
	public static String begin(ExecutionHandle handle, NewInteraction interaction) {
		if (handle == null) {
			return null;
		}
		handle.checkpoint();
		return begin(handle.get(), interaction);
	}

	/**
	 * Stores a pending interaction and returns its {@code requestId} handle, or <code>null</code>
	 * when it is not stored: the run is not recorded, nobody can be asked in it, or the row could not
	 * be written. A run that waits for an answer from outside must not wait then.
	 *
	 * <p>
	 * The returned value is the plain {@code requestId} string, never the persistent
	 * {@link InteractionRequest} wrapper: the caller runs on the agent/tool thread whose KB view
	 * predates the just-recorded row, so dereferencing the wrapper there would throw "created
	 * after access revision N". Pass the returned handle back to
	 * {@link #resolve(String, InteractionState, String)} to close the interaction.
	 * </p>
	 *
	 * @param execution
	 *        The recorded execution waiting for the response; <code>null</code> stores nothing.
	 * @param interaction
	 *        What the run asks.
	 */
	public static String begin(AgentExecution execution, NewInteraction interaction) {
		if (execution == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return null;
		}
		String requestId = interaction.requestId();
		try {
			InteractionRequest stored = AgentExecutionStore.getInstance().createInteraction(execution, interaction);
			if (stored == null) {
				Logger.info("Interaction request " + requestId + " not stored: nobody can be asked in this run.",
					InteractionRecorder.class);
				return null;
			}
			return requestId;
		} catch (RuntimeException ex) {
			Logger.warn("Failed to store interaction request " + requestId + ": " + ex.getMessage(),
				ex, InteractionRecorder.class);
			return null;
		}
	}

	/**
	 * How the wait for a stored interaction ended.
	 *
	 * @param state
	 *        The state the stored request ended in; never {@link InteractionState#PENDING}.
	 * @param resolution
	 *        The stored decision or answer, or <code>null</code>.
	 */
	public record End(InteractionState state, String resolution) {
		// Plain data.
	}

	/**
	 * How the wait for a stored interaction ended, read from the stored request.
	 *
	 * <p>
	 * Internal to the engine: for the run's own thread, after the wait has ended, to tell its channel
	 * what the stored request says. The read happens on the store's writer thread, because the run
	 * reads the database at a revision that predates the stored request.
	 * </p>
	 *
	 * @param requestId
	 *        The handle returned by {@link #begin}; <code>null</code> when nothing was stored.
	 * @return The end; <code>null</code> while the request waits, when nothing is stored, or when the
	 *         read fails (logged).
	 */
	@FrameworkInternal
	public static End endOf(String requestId) {
		if (requestId == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return null;
		}
		try {
			return AgentExecutionStore.getInstance().interactionEnd(requestId);
		} catch (RuntimeException ex) {
			Logger.warn("Failed to read the end of interaction request " + requestId + ": "
				+ ex.getMessage(), ex, InteractionRecorder.class);
			return null;
		}
	}

	/**
	 * Ends the wait for a stored interaction at its deadline, unless an answer was stored first.
	 *
	 * <p>
	 * The stored request is the one truth: see
	 * {@link AgentExecutionStore#timeOutUnlessAnswered(String)}. A failure is logged, and the wait
	 * then counts as timed out.
	 * </p>
	 *
	 * @param requestId
	 *        The handle returned by {@link #begin}; <code>null</code> when nothing was stored.
	 * @return The resolution of the answer that was stored before the deadline, which the run acts
	 *         on; <code>null</code> when the interaction is timed out.
	 */
	public static String timeOut(String requestId) {
		if (requestId == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return null;
		}
		try {
			return AgentExecutionStore.getInstance().timeOutUnlessAnswered(requestId);
		} catch (RuntimeException ex) {
			Logger.warn("Failed to time out interaction request " + requestId + ": "
				+ ex.getMessage(), ex, InteractionRecorder.class);
			return null;
		}
	}

	/**
	 * Records the end of the wait for a stored interaction, located by the {@code requestId} handle
	 * returned from {@link #begin}. No-op for a <code>null</code> handle.
	 *
	 * <p>
	 * Internal to the engine: the run's own record of how its wait ended, never an answer. The one
	 * way to answer is {@link com.top_logic.ai.core.interaction.Interactions}. So a request that a
	 * wait of this process still waits for is never set to
	 * {@link InteractionState#RESOLVED RESOLVED} here.
	 * </p>
	 *
	 * <p>
	 * Changes only a pending row: an answer that was stored before stays (see
	 * {@link AgentExecutionStore#resolveInteraction(String, InteractionState, String)}).
	 * </p>
	 *
	 * <p>
	 * Best-effort: the row is looked up and updated on the store's writer thread and any failure is
	 * logged, never rethrown, so a persistence hiccup cannot abort the interaction/tool. The handle
	 * is a plain string, so even the failure logging is revision-safe (it never dereferences a
	 * persistent wrapper on the stale agent thread).
	 * </p>
	 *
	 * @param requestId
	 *        The handle returned by {@link #begin}; <code>null</code> when nothing was stored.
	 * @param state
	 *        Terminal state (RESOLVED, TIMED_OUT or CANCELLED).
	 * @param resolution
	 *        The user's decision or answer; may be <code>null</code>.
	 */
	@FrameworkInternal
	public static void resolve(String requestId, InteractionState state, String resolution) {
		if (requestId == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return;
		}
		if (state == InteractionState.RESOLVED && UserInteractionStore.isWaiting(requestId)) {
			Logger.warn("Interaction request " + requestId + " not resolved: a wait of this process still"
				+ " waits for it, and only an answer through Interactions ends it.", InteractionRecorder.class);
			return;
		}
		try {
			AgentExecutionStore.getInstance().resolveInteraction(requestId, state, resolution);
		} catch (RuntimeException ex) {
			Logger.warn("Failed to resolve interaction request " + requestId + ": "
				+ ex.getMessage(), ex, InteractionRecorder.class);
		}
	}
}
