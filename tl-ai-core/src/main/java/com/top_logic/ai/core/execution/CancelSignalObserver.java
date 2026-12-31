/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.execution.AgentExecutionStore.StopSignal;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;

/**
 * {@link AgentEventListener} that turns a persisted cancel request into a local
 * {@link CancellationToken#cancel() token cancellation}, making async runs cancellable across a
 * cluster.
 *
 * <p>
 * A cancel is requested from any node by committing the running execution's
 * {@link AgentExecution#getCancelRequested() cancel marker} (see
 * {@link AgentExecutionStore#requestCancel(AgentExecution)}). This observer runs on the very node
 * executing the job - it holds that run's {@link CancellationToken} - and reads the marker at KB
 * HEAD (see {@link AgentExecutionStore#isCancelRequested(AgentExecution)}). When it finds the marker
 * set, or the execution or its session deleted, it cancels the token, which the agent loop already
 * honors between turns, during tool execution and during backoff waits: the run stops and finalizes as
 * {@code CANCELLED}.
 * </p>
 *
 * <p>
 * The marker is polled on a fixed time cadence for the whole lifetime of the run (started on
 * {@link AgentEvent.RunStarted}, stopped on {@link AgentEvent.RunCompleted} or {@link #close()}),
 * <em>not</em> only at turn boundaries. A turn-boundary-only check is not enough: a run that sits
 * inside a single long turn - one long LLM stream or a long-running tool call - never crosses a
 * boundary, so the committed marker would never be read and the run would stay {@code RUNNING}
 * forever. The time-based poll guarantees the token flips within a bounded delay regardless of
 * where the run currently is. As an optimization the marker is additionally polled on each
 * {@link AgentEvent.TurnStarted}, so a cancel that lands right before a boundary takes effect
 * immediately rather than waiting for the next tick. The same holds after a person answered what the
 * run asked ({@link ExecutionHandle#isStopRequested()}): nothing is executed on an approval of a run
 * that is to stop.
 * </p>
 *
 * <p>
 * Cluster-safe: the request crosses nodes via the persisted marker; the running node observes it at
 * HEAD (a read routed through the store's writer-thread system interaction) and stops its own run.
 * The poll is coarse (one HEAD read per {@link #POLL_INTERVAL_MS} plus one per turn), keeping the
 * writer thread lightly loaded.
 * </p>
 *
 * <p>
 * {@link AgentRunner} attaches one observer to each run it starts, the TL-Script function
 * {@code aiChat} one to the run of each call, and {@code com.top_logic.ai.chat.backend.BackendRun} one
 * to each chat run of an external backend. All of them close it with the run.
 * </p>
 */
public final class CancelSignalObserver implements AgentEventListener, AutoCloseable {

	/**
	 * How often the persisted cancel marker is polled at HEAD while the run is in flight. Bounds
	 * the worst-case delay between a cancel request and the local token being flipped when the run
	 * is busy inside a single long turn: about two intervals, because a tick takes the result of the
	 * read that the tick before it queued.
	 */
	static final long POLL_INTERVAL_MS = 1000;

	private final ExecutionHandle _handle;

	private final CancellationToken _token;

	/** The recurring poll while the run is in flight; guarded by {@code this}. */
	private ScheduledFuture<?> _pollTask;

	/**
	 * The marker read that the last tick queued, until a tick takes its result. Only the ticks of
	 * {@link #_pollTask} set it, and they never overlap; {@link #close()} cancels it.
	 */
	private volatile Future<StopSignal> _queuedRead;

	private final AgentSession _session;

	/** Whether the session of the run was found deleted. */
	private volatile boolean _sessionDeleted;

	/**
	 * Creates a {@link CancelSignalObserver}.
	 *
	 * @param handle
	 *        The run's execution holder; the observed {@link AgentExecution} appears here once the
	 *        run has started. Must not be <code>null</code>.
	 * @param token
	 *        The local cancellation token of the run to flip when a cancel is observed. Must not be
	 *        <code>null</code>.
	 * @param session
	 *        The session the run is recorded in, whose deletion stops the run also when the run has no
	 *        record; <code>null</code> when the run is not recorded or its session is not known.
	 */
	public CancelSignalObserver(ExecutionHandle handle, CancellationToken token, AgentSession session) {
		_handle = handle;
		_token = token;
		_session = session;
		handle.setStopCheck(this::checkStop);
	}

	@Override
	public void onEvent(AgentEvent event) {
		if (event instanceof AgentEvent.RunStarted) {
			startPolling();
		} else if (event instanceof AgentEvent.RunCompleted) {
			stopPolling();
		} else if (event instanceof AgentEvent.TurnStarted) {
			pollCancelMarker();
		}
	}

