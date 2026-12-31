/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sched;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToLongFunction;

/**
 * Plan of entries, each with the next date at which something has to be done for it.
 *
 * <p>
 * A timetable tells which entries are due ({@link #takeDue()}) and how long its owner can wait
 * before looking again ({@link #getDelay()}). It neither executes anything nor waits itself: It
 * needs no thread, no service and no database, and the time is taken from the {@link Clock} passed
 * to it. An application can therefore use any number of timetables at the same time. An owner
 * without a thread of its own is called at the right time by a {@link TimetableAlarm}.
 * </p>
 *
 * <p>
 * The typical round of an owner is:
 * </p>
 *
 * <ol>
 * <li>{@link #takeDue() Take} the due entries. A taken entry stays in the timetable, but has no date
 * any longer.</li>
 * <li>Do the work of each entry taken, and {@link #schedule(Object, long) schedule} it for its next
 * date, either right away or when its work has ended.</li>
 * <li>Wait for {@link #getDelay()} milliseconds, or until a {@link Listener} reports a change.</li>
 * </ol>
 *
 * <p>
 * Dates are points in time in milliseconds since the epoch, {@link #NO_DATE} stands for "no date".
 * </p>
 *
 * <h2>Thread safety</h2>
 *
 * <p>
 * All methods can be called from any thread, each one takes effect atomically. The following holds:
 * </p>
 *
 * <ul>
 * <li>A date is handed out by {@link #takeDue()} exactly once, also if several threads call it
 * concurrently.</li>
 * <li>A due date gets lost only if the caller replaces it with {@link #schedule(Object, long)} or
 * {@link #remove(Object) removes} the entry, never through {@link #recalculate(ToLongFunction)}.</li>
 * <li>{@link Listener}s and the function passed to {@link #recalculate(ToLongFunction)} are called
 * without holding a lock of the timetable. They may use the timetable and take locks of their
 * own.</li>
 * </ul>
 *
 * @param <E>
 *        The type of the entries. Entries are identified by {@link Object#equals(Object)} and
 *        {@link Object#hashCode()}, which must not change while an entry is in the timetable.
 */
public class Timetable<E> {

	/**
	 * Special date that stands for "no date".
	 */
	public static final long NO_DATE = 0;

	/**
	 * Observer of the {@link Timetable#getNextDate() next date} of a {@link Timetable}.
	 */
	public interface Listener {

		/**
		 * Called after another entry or another date has become the first one of the timetable.
		 *
		 * <p>
		 * The call happens in the thread that has changed the timetable, after the change has taken
		 * effect. It must therefore return quickly and must not fail. With concurrent changes, the
		 * calls may arrive in another order than the changes, so that a listener that needs the
		 * current state reads it from the timetable.
		 * </p>
		 *
		 * @param earlier
		 *        Whether the next date has moved forward, so that someone waiting for the previous
		 *        one would wait too long.
		 */
		void nextDateChanged(boolean earlier);

	}

	/**
	 * An entry with one of its dates. A new date of the entry is represented by a new instance.
	 *
	 * @param number
	 *        Consecutive number that orders the entries with the same date.
	 */
	record Slot<E>(E entry, long date, long number) implements Comparable<Slot<?>> {

		@Override
		public int compareTo(Slot<?> other) {
			int dateResult = Long.compare(date, other.date);
			return dateResult != 0 ? dateResult : Long.compare(number, other.number);
		}

	}

	private final Clock _clock;

	private final long _checkInterval;

	private final List<Listener> _listeners = new CopyOnWriteArrayList<>();

	/** Guards {@link #_slots}, {@link #_dated} and {@link #_lastNumber}. */
	private final Object _lock = new Object();

	/** All entries, including those with {@link #NO_DATE}. */
	private final Map<E, Slot<E>> _slots = new HashMap<>();

	/** The values of {@link #_slots} that have a date, the earliest one first. */
	private final TreeSet<Slot<E>> _dated = new TreeSet<>();

	private long _lastNumber;

	/**
	 * Creates an empty {@link Timetable}.
	 *
	 * @param clock
	 *        The time source.
	 * @param checkInterval
	 *        See {@link #getCheckInterval()}.
	 */
	public Timetable(Clock clock, long checkInterval) {
		if (checkInterval <= 0) {
			throw new IllegalArgumentException("The check interval must be positive: " + checkInterval);
		}
		_clock = Objects.requireNonNull(clock);
		_checkInterval = checkInterval;
	}

	/**
	 * The longest time in milliseconds after which the owner looks at its timetable again, even if
	 * no entry is due.
	 *
	 * <p>
	 * A waiting time is measured independently of the {@link Clock}. If the clock is changed during
	 * the wait, the time waited for no longer matches the date. This interval limits the delay
	 * caused by that. The owner should use such a check to {@link #recalculate(ToLongFunction)
	 * recalculate} its dates.
	 * </p>
	 */
	public long getCheckInterval() {
		return _checkInterval;
	}

	/**
	 * Sets the next date of the given entry.
	 *
	 * <p>
	 * An entry not yet in the timetable is added, the date of an existing one is replaced. A date in
	 * the past is allowed, the entry is due immediately.
	 * </p>
	 *
	 * @param entry
	 *        The entry, must not be <code>null</code>.
	 * @param date
	 *        The next date, or {@link #NO_DATE} to keep the entry in the timetable without a date.
	 */
	public void schedule(E entry, long date) {
		Objects.requireNonNull(entry);
		update(() -> setDate(entry, date));
	}

