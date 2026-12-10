/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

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
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * Runs one chat message without a window, as an account.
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
 * {@link #start(HeadlessChatRequest, CancellationToken)} sends the message and returns at once;
 * the run reports its end itself. {@link #run(HeadlessChatRequest, CancellationToken)} waits for
 * that end, for a caller that has to, such as a scheduled task. Nothing polls the run.
 * </p>
 *
 * <p>
 * The run works on a worker of the chat runs as the account of the request, whatever the calling
 * thread acts as by the time a worker takes it. It is stopped through its own cancellation token,
 * never by interrupting its thread: that thread may be reading the database, and an interrupt
 * during a read closes H2's file for the whole application.
 * </p>
 *
 * <p>
 * A background subagent the run started may work on after the run has ended. The caller's
 * cancellation token stops such subagents as well, and the listener of the request
 * ({@link HeadlessChatRequest#listener()}) hears what they ask until the last of them has ended.
 * </p>
 */
public final class HeadlessChatRun {

	/** The listener of a request that names none: the run's queue is still needed for its end. */
	private static final InteractionListener NO_LISTENER = new InteractionListener() {
		// Not interested in anything.
	};

	private HeadlessChatRun() {
		// Static utility class.
	}

	/**
	 * Sends the request's message as its account and returns at once.
	 *
	 * <p>
	 * The run acts as the account, with security checks on, from any calling thread - also from a
	 * job that works for the window of another user - and belongs to no window: it runs in a
	 * session of its own with the account's language and time zone, and its tools reach no window.
	 * </p>
	 *
	 * <p>
	 * The returned stage is completed with how the run ended, after the run's chat state was
	 * released. What the caller attaches to it runs on the queue that calls the request's listener,
	 * in a system context, after every call the listener got before the run ended; attached to a
	 * stage that is already complete, it runs at once on the attaching thread. The stage never
	 * completes exceptionally: a failed run ends as {@link Status#FAILED}. A run the installation
	 * has no room for ends at once, as {@link Status#FAILED} with the reason.
	 * </p>
	 *
	 * <p>
	 * Cancelling {@code cancel} stops the run through its own cancellation token and completes the
	 * stage with {@link Status#STOPPED} at once, without waiting for the run to wind down. After the
	 * run has ended, cancelling it stops the background subagents the run started and that still
	 * work, and their open approvals and questions end as cancelled.
	 * </p>
	 *
	 * @param request
	 *        What to send, as whom, and where to record it.
	 * @param cancel
	 *        Stops the run when cancelled, and after its end the run's subagents.
	 *        {@link CancellationToken#UNCANCELLABLE} for a run nobody stops.
	 * @return How the run ends.
	 * @throws TopLogicException
	 *         When the requested chat session could not be created or activated; nothing was sent
	 *         then.
	 */
	public static CompletionStage<HeadlessChatOutcome> start(HeadlessChatRequest request, CancellationToken cancel) {
		RunEnd end = begin(request, cancel);
		return end.result().thenApplyAsync(Function.identity(), end.queue()).minimalCompletionStage();
	}

	/**
	 * Sends the request's message as its account and blocks the calling thread until the run has
	 * ended or is stopped.
	 *
	 * <p>
	 * {@link #start(HeadlessChatRequest, CancellationToken)} for a caller that has to wait, such as
	 * a scheduled task. A run stopped through {@code cancel}, by an interrupt of the calling thread,
	 * or by the cancellation of the calling thread's {@link CancelScope} is stopped through its own
	 * cancellation token, and this method returns {@link Status#STOPPED} at once, without waiting
	 * for the run to wind down. An interrupt stays set on the calling thread. Neither an interrupt
	 * nor the scope cancels {@code cancel}: the run's subagents work on.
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
		RunEnd end = begin(request, cancel);
		try {
			return CancelScope.runInterruptibly(() -> end.result().get());
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return end.stop();
		} catch (ExecutionException ex) {
			throw new IllegalStateException("The end of a headless chat run could not be read.", ex.getCause());
		} catch (RuntimeException ex) {
			// The cancellation of the calling thread's scope, whatever exception the scope signals it
			// with.
			if (CancelScope.isCurrentCancelled()) {
				return end.stop();
			}
			throw ex;
		}
	}

	private static RunEnd begin(HeadlessChatRequest request, CancellationToken cancel) {
		return TLContextManager.inPersonContext(request.account(), () -> beginAsAccount(request, cancel));
	}

	private static RunEnd beginAsAccount(HeadlessChatRequest request, CancellationToken cancel) {
		Person account = request.account();
		ApprovalMode mode = request.approvalMode();
		InteractionDispatcher queue =
			new InteractionDispatcher(request.listener() == null ? NO_LISTENER : request.listener());
		InteractionListener listener = request.listener() == null ? null : queue;
		TaskProgressTracker tracker = new TaskProgressTracker();
		HeadlessSubagents subagents = null;
		RunEnd end = null;
		try {
			tracker.claim(account);
			tracker.setApprovalMode(mode);
			// Only AUTO_APPROVE is truly unattended. Any other mode says that a person will answer,
			// and any window of this account can: the run is then an ordinary attended one that
			// happens to have been started without a window.
			tracker.setUnattended(mode == ApprovalMode.AUTO_APPROVE);
			// Whatever the mode, no window shows this run: a sign-in at an MCP server is not asked.
			tracker.setWindowless(true);
			tracker.setInteractionListener(listener);

			SessionRecord record = request.session();
			TLObject session = record == null ? null : openSession(tracker, account, mode, record);
			// Only a recorded run has a registry, and with it subagents.
			SubagentJobRegistry registry = session == null ? null : tracker.getActiveSubagentRegistry();
			if (registry != null) {
				subagents = HeadlessSubagents.watch(registry, account, tracker.getActiveSessionId(), listener);
			}

			// No window: the run belongs to none, also when the calling thread works for one.
			SendResult sent = ChatProcessor.sendMessage(tracker, null, account.getName(), request.message(), null,
				request.options());
			if (sent.isBusy()) {
				throw new IllegalStateException("The chat of a headless run of '" + account.getName()
					+ "' is busy, although it was created for this run only.");
			}
			RunEnd started = new RunEnd(queue, tracker, subagents, cancel, session);
			end = started;
			if (sent.isRejected()) {
				Logger.info("Headless chat run of '" + account.getName() + "' refused: " + sent.getReason(),
					HeadlessChatRun.class);
				started.end(() -> new HeadlessChatOutcome(Status.FAILED, null, null, session, null, null,
					sent.getReasonKey()));
			} else {
				String taskId = sent.getTaskId();
				started.watch(tracker.getProcessingState(taskId), taskId);
			}
			return started;
		} finally {
			if (end == null) {
				release(subagents, cancel, tracker);
			}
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
	 * Releases the chat state of a run that has ended or never started: its subagents go on under
	 * the caller's token, and the chat state, which is this run's window, ends.
	 */
	private static void release(HeadlessSubagents subagents, CancellationToken cancel, TaskProgressTracker tracker) {
		try {
			if (subagents != null) {
				subagents.runReturned(cancel);
			}
		} finally {
			tracker.close();
		}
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

	/**
	 * The one end of a started run.
	 *
	 * <p>
	 * The run ends by itself, through the caller's token or through {@link #stop()}, and whichever
	 * comes first decides how it ended: it claims the end, releases the run's chat state, and only
	 * then completes {@link #result()}, so that whoever reads the result finds the state released.
	 * </p>
	 */
	private static final class RunEnd {

		private final InteractionDispatcher _queue;

		private final TaskProgressTracker _tracker;

		private final HeadlessSubagents _subagents;

		private final CancellationToken _cancel;

		private final TLObject _session;

		private final AtomicBoolean _claimed = new AtomicBoolean();

		private final CompletableFuture<HeadlessChatOutcome> _result = new CompletableFuture<>();

		/** The run; <code>null</code> for a run refused at its start. */
		private volatile AIProcessingState _state;

		private volatile String _taskId;

		/** What stops the run when the caller's token is cancelled; <code>null</code> for nothing. */
		private volatile CancelScope.Registration _stopOnCancel;

		RunEnd(InteractionDispatcher queue, TaskProgressTracker tracker, HeadlessSubagents subagents,
				CancellationToken cancel, TLObject session) {
			_queue = queue;
			_tracker = tracker;
			_subagents = subagents;
			_cancel = cancel;
			_session = session;
		}

		/** The queue the application's calls are made on. */
		InteractionDispatcher queue() {
			return _queue;
		}

		/** How the run ended; complete once its chat state was released. */
		CompletableFuture<HeadlessChatOutcome> result() {
			return _result;
		}

		/**
		 * Ends with the run when it ends by itself, and stops it when the caller's token is
		 * cancelled.
		 */
		void watch(AIProcessingState state, String taskId) {
			_state = state;
			_taskId = taskId;
			if (_cancel != CancellationToken.UNCANCELLABLE) {
				// Runs at once on this thread when the token is cancelled already.
				CancelScope.Registration stopOnCancel = _cancel.onCancel(this::stop);
				_stopOnCancel = stopOnCancel;
				if (_claimed.get()) {
					stopOnCancel.close();
				}
			}
			state.onEnded(() -> end(() -> outcome(state, _session, taskId)));
		}

		/**
		 * Stops the run as the stop button of a chat does, unless it has ended already.
		 *
		 * @return How the run ended: {@link Status#STOPPED}, or how it ended before.
		 */
		HeadlessChatOutcome stop() {
			end(() -> {
				Logger.info("Headless chat run " + _taskId + " is stopped by its caller.", HeadlessChatRun.class);
				_tracker.cancelRun(_state);
				return new HeadlessChatOutcome(Status.STOPPED, null, null, _session, _taskId, null, null);
			});
			// Not interruptible, and short: whoever claimed the end only releases the chat state
			// before setting it.
			return _result.join();
		}

		/**
		 * Claims the end of the run, releases its chat state and completes the {@link #result()}
		 * with the given outcome; does nothing when the run has ended already.
		 */
		void end(Supplier<HeadlessChatOutcome> outcome) {
			if (!_claimed.compareAndSet(false, true)) {
				return;
			}
			HeadlessChatOutcome result = null;
			try {
				CancelScope.Registration stopOnCancel = _stopOnCancel;
				if (stopOnCancel != null) {
					stopOnCancel.close();
				}
				result = outcome.get();
			} catch (RuntimeException ex) {
				Logger.error("The end of headless chat run " + _taskId + " could not be read.", ex,
					HeadlessChatRun.class);
				result = new HeadlessChatOutcome(Status.FAILED, null, null, _session, _taskId, ex, null);
			} finally {
				try {
					release(_subagents, _cancel, _tracker);
				} catch (RuntimeException ex) {
					Logger.error("The chat state of headless chat run " + _taskId + " could not be released.",
						ex, HeadlessChatRun.class);
				} finally {
					_result.complete(result);
				}
			}
		}
	}
}
