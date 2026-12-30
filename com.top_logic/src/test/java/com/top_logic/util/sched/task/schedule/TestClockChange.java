/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.util.sched.task.schedule.ScheduleTestsCommon;

import com.top_logic.basic.Day;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDailySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyDateSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyMonthlySchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacyOnceSchedule;
import com.top_logic.util.sched.task.schedule.legacy.LegacySchedulesCommon;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * Tests that a task runs exactly once on a day, on which the clocks are changed at the begin or end
 * of daylight saving time.
 * 
 * <p>
 * In the tested time zone, the time from 02:00 to 03:00 does not exist on 2026-03-29, and exists
 * twice on 2026-10-25. Both days are a Sunday.
 * </p>
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestClockChange extends ScheduleTestsCommon {

	private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

	private static final long HOUR = TimeUnit.HOURS.toMillis(1);

	private static final int SUNDAY_MASK = 1 << LegacySchedulesCommon.getDayAsInt(Day.SUNDAY);

	public void testDaily() {
		assertDaily(daily());
	}

	public void testWeekly() {
		assertWeekly(weekly());
	}

	public void testMonthly() {
		assertRuns(monthly(29), "2026-02-28T02:30+01:00",
			"2026-03-29T03:00+02:00", "2026-04-29T02:30+02:00", "2026-05-29T02:30+02:00");
		assertRuns(monthly(25), "2026-09-25T02:30+02:00",
			"2026-10-25T02:30+01:00", "2026-11-25T02:30+01:00", "2026-12-25T02:30+01:00");
	}

	public void testPeriodically() {
		assertRuns(periodically(timeOfDay(2, 30), timeOfDay(5, 0), HOUR), "2026-03-28T04:30+01:00",
			"2026-03-29T03:00+02:00", "2026-03-29T04:00+02:00", "2026-03-29T05:00+02:00", "2026-03-30T02:30+02:00");
	}

	public void testPeriodicallyOncePerDay() {
		// The interval does not fit between start and stop time.
		assertDaily(periodically(timeOfDay(2, 30), timeOfDay(2, 45), HOUR));
		assertDaily(periodically(timeOfDay(2, 30), null, 24 * HOUR));
		assertRuns(periodically(null, null, 24 * HOUR), "2026-10-24T00:00+02:00",
			"2026-10-25T00:00+02:00", "2026-10-26T00:00+01:00");
	}

	public void testLegacyDaily() {
		assertDaily(new LegacyDailySchedule(LegacySchedulesCommon.DAILY, 2, 30, 0, 0, 0));
	}

	public void testLegacyDailyWithoutLastRun() {
		LegacyDailySchedule schedule = new LegacyDailySchedule(LegacySchedulesCommon.DAILY, 2, 30, 0, 0, 0);
		assertFirstRun(schedule, "2026-03-29T00:10+01:00", "2026-03-29T03:00+02:00");
		// The first pass of the repeated hour is before the time of day.
		assertFirstRun(schedule, "2026-10-25T02:40+02:00", "2026-10-25T02:30+01:00");
		// Later than the time of day, the task starts immediately.
		assertFirstRun(schedule, "2026-10-25T02:40+01:00", "2026-10-25T02:40+01:00");
	}

	/** A run before the start time does not replace the run at the start time. */
	public void testLegacyRunBeforeStartTime() {
		for (int flags : new int[] { 0, LegacySchedulesCommon.PERIODICALLY }) {
			assertAfterEarlyRun(new LegacyDailySchedule(LegacySchedulesCommon.DAILY | flags, 2, 30, 24 * HOUR, 0, 0),
				"2026-03-30T02:30+02:00", "2026-10-26T02:30+01:00");
			assertAfterEarlyRun(
				new LegacyWeeklySchedule(LegacySchedulesCommon.WEEKLY | flags, SUNDAY_MASK, 2, 30, 24 * HOUR, 0, 0),
				"2026-04-05T02:30+02:00", "2026-11-01T02:30+01:00");
			assertAfterEarlyRun(
				new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY | flags, 1 << 28 | 1 << 24, 2, 30, 24 * HOUR, 0,
					0),
				"2026-04-25T02:30+02:00", "2026-10-29T02:30+01:00");
		}
	}

	private void assertAfterEarlyRun(SchedulingAlgorithm schedule, String secondInSpring, String secondInAutumn) {
		assertRuns(schedule, "2026-03-29T00:05+01:00", "2026-03-29T03:00+02:00", secondInSpring);
		assertRuns(schedule, "2026-10-25T00:05+02:00", "2026-10-25T02:30+01:00", secondInAutumn);
		assertRuns(schedule, "2026-10-25T02:40+02:00", "2026-10-25T02:30+01:00", secondInAutumn);
	}

	public void testLegacyDailyPeriodically() {
		int type = LegacySchedulesCommon.DAILY | LegacySchedulesCommon.PERIODICALLY;
		assertDaily(new LegacyDailySchedule(type, 2, 30, 24 * HOUR, 23, 59));
		assertRuns(new LegacyDailySchedule(type, 0, 0, 24 * HOUR, 23, 59), "2026-10-24T00:00+02:00",
			"2026-10-25T00:00+02:00", "2026-10-26T00:00+01:00");
	}

	public void testLegacyDailyPeriodicallyWithoutStopTime() {
		int type = LegacySchedulesCommon.DAILY | LegacySchedulesCommon.PERIODICALLY;
		assertDaily(new LegacyDailySchedule(type, 2, 30, 24 * HOUR, 0, 0));

		LegacyDailySchedule schedule = new LegacyDailySchedule(type, 0, 0, 6 * HOUR, 0, 0);
		assertRuns(schedule, "2026-03-28T18:00+01:00",
			"2026-03-29T00:00+01:00", "2026-03-29T07:00+02:00", "2026-03-29T13:00+02:00", "2026-03-29T19:00+02:00",
			"2026-03-30T00:00+02:00", "2026-03-30T06:00+02:00");
		assertRuns(schedule, "2026-10-24T18:00+02:00",
			"2026-10-25T00:00+02:00", "2026-10-25T05:00+01:00", "2026-10-25T11:00+01:00", "2026-10-25T17:00+01:00",
			"2026-10-25T23:00+01:00", "2026-10-26T00:00+01:00", "2026-10-26T06:00+01:00");
	}

	/**
	 * A second run that is too late for a normal day is not executed on the day with 25 hours.
	 */
	public void testLegacyDailyPeriodicallyOncePerDay() {
		int type = LegacySchedulesCommon.DAILY | LegacySchedulesCommon.PERIODICALLY;
		String[] runs = { "2026-10-25T01:00+02:00", "2026-10-26T01:00+01:00" };
		// 01:00 + 23:30 is after midnight.
		assertRuns(new LegacyDailySchedule(type, 1, 0, 23 * HOUR + HOUR / 2, 0, 0), "2026-10-24T01:00+02:00", runs);
		// 01:00 + 21:30 is after the stop time.
		assertRuns(new LegacyDailySchedule(type, 1, 0, 21 * HOUR + HOUR / 2, 22, 0), "2026-10-24T01:00+02:00", runs);
	}

	public void testLegacyWeekly() {
		assertWeekly(new LegacyWeeklySchedule(LegacySchedulesCommon.WEEKLY, SUNDAY_MASK, 2, 30, 0, 0, 0));
	}

	public void testLegacyMonthly() {
		assertRuns(new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY, 1 << 28, 2, 30, 0, 0, 0),
			"2026-03-01T02:30+01:00", "2026-03-29T03:00+02:00", "2026-04-29T02:30+02:00");
		assertRuns(new LegacyMonthlySchedule(LegacySchedulesCommon.MONTHLY, 1 << 24, 2, 30, 0, 0, 0),
			"2026-09-25T02:30+02:00", "2026-10-25T02:30+01:00", "2026-11-25T02:30+01:00");
	}

	public void testLegacyOnce() {
		assertFirstRun(new LegacyOnceSchedule(2, 30), "2026-03-28T12:00+01:00", "2026-03-29T03:00+02:00");
		// The date after the day of the change.
		assertFirstRun(new LegacyOnceSchedule(2, 30), "2026-03-29T12:00+02:00", "2026-03-30T02:30+02:00");
	}

	public void testLegacyDate() {
		Date day = new Date(millis("2026-03-29T12:00+02:00"));
		assertFirstRun(new LegacyDateSchedule(day, 2, 30), "2026-03-28T12:00+01:00", "2026-03-29T03:00+02:00");
	}

	private void assertDaily(SchedulingAlgorithm schedule) {
		assertRuns(schedule, "2026-03-27T02:30+01:00",
			"2026-03-28T02:30+01:00", "2026-03-29T03:00+02:00", "2026-03-30T02:30+02:00", "2026-03-31T02:30+02:00");
		assertRuns(schedule, "2026-10-23T02:30+02:00",
			"2026-10-24T02:30+02:00", "2026-10-25T02:30+01:00", "2026-10-26T02:30+01:00", "2026-10-27T02:30+01:00");
	}

	private void assertWeekly(SchedulingAlgorithm schedule) {
		assertRuns(schedule, "2026-03-15T02:30+01:00",
			"2026-03-22T02:30+01:00", "2026-03-29T03:00+02:00", "2026-04-05T02:30+02:00", "2026-04-12T02:30+02:00");
		assertRuns(schedule, "2026-10-11T02:30+02:00",
			"2026-10-18T02:30+02:00", "2026-10-25T02:30+01:00", "2026-11-01T02:30+01:00", "2026-11-08T02:30+01:00");
	}

	/**
	 * Checks the runs after the given one.
	 * 
	 * <p>
	 * As a scheduler does, the algorithm is also asked again at any time before the next run.
	 * </p>
	 */
	private void assertRuns(SchedulingAlgorithm schedule, String lastRun, String... expectedRuns) {
		inBerlin(() -> {
			List<String> runs = new ArrayList<>();
			long last = millis(lastRun);
			for (int n = 0; n < expectedRuns.length; n++) {
				long next = schedule.nextSchedule(last, last);
				for (long now = last; now <= next; now += HOUR / 4) {
					assertEquals("Changed at " + format(now), format(next), format(schedule.nextSchedule(now, last)));
				}
				runs.add(format(next));
				last = next;
			}
			assertEquals(List.of(expectedRuns), runs);
		});
	}

	private void assertFirstRun(SchedulingAlgorithm schedule, String now, String expected) {
		inBerlin(
			() -> assertEquals(expected, format(schedule.nextSchedule(millis(now), SchedulingAlgorithm.NO_SCHEDULE))));
	}

	private static void inBerlin(Runnable test) {
		BasicTestCase.executeInSystemTimeZone(BasicTestCase.getTimeZoneBerlin(), () -> {
			test.run();
			return null;
		});
	}

	private static long millis(String time) {
		return OffsetDateTime.parse(time).toInstant().toEpochMilli();
	}

	private static String format(long time) {
		return Instant.ofEpochMilli(time).atZone(BERLIN).toOffsetDateTime().toString();
	}

	private SchedulingAlgorithm daily() {
		DailySchedule.Config<?> config = createConfig(DailySchedule.Config.class);
		setProperty(config, DailySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(2, 30));
		return createInstance(config);
	}

	private SchedulingAlgorithm weekly() {
		WeeklySchedule.Config<?> config = createConfig(WeeklySchedule.Config.class);
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_DAY_OF_WEEK, Day.SUNDAY);
		setProperty(config, WeeklySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(2, 30));
		return createInstance(config);
	}

	private SchedulingAlgorithm monthly(int day) {
		MonthlySchedule.Config<?> config = createConfig(MonthlySchedule.Config.class);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_DAY_OF_MONTH, day);
		setProperty(config, MonthlySchedule.Config.PROPERTY_NAME_TIME_OF_DAY, timeOfDay(2, 30));
		return createInstance(config);
	}

	private SchedulingAlgorithm periodically(Date start, Date stop, long interval) {
		DailyPeriodicallySchedule.Config<?> config = createConfig(DailyPeriodicallySchedule.Config.class);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_INTERVAL, (int) interval);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_START_TIME, start);
		setProperty(config, DailyPeriodicallySchedule.Config.PROPERTY_NAME_STOP_TIME, stop);
		return createInstance(config);
	}

	/** The test suite. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(
			ServiceTestSetup.createSetup(TestClockChange.class, TimeZones.Module.INSTANCE));
	}

}
