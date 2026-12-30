/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.schedule.legacy;

import java.util.Calendar;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.top_logic.basic.Day;
import com.top_logic.basic.Log;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.util.Resources;

/**
 * Code common to the legacy schedule classes.
 * <p>
 * Deprecated as all the code in this package, as it is legacy stuff which should not be used for
 * new code, but should be removed, due to its missing quality.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
@Deprecated
public class LegacySchedulesCommon {

	/**
	 * Internal method to calculate time (not date) when next schedule should start.
	 * 
	 * Must not be called when next is the current day.
	 * 
	 * @param next
	 *        Contains the correct day, but unspecified time, will be updated to some reasonable
	 *        time here.
	 */
	public static void calcStartTime(Calendar next, int hour, int minute) {
		// The task starts exactly at the minute, no matter at which second it has run before.
		next.set(Calendar.SECOND, 0);
		next.set(Calendar.MILLISECOND, 0);
		CalendarUtil.setTimeOfDay(next, hour, minute);
	}

	/**
	 * Moves a time before the start time of its day to that start time.
	 * 
	 * @param next
	 *        The time to move. Must be on a day at which the task is to run. Unchanged, if the result
	 *        is <code>false</code>.
	 * @return Whether the start time of the day was still to come.
	 */
	public static boolean calcStartTimeToday(Calendar next, int hour, int minute) {
		Calendar start = CalendarUtil.clone(next);
		calcStartTime(start, hour, minute);
		if (!next.before(start)) {
			return false;
		}
		next.setTimeInMillis(start.getTimeInMillis());
		return true;
	}

	/**
	 * Internal method to calculate next time for PERIODICALLY
	 * 
	 * <p>
	 * Must only be called for a time at or after the start time of a day at which the task is to run,
	 * see {@link #calcStartTimeToday(Calendar, int, int)}.
	 * </p>
	 * 
	 * <p>
	 * On the day with 25 hours at the end of daylight saving time, an interval that is too long for
	 * another run on a normal day does not cause one either.
	 * </p>
	 * 
	 * @param next
	 *        Contains the last time the Task was scheduled.
	 * @param stopHour
	 *        See {@link #hasStopTime(int)}.
	 * @return false when end of day Period was reached or periodically is not set at all.
	 * 
	 */
	public static boolean calcNextTime(Calendar next, int daytype, long interval, int stopHour, int stopMinute) {
		if (0 == (daytype & PERIODICALLY)) {
			return false;
		}

		// Without a pause, the next time would be the last one again.
		long pause = Math.max(1, interval);
		long timeOfDay = millisOfDay(next);
		if (pause >= TimeUnit.DAYS.toMillis(1) - timeOfDay) {
			return false;
		}
		int minutesOfDay = (int) TimeUnit.MILLISECONDS.toMinutes(timeOfDay + pause);
		if (isAfterStopTime(minutesOfDay / 60, minutesOfDay % 60, stopHour, stopMinute)) {
			return false;
		}

		int curDay = next.get(Calendar.DAY_OF_YEAR);
		next.setTimeInMillis(next.getTimeInMillis() + pause);
		if (curDay != next.get(Calendar.DAY_OF_YEAR)) { // went into next day
			// roll back to previous day to avoid roll over to after tomorrow
			next.setTimeInMillis(next.getTimeInMillis() - pause);
			return false;
		}

		return !isAfterStopTime(next.get(Calendar.HOUR_OF_DAY), next.get(Calendar.MINUTE), stopHour, stopMinute);
	}

	private static long millisOfDay(Calendar time) {
		return TimeUnit.HOURS.toMillis(time.get(Calendar.HOUR_OF_DAY))
			+ TimeUnit.MINUTES.toMillis(time.get(Calendar.MINUTE))
			+ TimeUnit.SECONDS.toMillis(time.get(Calendar.SECOND))
			+ time.get(Calendar.MILLISECOND);
	}

	private static boolean isAfterStopTime(int hour, int minute, int stopHour, int stopMinute) {
		return hasStopTime(stopHour) && (hour > stopHour || (hour == stopHour && minute > stopMinute));
	}

	/**
	 * Whether a periodic task stops at a certain time of the day.
	 * 
	 * <p>
	 * With the stop hour <code>0</code>, the task runs until the end of the day, no matter what the
	 * stop minute is.
	 * </p>
	 * 
	 * @param stopHour
	 *        The hour (1..24), at which the task stops, or <code>0</code> for no stop at all.
	 */
	public static boolean hasStopTime(int stopHour) {
		return stopHour != 0;
	}

	/**
	 * Internal method to calculate time (not date) for DAILY tasks.
	 * 
	 * This will skip to the current hour/minute in when desired schedule is to early on same
	 * day.
	 * 
	 * @param next
	 *        Contains the correct day, but unspecified time, will be updated to some reasonable
	 *        time here.
	 */
	public static void calcDailyStartTime(Calendar next, int hour, int minute, int stopHour, int stopMinute) {
		int theHour = next.get(Calendar.HOUR_OF_DAY);
		int theMinute = next.get(Calendar.MINUTE);
		if (hasStopTime(stopHour)
			&& (theHour > stopHour // to late for today
			|| (theHour == stopHour && theMinute >= stopMinute))) {
			next.add(Calendar.DAY_OF_YEAR, 1);
			calcStartTime(next, hour, minute);
			return;
		}
		// Without effect after the start time: Start immediately.
		calcStartTimeToday(next, hour, minute);
	}

	/** Converts a {@link Day} to the corresponding {@link Calendar#DAY_OF_WEEK} value. */
	public static int getDayAsInt(Day d) {
		// such strange as 0 represents Sunday which has ordinal 6
		return (d.ordinal() + 1) % 7;
	}

	/** Converts a {@link List} of {@link Day}s to a bitmask. */
	public static int calcDayMask(Log aProtocol, List<Day> days) {
		if (days.isEmpty()) {
			aProtocol.error("no days given but needed for monthly and weekly schedules.");
			return 0;
		}
		int mask = 0;
		for (Day d : days) {
			mask |= 1 << getDayAsInt(d);
		}
		return mask;
	}

	/**
	 * Formats the given time as '01:01' for example.
	 */
	public static String formatTime(int hour, int minute) {
		return String.format("%02d:%02d", hour, minute);
	}

	/**
	 * Is the {@link #PERIODICALLY} flag set in the given "daytype" field?
	 */
	public static boolean isPeriodically(int daytype) {
		return 0 != (daytype & PERIODICALLY);
	}

	/** The internationalized text for "this field has no value". */
	public static String getFieldValueNoValue() {
		return Resources.getInstance().getString(I18NConstants.NO_FIELD_VALUE);
	}

	/**
	 * Indicates that a task will run only once this or the next Day. The day the task is running is
	 * determined by the difference between the actual and the given time (e.g. if it is 12'o clock
	 * and the task should be running at 10'o clock, it will be scheduled tomorrow).
	 * 
	 * used for Day and inter Day Scheduling.
	 */
	public static final int ONCE = 0;

	/** Indicates that a task will run only once at some specific day.
	 *  Is NOT identically to ONCE, if the day is over, the task will not be
	 *  run.
	 */
	public static final int DATE = 1;

	/** Indicates that a task will run monthly */
	public static final int MONTHLY = 2;

	/** Indicates that a task will run WEEKLY */
	public static final int WEEKLY = 3;

	/** Indicates that a task will run every Day */
	public static final int DAILY = 4;

	/** Mask for Scheduling in days, leaves 255 variants */
	public static final int DAY_MASK = 0x00FF;

	/**
	 * Indicates that the task should run periodically a day.
	 * 
	 * Starting at some time and stopping at some other,
	 */
	public static final int PERIODICALLY = 0x0100;

}
