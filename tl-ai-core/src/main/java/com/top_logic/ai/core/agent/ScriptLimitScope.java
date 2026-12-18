/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.time.Duration;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.EvalCancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * The {@link EvalCancelScope} one tool call of an agent run evaluates TL-Script in.
 *
 * <p>
 * The TL-Script evaluation checks the {@link EvalCancelScope} of its thread before each expression
 * and checks each collection it builds. This scope is bound to the thread for the time of one tool
 * call and
 * </p>
 * <ul>
 * <li>is cancelled when the run is cancelled (its parent),</li>
 * <li>is cancelled when the call takes longer than the time limit, which it carries as its
 * {@link CancelScope#getDeadline() deadline},</li>
 * <li>carries the limits for collections and for the nesting of expressions.</li>
 * </ul>
 *
 * <p>
 * It is bound as the scope of TL-Script only, not as the general {@link CancelScope#current() scope
 * of the thread}: what else the tool does - an HTTP request, waiting for a user - is not limited by
 * it.
 * </p>
 *
 * <p>
 * {@link #close()} unbinds the scope and ends its links: a function value the script returned and
 * that is evaluated later still sees the scope, but the scope no longer cancels itself.
 * </p>
 *
 * @see AgentRuntimeService#getScriptLimits()
 */
public final class ScriptLimitScope implements AutoCloseable {

	/**
	 * The limits of a {@link ScriptLimitScope}.
	 *
	 * @param timeLimit
	 *        How long the scope may live before it is cancelled; {@code null} for no limit.
	 * @param maxElements
	 *        The {@link CancelScope#getMaxElements() limit for one collection}; zero for no limit.
	 * @param maxTotalElements
	 *        The {@link CancelScope#getMaxTotalElements() limit for all collections together}; zero
	 *        for no limit.
	 * @param maxDepth
	 *        The {@link CancelScope#getMaxDepth() limit for the nesting of expressions}; zero for no
	 *        limit.
	 */
	public record Limits(Duration timeLimit, int maxElements, long maxTotalElements, int maxDepth) {

		/** No limit at all. */
		public static final Limits NONE = new Limits(null, 0, 0, 0);

	}

	private final CancelScope _scope;

	private CancelScope.Registration _parentLink;

	private ScheduledFuture<?> _timer;

	/** Whether {@link #close()} was called; guarded by {@code this}. */
	private boolean _closed;

	private ThreadLocalBinding<CancelScope>.Handle _binding;

	private ScriptLimitScope(CancelScope parent, Limits limits) {
		CancelScope scope = new CancelScope();
		if (limits.maxElements() > 0) {
			scope.setMaxElements(limits.maxElements());
		}
		if (limits.maxTotalElements() > 0) {
			scope.setMaxTotalElements(limits.maxTotalElements());
		}
		if (limits.maxDepth() > 0) {
			scope.setMaxDepth(limits.maxDepth());
		}
		_scope = scope;
		try {
			if (parent != null) {
				_parentLink =
					parent.onCancel(() -> scope.cancel("Script evaluation aborted: the run was cancelled."));
			}
			Duration timeLimit = limits.timeLimit();
			if (timeLimit != null && SchedulerService.Module.INSTANCE.isActive()) {
				String reason =
					"Script evaluation aborted: it ran longer than the limit of " + seconds(timeLimit) + " s.";
				// Tells a database query the time it has left, see CancelScope#getDeadline().
				scope.setDeadline(System.currentTimeMillis() + timeLimit.toMillis());
				_timer = SchedulerService.getInstance().schedule(() -> timeUp(reason),
					timeLimit.toMillis(), TimeUnit.MILLISECONDS);
			}
			_binding = EvalCancelScope.bind(scope);
		} catch (RuntimeException ex) {
			close();
			throw ex;
		}
	}

	/**
	 * Opens a new scope and binds it to the current thread as {@link EvalCancelScope}.
	 *
	 * @param parent
	 *        The scope whose cancellation cancels the new one, typically the token of the run;
	 *        {@code null} for none.
	 * @param limits
	 *        The limits of the new scope. Without a running {@link SchedulerService} nothing measures
	 *        the time, and there is no time limit.
	 * @return The open scope, to be closed by the caller.
	 */
	public static ScriptLimitScope open(CancelScope parent, Limits limits) {
		return new ScriptLimitScope(parent, limits);
	}

	private void timeUp(String reason) {
		synchronized (this) {
			if (_closed) {
				// The call ended while the timer fired: what it returned must not be cancelled later.
				return;
			}
			_scope.cancel(reason);
		}
	}

	private static String seconds(Duration timeLimit) {
		long millis = timeLimit.toMillis();
		if (millis % 1000 == 0) {
			return Long.toString(millis / 1000);
		}
		return Double.toString(millis / 1000.0);
	}

	/**
	 * The scope bound while this one is open.
	 */
	public CancelScope scope() {
		return _scope;
	}

	@Override
	public void close() {
		synchronized (this) {
			_closed = true;
		}
		if (_timer != null) {
			_timer.cancel(false);
		}
		if (_parentLink != null) {
			_parentLink.close();
		}
		if (_binding != null) {
			_binding.close();
		}
	}

}
