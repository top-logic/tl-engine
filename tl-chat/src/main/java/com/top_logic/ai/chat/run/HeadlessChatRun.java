/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatProcessor.AIProcessingState;
import com.top_logic.ai.chat.layout.ChatProcessor.SendResult;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.run.HeadlessChatOutcome.Status;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.AbortExecutionException;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Runs one chat message without a window, as an account, and waits for its end.
 *
 * <p>
 * The run goes the way a message sent in a chat window goes - the same agent, tools, approval
 * handling and recording - with what a window would bring made here: a chat state of its own,
 * bound to the account, and optionally a chat session the run is recorded in, so that it appears
 * in the account's chat history and can be opened and continued there. For background work: a
 * scheduled task ({@link com.top_logic.ai.chat.sched.AgentTask}), a service, a script.
 * </p>
 *
 * <p>
 * The run is stopped through its own cancellation token, never by interrupting its thread: that
 * thread may be reading the database, and an interrupt during a read closes H2's file for the whole
 * application.
 * </p>
 *
 * <p>
 * A background subagent the run started may work on after the run has returned. The caller's
 * cancellation token stops such subagents as well, and the listener of the request
 * ({@link HeadlessChatRequest#listener()}) hears what they ask until the last of them has ended.
 * </p>
 */
public final class HeadlessChatRun {

	/**
	 * How long to wait between two looks at the running agent.
	 *
	 * <p>
	 * The calling thread has nothing to do but notice that the run ended and that it was asked to
	 * stop. A second is short enough for both and cheap enough to spend on a run measured in
	 * minutes.
	 * </p>
	 */
	private static final long POLL_INTERVAL_MILLIS = 1000;

	private HeadlessChatRun() {
		// Static utility class.
	}

	/**
	 * Sends the request's message as its account and blocks the calling thread until the run has
	 * ended or is stopped.
	 *
	 * <p>
	 * The account is bound to the calling thread for the run, with security checks on; a caller in
	 * a system context needs no binding of its own. A run stopped through {@code cancel}, by an
	 * interrupt of the calling thread, or by the cancellation of the calling thread's
	 * {@link CancelScope} is stopped through its own cancellation token, and this method returns
	 * {@link Status#STOPPED} at once, without waiting for the run to wind down. An interrupt stays
	 * set on the calling thread.
	 * </p>
	 *
	 * <p>
	 * After this method has returned, cancelling {@code cancel} stops the background subagents the
	 * run started and that still work, and their open approvals and questions end as cancelled.
	 * </p>
	 *
	 * @param request
	 *        What to send, as whom, and where to record it.
	 * @param cancel
	 *        Stops the run when cancelled, for example by a timer of the caller, and after the return
	 *        the run's subagents. {@link CancellationToken#UNCANCELLABLE} for a run nobody stops.
	 * @return How the run ended.
	 * @throws TopLogicException
	 *         When the requested chat session could not be created or activated; nothing was sent
	 *         then.
	 */
	public static HeadlessChatOutcome run(HeadlessChatRequest request, CancellationToken cancel) {
		return TLContextManager.inPersonContext(request.account(), () -> runAsAccount(request, cancel));
	}

	private static HeadlessChatOutcome runAsAccount(HeadlessChatRequest request, CancellationToken cancel) {
		Person account = request.account();
		ApprovalMode mode = request.approvalMode();
		InteractionListener listener =
			request.listener() == null ? null : new InteractionDispatcher(request.listener());
		TaskProgressTracker tracker = new TaskProgressTracker();
		HeadlessSubagents subagents = null;
		try {
			tracker.claim(account);
			tracker.setApprovalMode(mode);
			// Only AUTO_APPROVE is truly unattended. Any other mode says that a person will answer,
			// and any window of this account can: the run is then an ordinary attended one that
			// happens to have been started without a window.
			tracker.setUnattended(mode == ApprovalMode.AUTO_APPROVE);
			tracker.setInteractionListener(listener);

			SessionRecord record = request.session();
			TLObject session = record == null ? null : openSession(tracker, account, mode, record);
			// Only a recorded run has a registry, and with it subagents.
			SubagentJobRegistry registry = session == null ? null : tracker.getActiveSubagentRegistry();
			if (registry != null) {
				subagents = HeadlessSubagents.watch(registry, account, tracker.getActiveSessionId(), listener);
			}

			SendResult sent = ChatProcessor.sendMessage(tracker, TLContextManager.getSubSession(),
				account.getName(), request.message(), null, request.options());
			if (sent.isBusy()) {
				throw new IllegalStateException("The chat of a headless run of '" + account.getName()
					+ "' is busy, although it was created for this run only.");
			}
			if (sent.isRejected()) {
				Logger.info("Headless chat run of '" + account.getName() + "' refused: " + sent.getReason(),
					HeadlessChatRun.class);
				return new HeadlessChatOutcome(Status.FAILED, null, null, session, null, null,
					sent.getReasonKey());
			}
			String taskId = sent.getTaskId();
			AIProcessingState state = tracker.getProcessingState(taskId);
			if (!awaitEnd(tracker, state, cancel)) {
				return new HeadlessChatOutcome(Status.STOPPED, null, null, session, taskId, null, null);
			}
			return outcome(state, session, taskId);
		} finally {
			if (subagents != null) {
				subagents.runReturned(cancel);
			}
			// The chat state is this run's window, and it ends here.
			tracker.close();
		}
	}

	/**
	 * Creates the chat session the run is recorded in and activates it on {@code tracker}.
	 */
	private static TLObject openSession(TaskProgressTracker tracker, Person account, ApprovalMode mode,
			SessionRecord record) {
		// With the run's mode: activating a chat that stores none would set the tracker to MANUAL.
		TLObject session = ChatHistoryService.createSession(record.title(), account, mode, record.subject());
		if (session == null) {
			throw new TopLogicException(I18NConstants.ERROR_SESSION_NOT_CREATED__TITLE.fill(record.title()));
		}
		// The row was written in a transaction of its own, at a revision newer than this thread's
		// stable read view. Without this the session the tracker is about to activate cannot be
		// found, and the run would be recorded nowhere.
		HistoryUtils.updateSessionRevision();
		String sessionId = session.tHandle().getObjectName().toExternalForm();
		if (!tracker.setActiveSessionId(sessionId, account)) {
			Logger.error("The chat session just created for '" + account.getName()
				+ "' could not be activated.", HeadlessChatRun.class);
			throw new TopLogicException(I18NConstants.ERROR_SESSION_NOT_CREATED__TITLE.fill(record.title()));
		}
		return session;
	}

	/**
	 * Waits for the run to end, or for it to be stopped.
	 *
	 * @return Whether the run ended by itself. {@code false} means it was stopped from here.
	 */
	private static boolean awaitEnd(TaskProgressTracker tracker, AIProcessingState state,
			CancellationToken cancel) {
		while (state.isProcessing()) {
			if (cancel.isCancelled()) {
				stop(tracker, state);
				return false;
			}
			try {
				CancelScope.sleep(POLL_INTERVAL_MILLIS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				stop(tracker, state);
				return false;
			} catch (AbortExecutionException ex) {
				// The scope of the calling thread was cancelled.
				stop(tracker, state);
				return false;
			}
		}
		return true;
	}

	/**
	 * Stops the run as the stop button of a chat does: its subagents, then the run, through its
	 * cancellation token.
	 */
	private static void stop(TaskProgressTracker tracker, AIProcessingState state) {
		Logger.info("Headless chat run " + state.getCurrentTaskId() + " is stopped by its caller.",
			HeadlessChatRun.class);
		tracker.cancelRun(state);
	}

	/** How a run that ended by itself ended. */
	private static HeadlessChatOutcome outcome(AIProcessingState state, TLObject session, String taskId) {
		StopReason stopReason = state.getStopReason();
		String answer = state.getLastAgentResponse();
		Throwable error = state.getError();
		if (error != null) {
			return new HeadlessChatOutcome(Status.FAILED, stopReason, answer, session, taskId, error, null);
		}
		// Told to stop from elsewhere: its cancel marker, the stop button of a window of the account,
		// the agent activity monitor.
		if (state.getCancellationToken().isCancelled() || stopReason == StopReason.ABORTED) {
			return new HeadlessChatOutcome(Status.STOPPED, stopReason, answer, session, taskId, null, null);
		}
		if (stopReason == StopReason.ERROR) {
			return new HeadlessChatOutcome(Status.FAILED, stopReason, answer, session, taskId, null,
				state.getFailure());
		}
		ResKey refusal = state.getRefusal();
		if (refusal != null) {
			// Refused at its start by a limit of the installation: the refusal of the send, only
			// reached after the send was accepted.
			return new HeadlessChatOutcome(Status.FAILED, stopReason, answer, session, taskId, null, refusal);
		}
		// No stop reason: a conversation answered by a backend, which reports no agent loop.
		Status status =
			stopReason == null || stopReason == StopReason.COMPLETE ? Status.COMPLETED : Status.INCOMPLETE;
		return new HeadlessChatOutcome(status, stopReason, answer, session, taskId, null, null);
	}
}
