/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.util.Calendar;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.util.sched.task.schedule.ScheduleTestsCommon;

import com.top_logic.basic.Day;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDailySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDateSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyMonthlySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * Test that no {@link SchedulingAlgorithm} repeats a run that has started exactly at its scheduled
 * time, when it is asked for the next schedule in the same millisecond.
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestRunExactlyOnSchedule extends ScheduleTestsCommon {

	private static final long HOUR = 60 * 60 * 1000;

	public void testDaily() {
		assertNextAfterRun(daily(12), nextDay(calendar(12, 0)));
	}

	public void testWeekly() {
		WeeklySchedule.Config<?> config = createConfig(WeeklySchedule.Config.class);
		// The day of the test date.
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_DAY_OF_WEEK, Day.SATURDAY);
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(12, 0));
		assertNextAfterRun(createInstance(config), nextWeek(calendar(12, 0)));
	}

	public void testMonthly() {
		MonthlySchedule.Config<?> config = createConfig(MonthlySchedule.Config.class);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_DAY_OF_MONTH, 1);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(12, 0));
		assertNextAfterRun(createInstance(config), nextMonth(calendar(12, 0)));
	}

	public void testOnce() {
		OnceSchedule.Config<?> config = createConfig(OnceSchedule.Config.class);
		setProperty(config, OnceSchedule.Config.TIME, calendar(12, 0).getTime());
		assertNoneAfterRun(createInstance(config));
	}

	/** Always means again, but not at the same time. */
	public void testAlways() {
		Calendar next = calendar(12, 0);
		next.add(Calendar.MILLISECOND, 1);
		assertNextAfterRun(createInstance(createConfig(AlwaysSchedule.Config.class)), next);
	}

	/** Two schedules with the same time cause one run. */
	public void testCombination() {
		DailyPeriodicallySchedule.Config<?> config = createConfig(DailyPeriodicallySchedule.Config.class);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL, (int) HOUR);
		SchedulingAlgorithm periodically = createInstance(config);
		assertNextAfterRun(SchedulingAlgorithmCombinator.combine(List.of(daily(12), periodically)), calendar(13, 0));
	}

	/**
	 * An algorithm based on {@link AbstractSchedulingAlgorithm#nextScheduleImpl(Calendar, Maybe)}
	 * gets a time after the last run.
	 */
	public void testCalendarBasedAlgorithm() {
		SchedulingAlgorithm algorithm =
			new AbstractSchedulingAlgorithm<>(getInstantiationContext(), createConfig(AlwaysSchedule.Config.class)) {
				@Override
				protected Maybe<Calendar> nextScheduleImpl(Calendar now, Maybe<Calendar> lastSchedule) {
					return Maybe.some(now);
				}
			};
		Calendar next = calendar(12, 0);
		next.add(Calendar.MILLISECOND, 1);
		assertNextAfterRun(algorithm, next);
	}

	public void testLegacyDaily() {
		assertNextAfterRun(new LegacyDailySchedule(LegacySchedulesCommon.DAILY, 12, 0, 0, 0, 0),
			nextDay(calendar(12, 0)));
		assertNextAfterRun(legacyPeriodically(HOUR), calendar(13, 0));
	}

	/** Without a pause, the task runs again as soon as possible, but not at the same time. */
	public void testLegacyWithoutPause() {
		Calendar next = calendar(12, 0);
		next.add(Calendar.MILLISECOND, 1);
		assertNextAfterRun(legacyPeriodically(0), next);
	}

	public void testLegacyWeekly() {
		int saturday = 1 << LegacySchedulesCommon.getDayAsInt(Day.SATURDAY);
		assertNextAfterRun(new LegacyWeeklySchedule(LegacySchedulesCommon.WEEKLY, saturday, 12, 0, 0, 0, 0),
			nextWeek(calendar(12, 0)));
	}

	public void testLegacyMonthly() {
		assertNextAfterRun(new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY, 1, 12, 0, 0, 0, 0),
			nextMonth(calendar(12, 0)));
	}

	public void testLegacyOnce() {
		assertNoneAfterRun(new LegacyOnceSchedule(12, 0));
	}

	public void testLegacyDate() {
		assertNoneAfterRun(new LegacyDateSchedule(calendar(0, 0).getTime(), 12, 0));
	}

	private SchedulingAlgorithm daily(int hour) {
		DailySchedule.Config<?> config = createConfig(DailySchedule.Config.class);
		setProperty(config, DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(hour, 0));
		return createInstance(config);
	}

	private static LegacyDailySchedule legacyPeriodically(long interval) {
		return new LegacyDailySchedule(LegacySchedulesCommon.DAILY | LegacySchedulesCommon.PERIODICALLY, 0, 0,
			interval, 23, 0);
	}

	private void assertNoneAfterRun(SchedulingAlgorithm schedule) {
		long run = calendar(12, 0).getTimeInMillis();
		assertEquals(SchedulingAlgorithm.NO_SCHEDULE, schedule.nextSchedule(run, run));
	}

	private void assertNextAfterRun(SchedulingAlgorithm schedule, Calendar expected) {
		long run = calendar(12, 0).getTimeInMillis();
		assertEquals(expected.getTime(), CalendarUtil.createCalendar(schedule.nextSchedule(run, run)).getTime());
	}

	/** The test suite. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestRunExactlyOnSchedule.class);
	}

}
