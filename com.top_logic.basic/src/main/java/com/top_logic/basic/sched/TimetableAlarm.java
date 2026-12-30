/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sched;

import java.util.Objects;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.Logger;
import com.top_logic.basic.sched.Timetable.Slot;

/**
 * Calls the owner of a {@link Timetable} when an entry is due.
 *
 * <p>
 * The alarm follows the changes of its timetable: If an earlier date is added, the owner is called
 * at the earlier date. It uses timers of the given {@link ScheduledExecutorService} and occupies no
 * thread while waiting, so that many alarms can share a small thread pool, e.g. the one of the
 * {@link SchedulerService}.
 * </p>
 *
 * <p>
 * An owner can rely on the following:
 * </p>
 *
 * <ul>
 * <li>It is called when the {@link Timetable#getNextDate() next date} is reached, never before this
 * date according to the clock of the timetable. After such a call, the alarm expects the owner to
 * {@link Timetable#takeDue() take the due entries}, in the call or later in another thread. Until
 * it has done so, it is not called for entries that become due in the meantime, since it receives
 * them together with the others. Only the following check still calls it.</li>
 * <li>It is additionally called every {@link Timetable#getCheckInterval() check interval}, whether or
 * not an entry is due. Such a call repeats a request that the owner has not followed, and gives it
 * the opportunity to {@link Timetable#recalculate(java.util.function.ToLongFunction) recalculate} its
 * dates.</li>
 * <li>A failing call is logged and does not end the alarm.</li>
 * <li>No call starts after {@link #close()}. A call already in progress in another thread is not
 * waited for.</li>
 * </ul>
 *
 * <p>
 * The owner must be prepared for the following:
 * </p>
 *
 * <ul>
 * <li>The call happens in a thread of the executor. It must return quickly and hand over the actual
 * work to another thread, because all users of the executor wait for a free thread.</li>
 * <li>Two calls may overlap, and {@link Timetable#takeDue()} may return an empty list in a
 * call.</li>
 * </ul>
 *
 * <p>
 * All methods can be called from any thread. The alarm holds no lock while it calls the owner.
 * </p>
 */
public final class TimetableAlarm implements AutoCloseable {

	private final Timetable<?> _timetable;

	private final ScheduledExecutorService _executor;

	private final Runnable _owner;

	private final Timetable.Listener _listener = earlier -> onChange();

	/** The timer of the regular check. */
	private Future<?> _check;

	/** The timer for the next date, <code>null</code> if there is none. */
	private DateTimer _timer;

	/**
	 * The due entry, for which the owner has been called, as long as it is the first one of the
	 * timetable.
	 */
	private Slot<?> _announced;

	private boolean _closed;

	private TimetableAlarm(Timetable<?> timetable, ScheduledExecutorService executor, Runnable owner) {
		_timetable = Objects.requireNonNull(timetable);
		_executor = Objects.requireNonNull(executor);
		_owner = Objects.requireNonNull(owner);
	}

	/**
	 * Creates an alarm that is active until it is {@link #close() closed}.
	 *
	 * @param timetable
	 *        The timetable to observe.
	 * @param executor
	 *        Provides the timers. The alarm does not shut it down.
	 * @param owner
	 *        Is called when an entry is due, see the class comment.
	 * @throws RejectedExecutionException
	 *         If the executor has been shut down.
	 */
	public static TimetableAlarm open(Timetable<?> timetable, ScheduledExecutorService executor, Runnable owner) {
		TimetableAlarm result = new TimetableAlarm(timetable, executor, owner);
		result.start();
		return result;
	}

	private synchronized void start() {
		long interval = _timetable.getCheckInterval();
		_check = _executor.scheduleWithFixedDelay(this::onCheck, interval, interval, TimeUnit.MILLISECONDS);
		_timetable.addListener(_listener);
		updateTimer();
	}

	/**
	 * Ends the calls of the owner. Closing an alarm again has no effect.
	 */
	@Override
	public synchronized void close() {
		if (_closed) {
			return;
		}
		_closed = true;
		_timetable.removeListener(_listener);
		_check.cancel(false);
		cancelTimer();
		_announced = null;
	}

	private synchronized void onChange() {
		updateTimer();
	}

	private void onCheck() {
		synchronized (this) {
			if (_closed) {
				return;
			}
			// The delay of the timer is wrong, if the clock has been changed.
			cancelTimer();
			if (!announceDue()) {
				updateTimer();
			}
		}
		callOwner();
	}

	private void onDate(DateTimer timer) {
		synchronized (this) {
			if (_timer != timer) {
				// Replaced or cancelled, while it was about to run.
				return;
			}
			_timer = null;
			if (!announceDue()) {
				// The entry has been removed or postponed, or the clock has been set back.
				updateTimer();
				return;
			}
		}
		callOwner();
	}

	/**
	 * Remembers that the owner is called for the first entry.
	 *
	 * @return Whether the first entry is due.
	 */
	private boolean announceDue() {
		Slot<?> first = _timetable.first();
		if (first == null || _timetable.delayUntil(first.date()) > 0) {
			return false;
		}
		_announced = first;
		return true;
	}

	/**
	 * Ensures that there is a timer that ends not later than the next date.
	 *
	 * <p>
	 * A timer that ends too early is kept: It is replaced when it ends, which is cheaper than
	 * replacing it with each change of the timetable.
	 * </p>
	 */
	private void updateTimer() {
		if (_closed) {
			return;
		}
		Slot<?> first = _timetable.first();
		if (first != null && first == _announced) {
			return;
		}
		_announced = null;
		if (first == null || (_timer != null && _timer._date <= first.date())) {
			return;
		}
		cancelTimer();
		DateTimer timer = new DateTimer(first.date());
		_timer = timer;
		try {
			timer._handle =
				_executor.schedule(timer, _timetable.delayUntil(first.date()), TimeUnit.MILLISECONDS);
		} catch (RejectedExecutionException ex) {
			// Must not fail in the thread that has changed the timetable.
			Logger.warn("Closing the alarm of a timetable, because its executor accepts no more timers.", ex,
				TimetableAlarm.class);
			close();
		}
	}

	private void cancelTimer() {
		DateTimer timer = _timer;
		_timer = null;
		if (timer != null && timer._handle != null) {
			timer._handle.cancel(false);
		}
	}

	private void callOwner() {
		try {
			_owner.run();
		} catch (Throwable ex) {
			Logger.error("The owner of a timetable failed to process its alarm: " + ex.getMessage(), ex,
				TimetableAlarm.class);
		}
	}

	/** Timer for a single date. */
	private final class DateTimer implements Runnable {

		final long _date;

		/** Guarded by the {@link TimetableAlarm}. */
		Future<?> _handle;

		DateTimer(long date) {
			_date = date;
		}

		@Override
		public void run() {
			onDate(this);
		}

	}

}