	/**
	 * Removes the given entry together with its date.
	 *
	 * @return Whether the entry was in the timetable.
	 */
	public boolean remove(E entry) {
		boolean[] result = new boolean[1];
		update(() -> {
			Slot<E> slot = _slots.remove(entry);
			if (slot != null) {
				_dated.remove(slot);
				result[0] = true;
			}
		});
		return result[0];
	}

	/**
	 * Whether the given entry is in the timetable, with or without a date.
	 */
	public boolean contains(E entry) {
		synchronized (_lock) {
			return _slots.containsKey(entry);
		}
	}

	/**
	 * The next date of the given entry.
	 *
	 * @return {@link #NO_DATE}, if the entry has no date or is not in the timetable.
	 */
	public long getDate(E entry) {
		synchronized (_lock) {
			Slot<E> slot = _slots.get(entry);
			return slot == null ? NO_DATE : slot.date();
		}
	}

	/**
	 * Hands out the entries that are due now.
	 *
	 * <p>
	 * The entries returned stay in the timetable without a date, until they are
	 * {@link #schedule(Object, long) scheduled} again. An entry that currently cannot be processed
	 * therefore does not cause further rounds. The caller schedules it again, as soon as another
	 * attempt makes sense.
	 * </p>
	 *
	 * @return The due entries ordered by their date, entries with the same date in the order in
	 *         which they have been scheduled. The list is modifiable and independent of the
	 *         timetable.
	 */
	public List<E> takeDue() {
		List<E> result = new ArrayList<>();
		update(() -> {
			long now = _clock.millis();
			while (!_dated.isEmpty() && _dated.first().date() <= now) {
				E entry = _dated.first().entry();
				setDate(entry, NO_DATE);
				result.add(entry);
			}
		});
		return result;
	}

	/**
	 * The earliest date of all entries.
	 *
	 * @return The date, which may be in the past, or {@link #NO_DATE}, if no entry has a date.
	 */
	public long getNextDate() {
		Slot<E> first = first();
		return first == null ? NO_DATE : first.date();
	}

	/**
	 * The time after which the owner has to look at the timetable again.
	 *
	 * @return The milliseconds from now until the {@link #getNextDate() next date}, at most the
	 *         {@link #getCheckInterval() check interval}. <code>0</code>, if an entry is due.
	 */
	public long getDelay() {
		long date = getNextDate();
		return date == NO_DATE ? _checkInterval : Math.min(delayUntil(date), _checkInterval);
	}

	/**
	 * Calculates the dates of the waiting entries anew, e.g. after the system clock has been changed.
	 *
	 * <p>
	 * Only entries with a date in the future are considered. An entry that is already due keeps its
	 * date, so that it is not skipped. An entry without a date has either been
	 * {@link #takeDue() taken} and is being processed, or is waiting for something other than a
	 * date.
	 * </p>
	 *
	 * <p>
	 * If an entry is changed or becomes due while the function is running, the result for this entry
	 * is ignored.
	 * </p>
	 *
	 * @param nextDate
	 *        Calculates the next date of an entry, or {@link #NO_DATE}.
	 */
	public void recalculate(ToLongFunction<? super E> nextDate) {
		Collection<Slot<E>> waiting;
		synchronized (_lock) {
			long now = _clock.millis();
			waiting = _dated.stream().filter(slot -> slot.date() > now).toList();
		}
		Map<Slot<E>, Long> newDates = new LinkedHashMap<>();
		for (Slot<E> slot : waiting) {
			long date = nextDate.applyAsLong(slot.entry());
			if (date != slot.date()) {
				newDates.put(slot, date);
			}
		}
		update(() -> {
			long now = _clock.millis();
			newDates.forEach((slot, date) -> {
				if (slot.date() > now && _slots.get(slot.entry()) == slot) {
					setDate(slot.entry(), date);
				}
			});
		});
	}

	/**
	 * Adds an observer of the {@link #getNextDate() next date}.
	 *
	 * <p>
	 * Several timetables may share a listener, a listener added twice is called twice.
	 * </p>
	 */
	public void addListener(Listener listener) {
		_listeners.add(Objects.requireNonNull(listener));
	}

	/**
	 * Removes an observer {@link #addListener(Listener) added} before.
	 *
	 * <p>
	 * A notification running concurrently may still reach the listener.
	 * </p>
	 *
	 * @return Whether the listener was registered.
	 */
	public boolean removeListener(Listener listener) {
		return _listeners.remove(listener);
	}

	/**
	 * The entry with the {@link #getNextDate() next date}, or <code>null</code>, if no entry has a
	 * date.
	 */
	Slot<E> first() {
		synchronized (_lock) {
			return firstDated();
		}
	}

	/**
	 * The milliseconds from now until the given date, <code>0</code> for a date in the past.
	 */
	long delayUntil(long date) {
		return Math.max(0, date - _clock.millis());
	}

	/** Applies a change under the lock and reports it to the listeners afterwards. */
	private void update(Runnable change) {
		Slot<E> before;
		Slot<E> after;
		synchronized (_lock) {
			before = firstDated();
			change.run();
			after = firstDated();
		}
		if (before != after) {
			boolean earlier = after != null && (before == null || after.date() < before.date());
			for (Listener listener : _listeners) {
				listener.nextDateChanged(earlier);
			}
		}
	}

	private Slot<E> firstDated() {
		return _dated.isEmpty() ? null : _dated.first();
	}

	private void setDate(E entry, long date) {
		Slot<E> slot = new Slot<>(entry, date, ++_lastNumber);
		Slot<E> before = _slots.put(entry, slot);
		if (before != null) {
			_dated.remove(before);
		}
		if (date != NO_DATE) {
			_dated.add(slot);
		}
	}

}