	/**
	 * Observes the marker from now on, for a run that has a record and waits for a worker.
	 *
	 * <p>
	 * Ends with {@link #close()}, when the run starts and gets an observer of its own.
	 * </p>
	 */
	public void watch() {
		startPolling();
	}

	/**
	 * Stops the poll, also for a run that ended without {@link AgentEvent.RunCompleted}.
	 *
	 * <p>
	 * A run can end without that event: the agent loop sends none when an {@link Error} ends it, and
	 * an external backend that throws or returns early sends none either. Close the observer when
	 * the run is over, so that the poll does not go on for the life of the application.
	 * </p>
	 *
	 * <p>
	 * A run that was stopped because its session is deleted lets go of what the process holds of the
	 * conversation here, on its own thread: {@link AgentExecutionStore#forgetDeletedSession(AgentSession)}.
	 * </p>
	 */
	@Override
	public void close() {
		stopPolling();
		// A read still queued on the writer is of no use any more.
		Future<StopSignal> read = _queuedRead;
		if (read != null) {
			read.cancel(false);
		}
		if (_sessionDeleted && AgentExecutionStore.Module.INSTANCE.isActive()) {
			AgentExecutionStore.getInstance().forgetDeletedSession(_session);
		}
	}

	/**
	 * Starts the recurring marker poll (idempotent). Runs only while
	 * {@link SchedulerService} is available; without it the per-turn poll still applies.
	 */
	private synchronized void startPolling() {
		if (_pollTask != null || !SchedulerService.Module.INSTANCE.isActive()) {
			return;
		}
		_pollTask = SchedulerService.getInstance().scheduleWithFixedDelay(this::onTick,
			POLL_INTERVAL_MS, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS);
	}

	/** Stops the recurring marker poll (idempotent). */
	private synchronized void stopPolling() {
		if (_pollTask != null) {
			_pollTask.cancel(false);
			_pollTask = null;
		}
	}

	/** The answer to {@link ExecutionHandle#isStopRequested()}. */
	private boolean checkStop() {
		pollCancelMarker();
		return _token.isCancelled();
	}

	/**
	 * Reads the marker at the start of a turn and after the answer of a person, and waits for the read.
	 *
	 * <p>
	 * Runs on the run's own thread, before the turn's model call or the approved tool, which a set
	 * marker then saves.
	 * </p>
	 */
	private void pollCancelMarker() {
		if (_token.isCancelled()) {
			stopPolling();
			return;
		}
		AgentExecution execution = _handle.get();
		if (!isRecorded(execution)) {
			return;
		}
		try {
			cancelRunOn(AgentExecutionStore.getInstance().stopSignal(execution, _session));
		} catch (RuntimeException ex) {
			warnReadFailed(ex);
		}
	}

	/**
	 * A tick of the timer, on a thread that the {@link SchedulerService} shares with the whole
	 * application.
	 *
	 * <p>
	 * Never waits for the store's writer, which can be busy with commits for seconds: the tick takes
	 * the result of the read that the tick before it queued, and queues the next read. While that
	 * read is still queued, a tick does nothing, so that a busy writer gets one read of this run and
	 * not one for each tick.
	 * </p>
	 */
	private void onTick() {
		if (_token.isCancelled()) {
			stopPolling();
			return;
		}
		AgentExecution execution = _handle.get();
		if (!isRecorded(execution)) {
			return;
		}
		Future<StopSignal> read = _queuedRead;
		if (read != null && !read.isDone()) {
			return;
		}
		_queuedRead = null;
		if (read != null && read.isCancelled()) {
			// Cancelled by close(): the run is over, nothing to report.
			return;
		}
		try {
			// A read that is done: get() does not wait.
			if (read != null && cancelRunOn(read.get())) {
				return;
			}
			_queuedRead = AgentExecutionStore.getInstance().queueStopSignal(execution, _session);
		} catch (ExecutionException ex) {
			warnReadFailed(ex.getCause());
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		} catch (RuntimeException ex) {
			warnReadFailed(ex);
		}
	}

	/** Whether there is something to read a stop from. */
	private boolean isRecorded(AgentExecution execution) {
		return (execution != null || _session != null) && AgentExecutionStore.Module.INSTANCE.isActive();
	}

	/** Stops the run if the given signal says so; answers whether it does. */
	private boolean cancelRunOn(StopSignal signal) {
		if (signal == StopSignal.NONE) {
			return false;
		}
		if (signal == StopSignal.SESSION_DELETED) {
			_sessionDeleted = true;
		}
		_token.cancel();
		stopPolling();
		return true;
	}

	/** Observing the marker is best-effort: a failed read must not disturb the run. */
	private static void warnReadFailed(Throwable ex) {
		Logger.warn("Failed to read cancel marker of a running agent execution: " + ex.getMessage(), ex,
			CancelSignalObserver.class);
	}
}
