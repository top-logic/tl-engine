/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.sched;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.TestCase;

/**
 * Test for {@link TimetableAlarm}.
 */
@SuppressWarnings("javadoc")
public class TestTimetableAlarm extends TestCase {

	private static final long START = 1_000_000;

	private static final long CHECK_INTERVAL = 10_000;

	private final ControlledTime _time = new ControlledTime(START);

	private final Timetable<String> _timetable = new Timetable<>(_time.clock(), CHECK_INTERVAL);

	/** Time since {@link #START} and entries taken for each call of the owner. */
	private final List<String> _calls = new ArrayList<>();

	private TimetableAlarm openTakingAlarm() {
		return TimetableAlarm.open(_timetable, _time, () -> recordCall(_timetable.takeDue()));
	}

	private TimetableAlarm openLazyAlarm() {
		return TimetableAlarm.open(_timetable, _time, () -> recordCall(List.of()));
	}

	private void recordCall(List<String> taken) {
		_calls.add((_time.now() - START) + ":" + String.join(",", taken));
	}

	private void assertCalls(String... expected) {
		assertEquals(List.of(expected), _calls);
		_calls.clear();
	}

	public void testCalledAtDates() {
		_timetable.schedule("a", START + 100);
		_timetable.schedule("b", START + 300);
		_timetable.schedule("alsoB", START + 300);
		openTakingAlarm();

		_time.advance(99);
		assertCalls();
		_time.advance(1);
		assertCalls("100:a");
		_time.advance(400);
		assertCalls("300:b,alsoB");
	}

	public void testEarlierDateAdded() {
		_timetable.schedule("a", START + 1000);
		openTakingAlarm();
		_time.advance(100);
		_timetable.schedule("b", START + 200);
		_timetable.schedule("now", START + 100);
		_time.advance(1000);
		assertCalls("100:now", "200:b", "1000:a");
	}

	public void testEntryRemovedOrPostponed() {
		_timetable.schedule("removed", START + 100);
		_timetable.schedule("postponed", START + 200);
		openTakingAlarm();
		_timetable.remove("removed");
		_timetable.schedule("postponed", START + 400);
		_time.advance(399);
		assertCalls();
		_time.advance(1);
		assertCalls("400:postponed");
	}

	public void testCheckInterval() {
		_timetable.schedule("noDate", Timetable.NO_DATE);
		openTakingAlarm();
		_time.advance(2 * CHECK_INTERVAL);
		assertCalls("10000:", "20000:");
	}

	/** Frequent dates do not postpone the regular check. */
	public void testCheckIntervalWithFrequentDates() {
		TimetableAlarm.open(_timetable, _time, () -> {
			List<String> due = _timetable.takeDue();
			if (due.isEmpty()) {
				recordCall(due);
			}
			due.forEach(entry -> _timetable.schedule(entry, _time.now() + 3000));
		});
		_timetable.schedule("a", START + 3000);
		_time.advance(2 * CHECK_INTERVAL);
		assertCalls("10000:", "20000:");
	}

	/** After setting the clock forward, the owner is called at the latest by the regular check. */
	public void testClockAdvanced() {
		_timetable.schedule("a", START + 60_000);
		openTakingAlarm();
		_time.advance(1000);
		_time.setClock(START + 100_000);
		_time.advance(CHECK_INTERVAL);
		assertCalls("109000:a");
	}

	/** After setting the clock back, the owner is not called before the date. */
	public void testClockSetBack() {
		_timetable.schedule("a", START + 5000);
		openTakingAlarm();
		_time.advance(4000);
		_time.setClock(START + 2000);
		_time.advance(2999);
		assertCalls();
		_time.advance(1);
		assertCalls("5000:a");
	}

	/** An owner that takes its entries later is not called again and again. */
	public void testOwnerTakesLater() {
		_timetable.schedule("a", START + 100);
		_timetable.schedule("b", START + 200);
		_timetable.schedule("c", START + 500);
		openLazyAlarm();
		_time.advance(300);
		assertCalls("100:");

		assertEquals(List.of("a", "b"), _timetable.takeDue());
		_time.advance(300);
		assertCalls("500:");
	}

