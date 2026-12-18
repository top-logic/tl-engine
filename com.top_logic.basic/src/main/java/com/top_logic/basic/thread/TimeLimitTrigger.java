/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.thread;

import java.time.Duration;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.sched.SchedulerService;

/**
 * {@link CancelTrigger} that cancels a scope when a time limit has passed since it was started.
 *
 * <p>
 * The trigger sets the end of the time limit as {@link CancelScope#getDeadline() deadline} of the
 * scope - unless the scope has an earlier one -, so that blocking work that cannot watch the scope,
 * e.g. a database query, gets the time left as its timeout. A task of the {@link SchedulerService}
 * cancels the scope when the time is up. Without a running {@link SchedulerService} nothing
 * measures the time: the trigger does nothing.
 * </p>
 */
public final class TimeLimitTrigger implements CancelTrigger {

	private final Duration _limit;

	private final String _reason;

	/**
	 * Creates a {@link TimeLimitTrigger} that cancels with a reason naming the limit.
	 *
	 * @param limit
	 *        The time the work may take.
	 */
	public TimeLimitTrigger(Duration limit) {
		this(limit, "Aborted: it ran longer than the limit of " + seconds(limit) + " s.");
	}

	/**
	 * Creates a {@link TimeLimitTrigger}.
	 *
	 * @param limit
	 *        The time the work may take.
	 * @param reason
	 *        The reason the scope is cancelled with.
	 */
	public TimeLimitTrigger(Duration limit, String reason) {
		if (limit.isNegative()) {
			throw new IllegalArgumentException("A time limit must not be negative: " + limit);
		}
		_limit = limit;
		_reason = reason;
	}

	/**
	 * The time the work may take.
	 */
	public Duration getLimit() {
		return _limit;
	}

	@Override
	public CancelScope.Registration start(CancelScope scope) {
		if (!SchedulerService.Module.INSTANCE.isActive()) {
			return () -> {
				// Nothing started.
			};
		}
		long millis = _limit.toMillis();
		long deadline = System.currentTimeMillis() + millis;
		if (deadline < scope.getDeadline()) {
			scope.setDeadline(deadline);
		}
		Timer timer = new Timer(scope, _reason);
		timer.start(millis);
		return timer;
	}

	/**
	 * The given time in seconds, without fraction if it is a whole number of seconds.
	 */
	public static String seconds(Duration duration) {
		long millis = duration.toMillis();
		if (millis % 1000 == 0) {
			return Long.toString(millis / 1000);
		}
		return Double.toString(millis / 1000.0);
	}

	/** The running time limit of one scope. */
	private static final class Timer implements CancelScope.Registration {

		private final CancelScope _scope;

		private final String _reason;

		private ScheduledFuture<?> _task;

		/** Whether {@link #close()} was called; guarded by {@code this}. */
		private boolean _closed;

		Timer(CancelScope scope, String reason) {
			_scope = scope;
			_reason = reason;
		}

		void start(long millis) {
			_task = SchedulerService.getInstance().schedule(this::timeUp, millis, TimeUnit.MILLISECONDS);
		}

		private void timeUp() {
			synchronized (this) {
				if (_closed) {
					// The work ended while the task fired: what it returned must not be cancelled
					// later.
					return;
				}
				_scope.cancel(_reason);
			}
		}

		@Override
		public void close() {
			synchronized (this) {
				_closed = true;
			}
			_task.cancel(false);
		}
	}

}
