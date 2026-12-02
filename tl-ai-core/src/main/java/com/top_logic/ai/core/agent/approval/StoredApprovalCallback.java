/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;

/**
 * The approval callback of a run whose person answers from outside the run: the wait is registered
 * in a {@link UserInteractionStore}, and the answer comes through
 * {@link com.top_logic.ai.core.interaction.Interactions}, from any channel and any node.
 *
 * <p>
 * The wait is registered in {@link #open(ApprovalRequest)}, which the agent loop calls before it
 * stores and announces the request, so an answer that comes the moment the request is shown finds
 * the run waiting (#944). Stopping the asking run ends the wait.
 * </p>
 *
 * <p>
 * At the deadline of the request the stored request decides: an answer that it took before counts,
 * also when it reaches the wait only after the deadline. Else the request is timed out, and a later
 * answer is refused.
 * </p>
 */
@FrameworkInternal
public class StoredApprovalCallback implements ApprovalCallback {

	/** The resolution of a declined call; a comment follows it after a colon. */
	private static final String REJECTED = ApprovalOutcome.REJECTED.name();

	private final UserInteractionStore _runStore;

	/**
	 * Creates a {@link StoredApprovalCallback}.
	 *
	 * @param runStore
	 *        The store of the run; used where the asking thread has no store bound.
	 */
	public StoredApprovalCallback(UserInteractionStore runStore) {
		_runStore = runStore;
	}

	@Override
	public ApprovalResult requestApproval(ApprovalRequest request) {
		try (ApprovalWait wait = open(request)) {
			return wait.await();
		}
	}

	@Override
	public ApprovalWait open(ApprovalRequest request) {
		Logger.debug(() -> "Approval requested for tool '" + request.toolName()
			+ "' (mode=" + request.mode() + ", approvalRequestId="
			+ request.approvalRequestId() + "). Blocking until user responds.",
			StoredApprovalCallback.class);
		// The store bound on the asking thread, not the one this run was started with: a background
		// subagent inherits this callback, and it asks through its job's own store, which outlives
		// this run's turn. On the run's own thread both are the same.
		UserInteractionStore bound = UserInteractionStoreBinding.getStore();
		UserInteractionStore store = bound != null ? bound : _runStore;
		CompletableFuture<String> future = store.registerApproval(request);
		return new ApprovalWait() {
			@Override
			public ApprovalResult await() {
				return awaitAnswer(request, future);
			}

			@Override
			public void close() {
				// Nobody waits on this future any more. Answering removes the registration already,
				// this drops it on every other exit so that a timed-out approval does not linger as a
				// phantom in getPendingApprovals().
				store.discardApproval(request.approvalRequestId());
			}
		};
	}

	private static ApprovalResult awaitAnswer(ApprovalRequest request, CompletableFuture<String> future) {
		try {
			// Stopping the asking run ends this wait - the lead, or the background subagent that
			// asks on its own thread with its own token.
			String response = RunCancellationBinding.await(future,
				request.timeout().toMillis(), TimeUnit.MILLISECONDS);
			Logger.info("Approval response for '" + request.toolName()
				+ "': " + response, StoredApprovalCallback.class);
			return result(response);
		} catch (TimeoutException e) {
			// The stored request is the one truth: an answer that it took just before the deadline
			// counts, also when it reaches this wait only now.
			String stored = InteractionRecorder.timeOut(request.approvalRequestId());
			if (stored != null) {
				Logger.info("Approval for '" + request.toolName() + "' was answered before its deadline: "
					+ stored, StoredApprovalCallback.class);
				return result(stored);
			}
			Logger.warn("Approval timed out for tool '" + request.toolName() + "'.",
				StoredApprovalCallback.class);
			return new ApprovalResult.TimedOut();
		} catch (CancellationException e) {
			// The run was stopped; the loop sees its token and ends the turn.
			return new ApprovalResult.TimedOut();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new ApprovalResult.TimedOut();
		} catch (ExecutionException e) {
			Logger.error("Approval future failed for tool '" + request.toolName()
				+ "': " + e.getMessage(), e, StoredApprovalCallback.class);
			return new ApprovalResult.TimedOut();
		}
	}

	/**
	 * The stored resolution of a declined call: {@code REJECTED}, or {@code REJECTED: <comment>}.
	 *
	 * <p>
	 * The one place of this format: {@link #result(String)} reads it back.
	 * </p>
	 *
	 * @param comment
	 *        Why the person declined; <code>null</code> or blank for no comment.
	 */
	public static String rejection(String comment) {
		return comment == null || comment.isBlank() ? REJECTED : REJECTED + ": " + comment.strip();
	}

	/**
	 * The decision of a stored approval resolution: {@code APPROVED}, {@code APPROVED_FOR_SESSION},
	 * or a {@link #rejection(String) rejection}.
	 */
	static ApprovalResult result(String response) {
		if (response == null) {
			return new ApprovalResult.TimedOut();
		}
		if (ApprovalOutcome.APPROVED.name().equals(response)) {
			return new ApprovalResult.Approved();
		}
		if (ApprovalOutcome.APPROVED_FOR_SESSION.name().equals(response)) {
			return new ApprovalResult.ApprovedForSession();
		}
		if (response.startsWith(REJECTED + ":")) {
			return new ApprovalResult.Rejected(response.substring(REJECTED.length() + 1).strip());
		}
		if (REJECTED.equals(response)) {
			return new ApprovalResult.Rejected("");
		}
		return new ApprovalResult.Rejected(response);
	}
}
