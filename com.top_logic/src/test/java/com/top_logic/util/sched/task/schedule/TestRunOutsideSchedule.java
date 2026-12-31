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
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * Tests that a schedule never yields a date before its start time or on a day that is not one of its
 * days, if the last run was outside of the schedule, e.g. because it was delayed or started by hand.
 * 
 * <p>
 * All schedules start at 08:00. The weekly ones run on Saturday, the monthly ones on the first day of
 * the month. 2000-01-01 is a Saturday.
 * </p>
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestRunOutsideSchedule extends ScheduleTestsCommon {

	private static final int HOUR = (int) TimeUnit.HOURS.toMillis(1);

	private static final int NO_STOP = 0;

	private static final int STOP_HOUR = 20;

	public void testLegacyDailyPeriodically() {
		for (int stopHour : new int[] { NO_STOP, STOP_HOUR }) {
			SchedulingAlgorithm schedule = legacyDaily(LegacySchedulesCommon.PERIODICALLY, stopHour);
			assertBeforeStart(schedule);
			assertNext(schedule, calendar(23, 30), calendar(2, 8, 0, 0));
			assertNext(schedule, calendar(8, 0), calendar(9, 0));
		}
	}

	public void testLegacyWeeklyPeriodically() {
		for (int stopHour : new int[] { NO_STOP, STOP_HOUR }) {
			SchedulingAlgorithm schedule = legacyWeekly(LegacySchedulesCommon.PERIODICALLY, stopHour);
			assertBeforeStart(schedule);
			assertForeignDay(schedule, calendar(8, 8, 0, 0));
			assertNext(schedule, calendar(8, 0), calendar(9, 0));
		}
	}

	public void testLegacyMonthlyPeriodically() {
		for (int stopHour : new int[] { NO_STOP, STOP_HOUR }) {
			SchedulingAlgorithm schedule = legacyMonthly(LegacySchedulesCommon.PERIODICALLY, stopHour, 1);
			assertBeforeStart(schedule);
			assertForeignDay(schedule, calendar(2000, Calendar.FEBRUARY, 1, 8, 0, 0));
			assertNext(schedule, calendar(8, 0), calendar(9, 0));
		}
	}

	/** Also a single run per day is not replaced by an earlier one. */
	public void testLegacyOncePerDay() {
		assertBeforeStart(legacyDaily(0, NO_STOP));
		assertBeforeStart(legacyWeekly(0, NO_STOP));
		assertForeignDay(legacyWeekly(0, NO_STOP), calendar(8, 8, 0, 0));
		assertBeforeStart(legacyMonthly(0, NO_STOP, 1));
		assertForeignDay(legacyMonthly(0, NO_STOP, 1), calendar(2000, Calendar.FEBRUARY, 1, 8, 0, 0));
	}

	/** The next day of a monthly schedule may be two months ahead. */
	public void testLegacyMonthlyInShortMonth() {
		for (int daytype : new int[] { 0, LegacySchedulesCommon.PERIODICALLY }) {
			assertNext(legacyMonthly(daytype, STOP_HOUR, 31), calendar(31, 20, 0, 0),
				calendar(2000, Calendar.MARCH, 31, 8, 0, 0));
			assertNext(legacyMonthly(daytype, STOP_HOUR, 31), calendar(2000, Calendar.JULY, 31, 20, 0, 0),
				calendar(2000, Calendar.AUGUST, 31, 8, 0, 0));
			assertNext(legacyMonthly(daytype, STOP_HOUR, 31), calendar(2000, Calendar.MARCH, 31, 20, 0, 0),
				calendar(2000, Calendar.MAY, 31, 8, 0, 0));
		}
	}

	public void testDailyPeriodically() {
		DailyPeriodicallySchedule.Config<?> config = createConfig(DailyPeriodicallySchedule.Config.class);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL, HOUR);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_START_TIME, timeOfDay(8, 0));
		SchedulingAlgorithm schedule = createInstance(config);
		assertBeforeStart(schedule);
		assertNext(schedule, calendar(23, 30), calendar(2, 8, 0, 0));
	}

	public void testDaily() {
		DailySchedule.Config<?> config = createConfig(DailySchedule.Config.class);
		setProperty(config, DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(8, 0));
		assertBeforeStart(createInstance(config));
	}

	public void testWeekly() {
		WeeklySchedule.Config<?> config = createConfig(WeeklySchedule.Config.class);
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_DAY_OF_WEEK, Day.SATURDAY);
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(8, 0));
		SchedulingAlgorithm schedule = createInstance(config);
		assertBeforeStart(schedule);
		assertForeignDay(schedule, calendar(8, 8, 0, 0));
	}

	public void testMonthly() {
		MonthlySchedule.Config<?> config = createConfig(MonthlySchedule.Config.class);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_DAY_OF_MONTH, 1);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(8, 0));
		SchedulingAlgorithm schedule = createInstance(config);
		assertBeforeStart(schedule);
		assertForeignDay(schedule, calendar(2000, Calendar.FEBRUARY, 1, 8, 0, 0));
	}

	/** A task that has never run starts at the start time, also if asked at a scheduled day. */
	public void testLegacyFirstRun() {
		for (int flags : new int[] { 0, LegacySchedulesCommon.PERIODICALLY }) {
			assertFirstRun(legacyDaily(flags, STOP_HOUR), calendar(0, 5), calendar(8, 0));
			assertFirstRun(legacyWeekly(flags, STOP_HOUR), calendar(0, 5), calendar(8, 0));
			assertFirstRun(legacyWeekly(flags, STOP_HOUR), calendar(10, 0), calendar(8, 8, 0, 0));
			assertFirstRun(legacyWeekly(flags, STOP_HOUR), calendar(2, 0, 5, 0), calendar(8, 8, 0, 0));
			assertFirstRun(legacyMonthly(flags, STOP_HOUR, 1), calendar(0, 5), calendar(8, 0));
			assertFirstRun(legacyMonthly(flags, STOP_HOUR, 1), calendar(10, 0),
				calendar(2000, Calendar.FEBRUARY, 1, 8, 0, 0));
		}
	}

	/** The seconds of the current time do not delay the run, and the configured minute is not missed. */
	public void testLegacyOnce() {
		SchedulingAlgorithm schedule = new LegacyOnceSchedule(8, 0);
		assertFirstRun(schedule, calendar(7, 10, 37), calendar(8, 0));
		assertFirstRun(schedule, calendar(8, 0, 37), calendar(8, 0, 37));
		assertFirstRun(schedule, calendar(8, 1, 0), calendar(2, 8, 0, 0));
	}

	private void assertFirstRun(SchedulingAlgorithm schedule, Calendar now, Calendar expected) {
		assertEquals("At " + readable(now), readable(expected), readable(CalendarUtil
			.createCalendar(schedule.nextSchedule(now.getTimeInMillis(), SchedulingAlgorithm.NO_SCHEDULE))));
	}

	/** Checks runs before the start time of a scheduled day. */
	private void assertBeforeStart(SchedulingAlgorithm schedule) {
		assertNext(schedule, calendar(0, 0), calendar(8, 0));
		assertNext(schedule, calendar(0, 5), calendar(8, 0));
		assertNext(schedule, calendar(7, 59, 37), calendar(8, 0));
	}

	/** Checks runs at any time of the two days after the scheduled one. */
	private void assertForeignDay(SchedulingAlgorithm schedule, Calendar nextDate) {
		for (int day = 2; day <= 3; day++) {
			assertNext(schedule, calendar(day, 0, 5, 0), nextDate);
			assertNext(schedule, calendar(day, 8, 0, 0), nextDate);
			assertNext(schedule, calendar(day, 10, 0, 37), nextDate);
			assertNext(schedule, calendar(day, 23, 30, 0), nextDate);
		}
	}

	private void assertNext(SchedulingAlgorithm schedule, Calendar lastRun, Calendar expected) {
		long last = lastRun.getTimeInMillis();
		assertEquals("After " + readable(lastRun), readable(expected),
			readable(CalendarUtil.createCalendar(schedule.nextSchedule(last, last))));
	}

	private static SchedulingAlgorithm legacyDaily(int flags, int stopHour) {
		return new LegacyDailySchedule(LegacySchedulesCommon.DAILY | flags, 8, 0, HOUR, stopHour, 0);
	}

	private static SchedulingAlgorithm legacyWeekly(int flags, int stopHour) {
		int saturday = 1 << LegacySchedulesCommon.getDayAsInt(Day.SATURDAY);
		return new LegacyWeeklySchedule(LegacySchedulesCommon.WEEKLY | flags, saturday, 8, 0, HOUR, stopHour, 0);
	}

	private static SchedulingAlgorithm legacyMonthly(int flags, int stopHour, int day) {
		return new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY | flags, 1 << (day - 1), 8, 0, HOUR, stopHour,
			0);
	}

	/** The test suite. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestRunOutsideSchedule.class);
	}

}
