/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.run;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;

/**
 * Calls the {@link InteractionListener} of an application on a thread of its own, one call after
 * the other, in the order the stores tell this dispatcher.
 *
 * <p>
 * A store calls its listeners on the thread that asks or ends, which is the thread of a run or of
 * whoever answered, and a listener there must not block. The listener of an application sends a
 * message to a person, which may take its time, so it is called from a queue instead: one queue for
 * each listener, worked off on a thread of a daemon pool of this class, in a system context. The
 * listener therefore does not run as the person of the run, nor in that person's language.
 * </p>
 *
 * <p>
 * One dispatcher is attached to every store of a run, the run's own and those of its background
 * subagents, so that the calls of all of them arrive in one order. A call that fails is logged; the
 * run goes on, and the calls after it still arrive.
 * </p>
 *
 * <p>
 * As an {@link Executor} it runs what the application attached to the end of the run, on the same
 * queue: after every call the listener got before the run ended, never on the run's worker and
 * never on the thread that stopped the run.
 * </p>
 */
final class InteractionDispatcher implements InteractionListener, Executor {

	private static final AtomicInteger THREAD_NUMBER = new AtomicInteger();

	/**
	 * The threads the listeners are called on.
	 *
	 * <p>
	 * Daemon threads, so that a listener that never returns does not keep the process alive. The pool
	 * grows with the number of queues that have calls at the same time, which is the number of
	 * listeners of runs that are asking or ending at that moment.
	 * </p>
	 */
	private static final ExecutorService POOL = Executors.newCachedThreadPool(task -> {
		Thread thread = new Thread(task, "tl-chat-interaction-listener-" + THREAD_NUMBER.incrementAndGet());
		thread.setDaemon(true);
		return thread;
	});

	private final InteractionListener _listener;

	/** The calls not yet made; guarded by itself. */
	private final Queue<Runnable> _calls = new ArrayDeque<>();

	/** Whether a thread of the pool works off {@link #_calls}; guarded by {@link #_calls}. */
	private boolean _working;

	/**
	 * Creates an {@link InteractionDispatcher}.
	 *
	 * @param listener
	 *        The listener of the application.
	 */
	InteractionDispatcher(InteractionListener listener) {
		_listener = Objects.requireNonNull(listener);
	}

	@Override
	public void approvalAsked(PendingApproval approval) {
		enqueue(() -> _listener.approvalAsked(approval));
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		enqueue(() -> _listener.questionAsked(question));
	}

	@Override
	public void ended(String requestId, InteractionAnswer answer) {
		enqueue(() -> _listener.ended(requestId, answer));
	}

	@Override
	public void execute(Runnable call) {
		enqueue(Objects.requireNonNull(call));
	}

	private void enqueue(Runnable call) {
		synchronized (_calls) {
			_calls.add(call);
			if (_working) {
				return;
			}
			_working = true;
		}
		POOL.execute(this::workOff);
	}

	private void workOff() {
		ThreadContext.inSystemContext(InteractionDispatcher.class, () -> {
			for (Runnable call = next(); call != null; call = next()) {
				try {
					call.run();
				} catch (RuntimeException ex) {
					Logger.error("A call to an application at a headless chat run failed: " + ex.getMessage(), ex,
						InteractionDispatcher.class);
				}
			}
		});
	}

	/** The next call, or <code>null</code> when there is none, which ends the work of this thread. */
	private Runnable next() {
		synchronized (_calls) {
			Runnable call = _calls.poll();
			if (call == null) {
				_working = false;
			}
			return call;
		}
	}
}
