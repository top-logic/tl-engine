/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sched;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.TestCase;

/**
 * Test for {@link Timetable}.
 */
@SuppressWarnings("javadoc")
public class TestTimetable extends TestCase {

	private static final long START = 1_000_000;

	private static final long CHECK_INTERVAL = 10_000;

	private final ControlledTime _time = new ControlledTime(START);

	private final Timetable<String> _timetable = new Timetable<>(_time.clock(), CHECK_INTERVAL);

	/** The arguments of the listener calls. */
	private final List<Boolean> _changes = new ArrayList<>();

	public void testEmpty() {
		assertEquals(Timetable.NO_DATE, _timetable.getNextDate());
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());
		assertEquals(List.of(), _timetable.takeDue());
		assertFalse(_timetable.contains("a"));
		assertEquals(Timetable.NO_DATE, _timetable.getDate("a"));
		assertFalse(_timetable.remove("a"));
	}

	public void testCheckIntervalMustBePositive() {
		try {
			new Timetable<>(_time.clock(), 0);
			fail("Must be rejected.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	public void testOrder() {
		_timetable.schedule("late", START + 300);
		_timetable.schedule("second", START + 200);
		_timetable.schedule("first", START + 100);
		_timetable.schedule("alsoSecond", START + 200);

		assertEquals(START + 100, _timetable.getNextDate());
		assertEquals(100, _timetable.getDelay());
		assertEquals(List.of(), _timetable.takeDue());

		_time.advance(200);
		assertEquals(0, _timetable.getDelay());
		assertEquals(List.of("first", "second", "alsoSecond"), _timetable.takeDue());
		assertEquals(100, _timetable.getDelay());
	}

	/** An entry is due exactly at its date, not a millisecond earlier. */
	public void testDueExactlyAtDate() {
		_timetable.schedule("a", START + 100);
		_time.advance(99);
		assertEquals(1, _timetable.getDelay());
		assertEquals(List.of(), _timetable.takeDue());
		_time.advance(1);
		assertEquals(0, _timetable.getDelay());
		assertEquals(List.of("a"), _timetable.takeDue());
	}

	/** A taken entry that cannot be processed does not cause an endless loop. */
	public void testTakenOnce() {
		_timetable.schedule("a", START - 5);
		assertEquals(0, _timetable.getDelay());
		assertEquals(List.of("a"), _timetable.takeDue());

		assertEquals(List.of(), _timetable.takeDue());
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());
		assertTrue(_timetable.contains("a"));
		assertEquals(Timetable.NO_DATE, _timetable.getDate("a"));

		_timetable.schedule("a", START + 7);
		assertEquals(7, _timetable.getDelay());
	}

	public void testReschedule() {
		_timetable.schedule("a", START + 100);
		_timetable.schedule("a", START + 50);
		assertEquals(50, _timetable.getDelay());
		_timetable.schedule("a", START + 200);
		assertEquals(200, _timetable.getDelay());
		_time.advance(200);
		assertEquals(List.of("a"), _timetable.takeDue());
	}

	public void testRemove() {
		_timetable.schedule("a", START + 100);
		_timetable.schedule("b", START + 200);
		assertTrue(_timetable.remove("a"));
		assertFalse(_timetable.contains("a"));
		assertEquals(200, _timetable.getDelay());
		_time.advance(200);
		assertEquals(List.of("b"), _timetable.takeDue());
	}

	public void testEntryWithoutDate() {
		_timetable.schedule("a", Timetable.NO_DATE);
		assertTrue(_timetable.contains("a"));
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());
		_time.advance(CHECK_INTERVAL);
		assertEquals(List.of(), _timetable.takeDue());

		_timetable.schedule("a", _time.now() + 1);
		_timetable.schedule("a", Timetable.NO_DATE);
		_time.advance(1);
		assertEquals(List.of(), _timetable.takeDue());
	}

	public void testDelayLimitedByCheckInterval() {
		_timetable.schedule("a", START + CHECK_INTERVAL + 1);
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());
		_timetable.schedule("b", Long.MAX_VALUE);
		_timetable.remove("a");
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());
	}

	public void testClockAdvanced() {
		_timetable.schedule("a", START + 5_000);
		_time.setClock(START + 60_000);
		assertEquals(0, _timetable.getDelay());

		// An overdue entry must not be skipped.
		_timetable.recalculate(entry -> START + 100_000);
		assertEquals(List.of("a"), _timetable.takeDue());
	}

	public void testClockSetBack() {
		_timetable.schedule("a", START + 5_000);
		_time.setClock(START - 60_000);
		assertEquals(CHECK_INTERVAL, _timetable.getDelay());

		_timetable.recalculate(entry -> _time.now() + 5_000);
		assertEquals(5_000, _timetable.getDelay());
	}

	/** Only waiting entries get a new date. */
	public void testRecalculate() {
		_timetable.schedule("taken", START);
		_timetable.takeDue();
		_timetable.schedule("due", START);
		_timetable.schedule("waiting", START + 100);
		_timetable.schedule("ending", START + 100);

		List<String> calculated = new ArrayList<>();
		_timetable.recalculate(entry -> {
			calculated.add(entry);
			return entry.equals("ending") ? Timetable.NO_DATE : START + 50;
		});

		assertEquals(List.of("waiting", "ending"), calculated);
		assertEquals(Timetable.NO_DATE, _timetable.getDate("taken"));
		assertEquals(START, _timetable.getDate("due"));
		assertEquals(START + 50, _timetable.getDate("waiting"));
		assertEquals(Timetable.NO_DATE, _timetable.getDate("ending"));
		assertTrue(_timetable.contains("ending"));
	}

	/** A change made during the calculation wins over the calculated date. */
	public void testRecalculateKeepsConcurrentChange() {
		_timetable.schedule("changed", START + 100);
		_timetable.schedule("removed", START + 100);
		_timetable.schedule("becomesDue", START + 10);

		_timetable.recalculate(entry -> {
			_timetable.schedule("changed", START + 20);
			_timetable.remove("removed");
			_time.setClock(START + 10);
			return START + 500;
		});

		assertEquals(START + 20, _timetable.getDate("changed"));
		assertFalse(_timetable.contains("removed"));
		assertEquals(START + 10, _timetable.getDate("becomesDue"));
	}

	public void testListener() {
		Timetable.Listener listener = _changes::add;
		_timetable.addListener(listener);

		_timetable.schedule("a", START + 100);
		assertChanges(true);
		_timetable.schedule("b", START + 200);
		_timetable.schedule("c", Timetable.NO_DATE);
		assertChanges();
		_timetable.schedule("b", START + 50);
		assertChanges(true);
		_timetable.remove("b");
		assertChanges(false);
		_timetable.takeDue();
		assertChanges();
		_time.advance(100);
		_timetable.takeDue();
		assertChanges(false);

		assertTrue(_timetable.removeListener(listener));
		_timetable.schedule("a", START + 300);
		assertChanges();
	}

	private void assertChanges(Boolean... expected) {
		assertEquals(List.of(expected), _changes);
		_changes.clear();
	}

	/** Each date is handed out exactly once, although several threads take and schedule entries. */
	public void testConcurrentTake() throws Exception {
		int threads = 8;
		int entriesPerThread = 2_000;
		Timetable<Integer> timetable = new Timetable<>(_time.clock(), CHECK_INTERVAL);
		Set<Integer> taken = ConcurrentHashMap.newKeySet();
		AtomicInteger count = new AtomicInteger();
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		try {
			List<Future<?>> results = new ArrayList<>();
			for (int n = 0; n < threads; n++) {
				int offset = n * entriesPerThread;
				results.add(executor.submit(() -> {
					start.await();
					for (int i = 0; i < entriesPerThread; i++) {
						timetable.schedule(offset + i, START - i);
						List<Integer> due = timetable.takeDue();
						count.addAndGet(due.size());
						taken.addAll(due);
					}
					return null;
				}));
			}
			start.countDown();
			for (Future<?> result : results) {
				result.get(60, TimeUnit.SECONDS);
			}
		} finally {
			executor.shutdownNow();
		}
		assertEquals(threads * entriesPerThread, count.get());
		assertEquals(threads * entriesPerThread, taken.size());
		assertEquals(Timetable.NO_DATE, timetable.getNextDate());
	}

}