	/** The regular check repeats a call the owner has not followed. */
	public void testCheckRepeatsCall() {
		_timetable.schedule("a", START + 100);
		openLazyAlarm();
		_time.advance(CHECK_INTERVAL);
		assertCalls("100:", "10000:");
	}

	/** An owner may also schedule an entry directly instead of taking it. */
	public void testOwnerReschedulesWithoutTaking() {
		_timetable.schedule("a", START + 100);
		openLazyAlarm();
		_time.advance(100);
		_timetable.schedule("a", START + 300);
		_time.advance(200);
		assertCalls("100:", "300:");
	}

	public void testFailingOwner() {
		_timetable.schedule("a", START + 100);
		_timetable.schedule("b", START + 200);
		TimetableAlarm.open(_timetable, _time, () -> {
			recordCall(_timetable.takeDue());
			throw new IllegalStateException("Failure expected by the test.");
		});
		_time.advance(CHECK_INTERVAL);
		assertCalls("100:a", "200:b", "10000:");
	}

	public void testNoCallAfterClose() {
		_timetable.schedule("a", START + 100);
		TimetableAlarm alarm = openTakingAlarm();
		alarm.close();
		assertEquals("No timer must be left.", 0, _time.activeTimers());
		_timetable.schedule("b", START + 50);
		assertEquals("The timetable must no longer be observed.", 0, _time.activeTimers());
		_time.advance(3 * CHECK_INTERVAL);
		assertCalls();
		alarm.close();
	}

	public void testCloseInCall() {
		TimetableAlarm[] alarm = new TimetableAlarm[1];
		_timetable.schedule("a", START + 100);
		_timetable.schedule("b", START + 200);
		alarm[0] = TimetableAlarm.open(_timetable, _time, () -> {
			alarm[0].close();
			recordCall(_timetable.takeDue());
		});
		_time.advance(3 * CHECK_INTERVAL);
		assertCalls("100:a");
	}

	/** Shutting down the executor does not make changes of the timetable fail. */
	public void testExecutorShutDown() {
		openTakingAlarm();
		_time.shutdown();
		_timetable.schedule("a", START + 100);
		assertEquals(START + 100, _timetable.getDate("a"));
		assertEquals("The alarm has closed itself.", 0, _time.activeTimers());
	}

	/** An alarm needs at most two timers, regardless of the number of entries and changes. */
	public void testNumberOfTimers() {
		openTakingAlarm();
		assertEquals(1, _time.activeTimers());
		for (int n = 1000; n > 0; n--) {
			_timetable.schedule("entry" + n, START + n);
		}
		assertEquals(2, _time.activeTimers());
	}

	/** Many timetables get along with a pool of two threads, in real time. */
	public void testManyTimetablesWithSmallPool() throws InterruptedException {
		int timetables = 500;
		int rounds = 5;
		Clock clock = Clock.systemUTC();
		ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(2);
		List<TimetableAlarm> alarms = new ArrayList<>();
		AtomicInteger tooEarly = new AtomicInteger();
		try {
			CountDownLatch processed = new CountDownLatch(timetables * rounds);
			for (int n = 0; n < timetables; n++) {
				// The regular check is out of reach: All calls must come from the dates.
				Timetable<Integer> timetable = new Timetable<>(clock, TimeUnit.HOURS.toMillis(1));
				long[] date = { clock.millis() + 20 + n % 50 };
				alarms.add(TimetableAlarm.open(timetable, executor, () -> {
					for (Integer round : timetable.takeDue()) {
						if (clock.millis() < date[0]) {
							tooEarly.incrementAndGet();
						}
						processed.countDown();
						if (round < rounds) {
							date[0] = clock.millis() + 10;
							timetable.schedule(round + 1, date[0]);
						}
					}
				}));
				timetable.schedule(1, date[0]);
			}
			assertTrue("Not processed: " + processed.getCount(), processed.await(60, TimeUnit.SECONDS));
			assertEquals(0, tooEarly.get());
			assertTrue("At most two threads are used.", executor.getLargestPoolSize() <= 2);
		} finally {
			alarms.forEach(TimetableAlarm::close);
			executor.shutdownNow();
		}
	}

}
