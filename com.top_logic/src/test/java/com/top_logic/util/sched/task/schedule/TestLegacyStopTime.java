/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.util.sched.task.schedule.ScheduleTestsCommon;

import com.top_logic.basic.Day;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDailySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyMonthlySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * Tests the stop time of the periodic legacy schedules, especially the stop hour <code>0</code>,
 * which means that there is no stop time.
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestLegacyStopTime extends ScheduleTestsCommon {

	private static final long HOUR = TimeUnit.HOURS.toMillis(1);

	/** The first test day, 2000-01-01, is a Saturday. */
	private static final int SATURDAY_MASK = 1 << LegacySchedulesCommon.getDayAsInt(Day.SATURDAY);

	private static final int FIRST_OF_MONTH_MASK = 1;

	public void testDailyWithoutStopTime() {
		assertAroundTheClock(daily(HOUR, 0, 0), calendar(2, 0, 0, 0));
	}

	public void testWeeklyWithoutStopTime() {
		assertAroundTheClock(new LegacyWeeklySchedule(periodically(LegacySchedulesCommon.WEEKLY), SATURDAY_MASK, 0, 0,
			HOUR, 0, 0), calendar(8, 0, 0, 0));
	}

	public void testMonthlyWithoutStopTime() {
		assertAroundTheClock(new LegacyMonthlySchedule(periodically(LegacySchedulesCommon.MONTHLY),
			FIRST_OF_MONTH_MASK, 0, 0, HOUR, 0, 0), calendar(2000, Calendar.FEBRUARY, 1, 0, 0, 0));
	}

	/** Without a stop hour, there is no stop time, no matter what the stop minute is. */
	public void testStopMinuteWithoutStopHour() {
		assertAroundTheClock(daily(HOUR, 0, 30), calendar(2, 0, 0, 0));
	}

	/** An interval that crosses midnight ends the day, the next one begins at the start time. */
	public void testIntervalCrossingMidnight() {
		LegacyDailySchedule schedule =
			new LegacyDailySchedule(periodically(LegacySchedulesCommon.DAILY), 8, 0, 5 * HOUR, 0, 0);
		assertNext(schedule, calendar(8, 0), calendar(13, 0));
		assertNext(schedule, calendar(13, 0), calendar(18, 0));
		assertNext(schedule, calendar(18, 0), calendar(23, 0));
		assertNext(schedule, calendar(23, 0), calendar(2, 8, 0, 0));
	}

	public void testStopTime() {
		LegacyDailySchedule schedule = daily(HOUR, 2, 30);
		assertNext(schedule, calendar(1, 30), calendar(2, 30));
		assertNext(schedule, calendar(1, 31), calendar(2, 0, 0, 0));
		assertNext(schedule, calendar(2, 0), calendar(2, 0, 0, 0));
	}

	/** Checks a schedule with a run at each full hour of the first test day. */
	private void assertAroundTheClock(SchedulingAlgorithm schedule, Calendar nextDay) {
		for (int hour = 0; hour < 23; hour++) {
			assertNext(schedule, calendar(hour, 0), calendar(hour + 1, 0));
		}
		assertNext(schedule, calendar(23, 0), nextDay);
	}

	private void assertNext(SchedulingAlgorithm schedule, Calendar lastRun, Calendar expected) {
		long last = lastRun.getTimeInMillis();
		assertEquals("After " + readable(lastRun), readable(expected),
			readable(CalendarUtil.createCalendar(schedule.nextSchedule(last, last))));
	}

	private static LegacyDailySchedule daily(long interval, int stopHour, int stopMinute) {
		return new LegacyDailySchedule(periodically(LegacySchedulesCommon.DAILY), 0, 0, interval, stopHour, stopMinute);
	}

	private static int periodically(int daytype) {
		return daytype | LegacySchedulesCommon.PERIODICALLY;
	}

	/** The test suite. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestLegacyStopTime.class);
	}

}
