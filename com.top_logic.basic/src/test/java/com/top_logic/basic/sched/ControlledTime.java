/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sched;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.Delayed;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Executor whose time passes only in {@link #advance(long)}, together with a {@link #clock()} that
 * can additionally be {@link #setClock(long) changed}, as an administrator changes the system clock.
 *
 * <p>
 * Timers run in the thread calling {@link #advance(long)}.
 * </p>
 */
class ControlledTime extends AbstractExecutorService implements ScheduledExecutorService {

	private final PriorityQueue<Timer> _timers =
		new PriorityQueue<>(Comparator.<Timer> comparingLong(t -> t._time).thenComparingLong(t -> t._number));

	private long _elapsed;

	private long _clockOffset;

	private long _lastNumber;

	private boolean _shutdown;

	/** Creates a {@link ControlledTime} with the given time of the {@link #clock()}. */
	ControlledTime(long now) {
		_clockOffset = now;
	}

	/** The current time of the {@link #clock()}. */
	long now() {
		return _elapsed + _clockOffset;
	}

	/** Changes the time of the {@link #clock()} without letting time pass for the timers. */
	void setClock(long now) {
		_clockOffset = now - _elapsed;
	}

	/** Lets time pass and runs the timers that end within this time, each at its time. */
	void advance(long millis) {
		long end = _elapsed + millis;
		while (!_timers.isEmpty() && _timers.peek()._time <= end) {
			Timer timer = _timers.poll();
			_elapsed = Math.max(_elapsed, timer._time);
			timer.fire();
		}
		_elapsed = end;
	}

	/** The number of timers that have neither ended nor been cancelled. */
	int activeTimers() {
		return _timers.size();
	}

	/** The clock that shows {@link #now()}. */
	Clock clock() {
		return new Clock() {
			@Override
			public ZoneId getZone() {
				return ZoneOffset.UTC;
			}

			@Override
			public Clock withZone(ZoneId zone) {
				throw new UnsupportedOperationException();
			}

			@Override
			public Instant instant() {
				return Instant.ofEpochMilli(now());
			}
		};
	}

	@Override
	public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
		return add(new Timer(command, unit.toMillis(delay), 0));
	}

	@Override
	public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay, TimeUnit unit) {
		return add(new Timer(command, unit.toMillis(initialDelay), unit.toMillis(delay)));
	}

	private Timer add(Timer timer) {
		if (_shutdown) {
			throw new RejectedExecutionException("Shut down.");
		}
		_timers.add(timer);
		return timer;
	}

	@Override
	public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
		throw new UnsupportedOperationException();
	}

	@Override
	public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay, long period, TimeUnit unit) {
		throw new UnsupportedOperationException();
	}

	@Override
	public void execute(Runnable command) {
		command.run();
	}

	@Override
	public void shutdown() {
		_shutdown = true;
	}

	@Override
	public List<Runnable> shutdownNow() {
		shutdown();
		_timers.clear();
		return List.of();
	}

	@Override
	public boolean isShutdown() {
		return _shutdown;
	}

	@Override
	public boolean isTerminated() {
		return _shutdown;
	}

	@Override
	public boolean awaitTermination(long timeout, TimeUnit unit) {
		return _shutdown;
	}

	private class Timer extends FutureTask<Void> implements ScheduledFuture<Void> {

		final long _number = ++_lastNumber;

		long _time;

		private final long _period;

		Timer(Runnable command, long delay, long period) {
			super(command, null);
			_time = _elapsed + delay;
			_period = period;
		}

		void fire() {
			if (_period == 0) {
				run();
			} else if (runAndReset()) {
				_time = _elapsed + _period;
				_timers.add(this);
			}
		}

		@Override
		public boolean cancel(boolean mayInterruptIfRunning) {
			_timers.remove(this);
			return super.cancel(mayInterruptIfRunning);
		}

		@Override
		public long getDelay(TimeUnit unit) {
			return unit.convert(_time - _elapsed, TimeUnit.MILLISECONDS);
		}

		@Override
		public int compareTo(Delayed other) {
			return Long.compare(getDelay(TimeUnit.MILLISECONDS), other.getDelay(TimeUnit.MILLISECONDS));
		}

	}

}
