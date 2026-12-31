/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.CancelTrigger;

/**
 * The work that started an agent run or a tool on its own thread and waits for it: a script, a job, a
 * scheduled task, or a tool of another run.
 *
 * <p>
 * Such work is stopped through the {@link CancelScope#current() cancel scope} of its thread. The run
 * has a {@link CancellationToken} of its own, which is the current scope of the thread while the run
 * goes on. This class connects the two for the time of the call: cancelling the caller cancels the run,
 * also while it waits for the model. The reverse does not hold: a run that is stopped by itself, e.g.
 * by the cancel marker of its record, leaves its caller alone.
 * </p>
 *
 * <pre>
 * WaitingCaller caller = WaitingCaller.connect(token);
 * try (AgentEnvironment env = AgentEnvironment.openEphemeral(token)) {
 *     // run the agent
 * } catch (RuntimeException ex) {
 *     caller.checkCancelled(ex);
 *     throw ex;
 * } finally {
 *     caller.close();
 * }
 * </pre>
 *
 * <p>
 * How the call ends belongs to the caller: {@link #checkCancelled(Throwable)} throws the cancellation
 * of the caller's own scope, with its exception type and its reason, instead of the failure that the
 * cancelled run ended with.
 * </p>
 *
 * <p>
 * A run that goes on independently of what started it, e.g. on a thread of its own, is not connected.
 * </p>
 */
public final class WaitingCaller implements AutoCloseable {

	/** The reason the token of the run is cancelled with. */
	private static final String REASON = "The caller of the run was cancelled.";

	/** The scope of the caller, <code>null</code> if the thread runs in none. */
	private final CancelScope _scope;

	/** What cancels the run with the caller, <code>null</code> without a scope or after closing. */
	private CancelScope.Registration _registration;

	private WaitingCaller(CancelScope scope, CancelScope.Registration registration) {
		_scope = scope;
		_registration = registration;
	}

	/**
	 * Lets the cancellation of the current thread's {@link CancelScope#current() scope} cancel the
	 * given run, until {@link #close()}.
	 *
	 * <p>
	 * To be called before the run binds its own token to the thread. Without a scope on the thread,
	 * nothing is connected.
	 * </p>
	 *
	 * @param run
	 *        The token of the run that is about to start. It is cancelled at once if the caller is
	 *        cancelled while this method runs.
	 * @throws RuntimeException
	 *         The cancellation of the caller, if it is cancelled already. The run must not start then.
	 */
	public static WaitingCaller connect(CancellationToken run) {
		CancelScope scope = CancelScope.current();
		if (scope == null) {
			return new WaitingCaller(null, null);
		}
		scope.checkCancelled();
		return new WaitingCaller(scope, CancelTrigger.parent(scope, REASON).start(run));
	}

	/**
	 * Throws the cancellation of the caller, if it is cancelled.
	 *
	 * @see CancelScope#checkCancelled()
	 */
	public void checkCancelled() {
		if (_scope != null) {
			_scope.checkCancelled();
		}
	}

	/**
	 * Throws the cancellation of the caller, if it is cancelled, for a run that ended with the given
	 * failure.
	 *
	 * @param failure
	 *        What the run ended with, the cause of the thrown cancellation.
	 * @see CancelScope#checkCancelled(Throwable)
	 */
	public void checkCancelled(Throwable failure) {
		if (_scope != null) {
			_scope.checkCancelled(failure);
		}
	}

	/** Disconnects the run from the caller. */
	@Override
	public void close() {
		CancelScope.Registration registration = _registration;
		_registration = null;
		if (registration != null) {
			registration.close();
		}
	}
}
