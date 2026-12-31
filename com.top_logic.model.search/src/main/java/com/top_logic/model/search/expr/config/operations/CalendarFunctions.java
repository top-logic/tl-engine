/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.Calendar;
import java.util.TimeZone;

import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.element.meta.TypeSpec;

/**
 * TL-Script functions reading and changing the fields of a {@link Calendar}.
 */
@ScriptPrefix("")
public class CalendarFunctions extends TLScriptFunctions {

	/**
	 * Returns the epoch of the given calendar. Depending on the type of <a
	 * href="https://docs.oracle.com/javase/7/docs/api/java/util/Calendar.html">calendar</a>, the
	 * return values mean a different epoch. In the <a
	 * href="https://docs.oracle.com/javase/7/docs/api/java/util/GregorianCalendar.html">GregorianCalendar</a>
	 * the time before Christ (BC) corresponds to the number 0 and after Christ (AD) to the number 1.
	 *
	 * <pre>date(2021, 9, 12).toSystemCalendar().era()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * Corresponds to the epoch "AD", that is, after Christ.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose epoch is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number corresponding to the epoch of the given <a
	 *         href="https://docs.oracle.com/javase/7/docs/api/java/util/Calendar.html">calendar</a>.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double era(@Mandatory Object calendar) {
		return get(calendar, Calendar.ERA);
	}

	/**
	 * The year of the given calendar.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>date(2012, 8, 5).toSystemCalendar().year()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2012
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose year is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the year of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double year(@Mandatory Object calendar) {
		return get(calendar, Calendar.YEAR);
	}

	/**
	 * The month of the given calendar.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>date(2012, 8, 5).toSystemCalendar().month()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 8
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose month is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the month of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double month(@Mandatory Object calendar) {
		return get(calendar, Calendar.MONTH);
	}

	/**
	 * The calendar week of the given calendar.
	 *
	 * <pre>date(2012, 8, 5).toUserCalendar().week()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 36
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose calendar week is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the calendar week of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double week(@Mandatory Object calendar) {
		return get(calendar, Calendar.WEEK_OF_YEAR);
	}

	/**
	 * The week of the month of the given calendar.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().weekOfMonth()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose week of the month is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the week of the month of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double weekOfMonth(@Mandatory Object calendar) {
		return get(calendar, Calendar.WEEK_OF_MONTH);
	}

	/**
	 * The day of the given calendar.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>date(2012, 8, 5).toSystemCalendar().day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 5
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the day of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double day(@Mandatory Object calendar) {
		return get(calendar, Calendar.DAY_OF_MONTH);
	}

	/**
	 * The day of the year of the given calendar.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().dayOfYear()</pre>
	 *
	 * <p>
	 * <b> Output:</b> 258
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the year is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the day of the year of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double dayOfYear(@Mandatory Object calendar) {
		return get(calendar, Calendar.DAY_OF_YEAR);
	}

	/**
	 * The day of the week of the given calendar, where 1 = Sunday, 2 = Monday, etc.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().dayOfWeek()</pre>
	 *
	 * <p>
	 * <b> Output:</b> 6
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the day of the week of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double dayOfWeek(@Mandatory Object calendar) {
		return get(calendar, Calendar.DAY_OF_WEEK);
	}

	/**
	 * The day of the week in the month in the given calendar. This indicates which day of the week
	 * it is in the given month, for example, the last Thursday of the month.
	 *
	 * <pre>date(2021, 9, 12).toSystemCalendar().dayOfWeekInMonth()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2
	 * </p>
	 *
	 * <p>
	 * It is the second Tuesday of the month. The first one was on 05.10.2021.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week in the month is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the day of the week in the month of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double dayOfWeekInMonth(@Mandatory Object calendar) {
		return get(calendar, Calendar.DAY_OF_WEEK_IN_MONTH);
	}

	/**
	 * The hour of the given calendar.
	 *
	 * <p>
	 * <b>Note:</b> The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 5, 8, 55, 23, 16).toUserCalendar().hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 8
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the hour of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double hour(@Mandatory Object calendar) {
		return get(calendar, Calendar.HOUR_OF_DAY);
	}

	/**
	 * Indicates whether the hour of the calendar is a.m. (morning) or p.m. (afternoon). A.m. is
	 * represented by 0 and p.m. by 1.
	 *
	 * <pre>dateTime(2012, 8, 5, 22, 55, 23, 16).toUserCalendar().amPm()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * The hour 22 represents 10 p.m.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose time of day is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number indicating whether the hour is a.m. (0) or p.m. (1).
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double amPm(@Mandatory Object calendar) {
		return get(calendar, Calendar.AM_PM);
	}

	/**
	 * The hour of the given calendar in 12-hours format.
	 *
	 * <p>
	 * <b>Note:</b> The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 5, 15, 55, 23, 16).toUserCalendar().hour12()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the hour in 12-hour format of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double hour12(@Mandatory Object calendar) {
		return get(calendar, Calendar.HOUR);
	}

	/**
	 * The minute of the given calendar.
	 *
	 * <p>
	 * <b>Note:</b> The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 5, 8, 55, 23, 16).toUserCalendar().minute()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 55
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose minute is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the minute of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double minute(@Mandatory Object calendar) {
		return get(calendar, Calendar.MINUTE);
	}

	/**
	 * The second of the given calendar.
	 *
	 * <p>
	 * <b>Note:</b> The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 5, 8, 55, 23, 16).toUserCalendar().second()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 23
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose second is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the second of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double second(@Mandatory Object calendar) {
		return get(calendar, Calendar.SECOND);
	}

	/**
	 * The millisecond of the given calendar.
	 *
	 * <p>
	 * <b>Note:</b> The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 5, 8, 55, 23, 16).toUserCalendar().millisecond()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 16
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose millisecond is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number representing the millisecond of the given calendar.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double millisecond(@Mandatory Object calendar) {
		return get(calendar, Calendar.MILLISECOND);
	}

	/**
	 * The UTC offset of the given calendar in milliseconds (see {@link DateFunctions#toSystemCalendar} and
	 * {@link DateFunctions#toUserCalendar}).
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().zoneOffset()</pre>
	 *
	 * <p>
	 * <b>Output for the Arizona time zone (UTC -7):</b> -25.200.000
	 * </p>
	 *
	 * <p>
	 * Converted to hours, this is -7.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose UTC offset is to be determined. This can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return A number indicating the UTC offset set of the given calendar in milliseconds.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double zoneOffset(@Mandatory Object calendar) {
		return get(calendar, Calendar.ZONE_OFFSET);
	}

	/**
	 * Specifies the DST (Daylight Saving Time) offset, i.e. the difference of the time to UTC during
	 * daylight saving time. The specification is in milliseconds.
	 *
	 * <p>
	 * <b>Daylight saving time</b>
	 * </p>
	 *
	 * <pre>date(2012, 6, 15).toUserCalendar().dstOffset()</pre>
	 *
	 * <p>
	 * <b>Output in European time zone (UTC +1): </b>3600000
	 * </p>
	 *
	 * <p>
	 * At this time, daylight saving time applies in the time zone, hence a DST offset of 1 hour.
	 * </p>
	 *
	 * <p>
	 * <b>Winter time</b>
	 * </p>
	 *
	 * <pre>date(2012, 1, 15).toUserCalendar().dstOffset()</pre>
	 *
	 * <p>
	 * <b>Output in European Time Zone (UTC +1): </b>0
	 * </p>
	 *
	 * <p>
	 * At this time, daylight saving time does not apply in the time zone, therefore the DST offset
	 * is 0.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose DST offset is to be determined. This can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return The DST offset to UTC time at the time of the calendar date.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.INTEGER_TYPE)
	public static Double dstOffset(@Mandatory Object calendar) {
		return get(calendar, Calendar.DST_OFFSET);
	}

	private static Double get(Object calendar, int field) {
		Calendar value = asCalendar(CALL, calendar);
		return value == null ? null : toNumber(value.get(field));
	}

	/**
	 * The time zone of the given calendar.
	 *
	 * <p>
	 * The result can be passed to {@link FormatFunctions#dateFormat dateFormat()} to format the
	 * calendar's instant in its
	 * own time zone, avoiding a day/month/year shift when the calendar's time zone differs from the
	 * user's time zone.
	 * </p>
	 *
	 * <pre>cal = date(2025, 11, 1).toSystemCalendar();
	 * dateFormat("yyyy-MM-dd", $cal.timeZone()).format($cal.toDate())</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2025-12-01
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose time zone is to be determined. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @return The time zone of the given calendar, usable as the time-zone argument of
	 *         {@link FormatFunctions#dateFormat dateFormat()}.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static TimeZone timeZone(@Mandatory Object calendar) {
		return calendar == null ? null : asCalendar(CALL, calendar).getTimeZone();
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #era epoch} to
	 * <code>era</code>. Changing the day can also change other values such as the result of
	 * {@link DateFunctions#toMillis}.
	 *
	 * <pre>date(2021, 9, 12).toSystemCalendar().withEra(0).era()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 0
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose epoch is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param era
	 *        Value for the new epoch to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the epoch.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withEra(@Mandatory Object calendar, @Mandatory Object era) {
		return with(calendar, Calendar.ERA, era);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #year} to
	 * <code>year</code>. Changing the year can also change other values such as the
	 * {@link #dayOfWeek day of the week}.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().withYear(2021).year()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2021
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose year is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param year
	 *        Value for the new year to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the year.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withYear(@Mandatory Object calendar, @Mandatory Object year) {
		return with(calendar, Calendar.YEAR, year);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #month} to
	 * <code>month</code>. Changing the month can also change other values such as the
	 * {@link #week calendar week}.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().withMonth(3).month()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param month
	 *        Value for the new month to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the month.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMonth(@Mandatory Object calendar, @Mandatory Object month) {
		return with(calendar, Calendar.MONTH, month);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #week calendar week} to
	 * <code>week</code>. Changing the calendar week can also change other values such as the
	 * {@link #month}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withWeek(15).week()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 15
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose calendar week is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param week
	 *        Value for the new calendar week to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the calendar week.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withWeek(@Mandatory Object calendar, @Mandatory Object week) {
		return with(calendar, Calendar.WEEK_OF_YEAR, week);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #weekOfMonth week of the month} to
	 * <code>week</code>. Changing the week can also change other values such as the
	 * {@link #day}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withWeekOfMonth(15).weekOfMonth()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 15
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose week of the month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param week
	 *        Value for the new week of the month to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the week of the month.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withWeekOfMonth(@Mandatory Object calendar, @Mandatory Object week) {
		return with(calendar, Calendar.WEEK_OF_MONTH, week);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #day} to
	 * <code>day</code>. Changing the day can also change other values such as the
	 * {@link #week calendar week}.
	 *
	 * <pre>date(2012, 8, 15).toUserCalendar().withDay(22).day()</pre>
	 *
	 * <p>
	 * <b>Output: </b>22
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param day
	 *        Value for the new day to set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the {@link #day}.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDay(@Mandatory Object calendar, @Mandatory Object day) {
		return with(calendar, Calendar.DAY_OF_MONTH, day);
	}

	/**
	 * Creates a new calendar from the given calendar, setting {@link #dayOfYear day of the year} to
	 * <code>day</code>. Changing the day can also change other values such as the
	 * {@link #month}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withDayOfYear(200).dayOfYear()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 200
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the year is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param day
	 *        Value for the new day of the year to set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the day of the year.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfYear(@Mandatory Object calendar, @Mandatory Object day) {
		return with(calendar, Calendar.DAY_OF_YEAR, day);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #dayOfWeek day of the week} to
	 * <code>day</code>. Changing the day of the week can also change other values such as the
	 * {@link #day}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withDayOfWeek(1).dayOfWeek()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param day
	 *        Value for the new day of the week to set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the day of the week.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfWeek(@Mandatory Object calendar, @Mandatory Object day) {
		return with(calendar, Calendar.DAY_OF_WEEK, day);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the
	 * {@link #dayOfWeekInMonth day of the week in the month} to <code>day</code>. Changing the day of
	 * the week in the month can also change
	 * other values such as the {@link #day}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withDayOfWeekInMonth(1).dayOfWeekInMonth()</pre>
	 *
	 * <p>
	 * <b>Output: </b>1
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week in the month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param day
	 *        Value for the new day of the week in the month to be set for the calendar. Type: number.
	 * @return A calendar with the changed value for the
	 * {@link #dayOfWeekInMonth day of the week in the month}.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfWeekInMonth(@Mandatory Object calendar, @Mandatory Object day) {
		return with(calendar, Calendar.DAY_OF_WEEK_IN_MONTH, day);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #hour} to
	 * <code>hour</code>. Changing the calendar week can also change other values such as the
	 * {@link #amPm time of day} (a.m. or p.m.).
	 *
	 * <pre>dateTime(2012, 8, 15, 5, 55, 24, 45).toUserCalendar().withHour(22).hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 22
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param hour
	 *        Value for the new hour to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the hour.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withHour(@Mandatory Object calendar, @Mandatory Object hour) {
		return with(calendar, Calendar.HOUR_OF_DAY, hour);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the time of day (a.m. or p.m.) to
	 * <code>amPm</code>. Changing the time of day can also change other values such as the
	 * {@link #hour}.
	 *
	 * <p>
	 * <b>Change <code>amPm</code></b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withAmPm(1).amPm()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * <b>Adjusting the hour after <code>amPm</code> Adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withAmPm(1).hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 19
	 * </p>
	 *
	 * <p>
	 * By changing to p.m., 7 now stands for 19 hours.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose time of day is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param amPm
	 *        Value for the morning a.m. (0) and the afternoon p.m. (1). Type: Number.
	 * @return A calendar with the modified value for the time of day.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withAmPm(@Mandatory Object calendar, @Mandatory Object amPm) {
		return with(calendar, Calendar.AM_PM, amPm);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the
	 * {@link #hour12 hour in 12-hour format} to <code>hour</code>. Changing the hour can also change
	 * other values such as the
	 * {@link #hour} (24-hour format).
	 *
	 * <p>
	 * <b>hour &lt;=12</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withHour12(2).hour12()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2
	 * </p>
	 *
	 * <p>
	 * <b>hour &gt; 12</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withHour12(15).hour12()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * The hour is converted to 12-hour format.
	 * </p>
	 *
	 * <p>
	 * <b>hour() to <code>withHour12()</code></b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withHour12(15).hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 15
	 * </p>
	 *
	 * <p>
	 * If you set a new value for hour12, hour is also changed.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param hour
	 *        Value for the new hour to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the hour.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withHour12(@Mandatory Object calendar, @Mandatory Object hour) {
		return with(calendar, Calendar.HOUR, hour);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #minute} to
	 * <code>minute</code>.
	 *
	 * <pre>dateTime(2012, 8, 15, 5, 55, 24, 45).toUserCalendar().withMinute(22).minute()</pre>
	 *
	 * <p>
	 * <b>Output: </b>22
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose minute is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param minute
	 *        Value for the new minute to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the minute.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMinute(@Mandatory Object calendar, @Mandatory Object minute) {
		return with(calendar, Calendar.MINUTE, minute);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #second seconds} to
	 * <code>second</code>.
	 *
	 * <pre>dateTime(2012, 8, 15, 5, 55, 24, 45).toUserCalendar().withSecond(22).second()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 22
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose second is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param second
	 *        Value for the new second to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the second.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withSecond(@Mandatory Object calendar, @Mandatory Object second) {
		return with(calendar, Calendar.SECOND, second);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #millisecond} to
	 * <code>millisecond</code>.
	 *
	 * <pre>dateTime(2012, 8, 15, 5, 55, 24, 45).toUserCalendar().withMillisecond(22).millisecond()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 22
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose millisecond is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param millisecond
	 *        Value for the new millisecond to set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the millisecond.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMillisecond(@Mandatory Object calendar, @Mandatory Object millisecond) {
		return with(calendar, Calendar.MILLISECOND, millisecond);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the {@link #zoneOffset time zone offset}
	 * (UTC) to <code>offset</code>. Changing the offset can also change other values such as the
	 * {@link #hour}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withZoneOffset(3600000).zoneOffset()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3.600.000
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose time zone offset is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param offset
	 *        Value for the new time zone offset in milliseconds to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the time zone offset.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withZoneOffset(@Mandatory Object calendar, @Mandatory Object offset) {
		return with(calendar, Calendar.ZONE_OFFSET, offset);
	}

	/**
	 * Creates a new calendar from the given calendar, setting the
	 * {@link #dstOffset daylight saving offset} (DST) to <code>offset</code>. Changing the offset can
	 * also change other values
	 * such as the {@link #hour}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withDstOffset(3600000).dstOffset()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3.600.000
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose daylight saving time offset is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param offset
	 *        Value for the new DST offset in milliseconds to be set for the calendar. Type: Number.
	 * @return A calendar with the changed value for the daylight saving time offset.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDstOffset(@Mandatory Object calendar, @Mandatory Object offset) {
		return with(calendar, Calendar.DST_OFFSET, offset);
	}

	/**
	 * Creates a new calendar from the given calendar, increasing the {@link #era epoch} by
	 * <code>value</code>. The addition of the value can affect other values, for example the result
	 * of {@link DateFunctions#toMillis}.
	 *
	 * <p>
	 * If the new epoch number exceeds the total number of possible epochs (in case of <a
	 * href="https://docs.oracle.com/javase/7/docs/api/java/util/GregorianCalendar.html">GregorianCalendar</a>
	 * there are 2 epochs: BC and AD), then the epoch is set to the highest value. It will not start
	 * counting from the beginning as for example in {@link #withDayAdded}.
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withEraAdded(1).era()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * <p>
	 * The epoch of the date is already equal to 1 and cannot take a higher value because there are
	 * only 2 epochs in the Gregorian calendar. Therefore the epoch remains unchanged.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose epoch is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the epoch should be increased. Type: Number.
	 * @return A calendar with the changed value for the epoch.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withEraAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.ERA, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #year}. The addition of the value can have an effect on other values, for example
	 * the {@link #dayOfWeek day of the week}.
	 *
	 * <pre>date(2012, 8, 10).toUserCalendar().withYearAdded(2).year()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2014
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current year of the calendar. Type: Number.
	 * @return A calendar with the modified value for the year.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withYearAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.YEAR, value);
	}

	/**
	 * Creates a new calendar from the given calendar, increasing the {@link #month} by
	 * <code>value</code>. The addition of the value can have an effect on other values, for example
	 * the {@link #year}.
	 *
	 * <pre>date(2012, 8, 10).toUserCalendar().withMonthAdded(10).month()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 6
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current month of the calendar. Type: number.
	 * @return A calendar with the modified value for the month.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMonthAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.MONTH, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #week calendar week}. The addition of the value can have an effect on other values, for
	 * example the {@link #day}.
	 *
	 * <p>
	 * <b>Week number after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withWeekAdded(5).week()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 42
	 * </p>
	 *
	 * <p>
	 * <b>Day after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withWeekAdded(5).day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 20
	 * </p>
	 *
	 * <p>
	 * Adjusting <code>week</code> also changes other values such as {@link #day}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose calendar week is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the calendar week should be increased. Type: Number.
	 * @return A calendar with the changed value for the calendar week.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withWeekAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.WEEK_OF_YEAR, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #weekOfMonth week of the month}. The addition of the value can have an effect on other
	 * values, for example
	 * the {@link #day}.
	 *
	 * <p>
	 * <b><code>WeekOfMonth</code> after customization</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withWeekOfMonthAdded(1).weekOfMonth()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * <b>Day after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 15, 7, 55, 24, 13).toUserCalendar().withWeekOfMonthAdded(1).day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 22
	 * </p>
	 *
	 * <p>
	 * Adjustment of <code>weekOfMonth</code> also changes other values such as {@link #day}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose week of the month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the week of the month should be increased. Type: Number.
	 * @return A calendar with the changed value for the week of the month.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withWeekOfMonthAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.WEEK_OF_MONTH, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #day}. The addition of the value can affect other values, for example the
	 * {@link #month}.
	 *
	 * <pre>date(2012, 8, 10).toUserCalendar().withDayAdded(5).day()</pre>
	 *
	 * <p>
	 * <b>Output: </b>15
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current day of the calendar. Type: Number.
	 * @return A calendar with the modified value for the day.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.DAY_OF_MONTH, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #dayOfYear day of the year}. The addition of the value can have an effect on other values,
	 * for example the
	 * {@link #day}.
	 *
	 * <p>
	 * <b><code>DayOfYear</code> after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withDayOfYearAdded(5).dayOfYear()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 263
	 * </p>
	 *
	 * <p>
	 * <b>Day after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withDayOfYearAdded(5).day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 19
	 * </p>
	 *
	 * <p>
	 * Adjusting <code>dayOfYear</code> also changes other values such as {@link #day}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the year is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the day of the year should be increased. Type: Number.
	 * @return A calendar with the changed value for the day of the year.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfYearAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.DAY_OF_YEAR, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #dayOfWeek day of the week}. The addition of the value can have an effect on other values,
	 * for example the
	 * {@link #day}.
	 *
	 * <p>
	 * <b><code>DayOfWeek</code> after customization</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withDayOfWeekAdded(1).dayOfWeek()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 7
	 * </p>
	 *
	 * <p>
	 * <b>Day after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withDayOfWeekAdded(1).day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 15
	 * </p>
	 *
	 * <p>
	 * Adjusting <code>dayOfWeek</code> also changes other values such as the {@link #day}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the day of the week should be increased. Type: Number.
	 * @return A calendar with the changed value for the day of the week.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfWeekAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.DAY_OF_WEEK, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #dayOfWeekInMonth day of the week in the month}. The addition of the value can have an
	 * effect on other values,
	 * for example the {@link #day}.
	 *
	 * <p>
	 * <b><code>DayOfWeekInMonth</code> after customization</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 3).toUserCalendar().withDayOfWeekInMonthAdded(1).dayOfWeekInMonth()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * <p>
	 * <b>Day after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 14, 7, 55, 24, 13).toUserCalendar().withDayOfWeekInMonthAdded(8).day()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 9
	 * </p>
	 *
	 * <p>
	 * Adjusting <code>dayOfWeekInMonth</code> also changes other values such as {@link #day}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose day of the week in the month is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which the day of the week in the month should be increased. Type: Number.
	 * @return A calendar with the changed value for the day of the week in the month.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDayOfWeekInMonthAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.DAY_OF_WEEK_IN_MONTH, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #hour hour.} The addition of the value can affect other values, for example the
	 * {@link #day}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withHourAdded(20).hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 3
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current hour of the calendar. Type: Number.
	 * @return A calendar with the changed value for the hour.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withHourAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.HOUR_OF_DAY, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #amPm time of day}. The addition of the value can affect other values, for example the
	 * {@link #hour}.
	 *
	 * <pre>dateTime(2012, 8, 10, 19, 55, 24, 13).toUserCalendar().withAmPmAdded(1).amPm()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 0
	 * </p>
	 *
	 * <p>
	 * Since 19 hours is the afternoon, <code>amPm</code> is originally 1 (so p.m.).
	 * </p>
	 *
	 * <p>
	 * <b>Hour after adjustment</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 10, 19, 55, 24, 13).toUserCalendar().withAmPmAdded(1).hour()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 7
	 * </p>
	 *
	 * <p>
	 * Adjusting <code>amPm</code> also changes other values such as the {@link #hour}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose time of day is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value by which <code>amPm</code> should be increased. Type: Number.
	 * @return A calendar with the changed value for the time of day.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withAmPmAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.AM_PM, value);
	}

	/**
	 * Creates a new calendar from the given calendar, increasing the {@link #hour12 hour} by
	 * <code>value</code> {@link #hour12 in 12-hour format}. The addition of the value can have an
	 * effect on other values, for example the {@link #day}.
	 *
	 * <p>
	 * <b>hour &lt;= 12</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withHour12Added(2).hour12()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 9
	 * </p>
	 *
	 * <p>
	 * <b>hour &gt; 12</b>
	 * </p>
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withHour12Added(6).hour12()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose hour is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current hour of the calendar. Type: Number.
	 * @return A calendar with the changed value for the hour.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withHour12Added(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.HOUR, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #minute}. The addition of the value can have an effect on other values, for example
	 * the {@link #hour}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withMinuteAdded(2).minute()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 57
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose minute is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current minute of the calendar. Type: Number.
	 * @return A calendar with the changed value for the minute.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMinuteAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.MINUTE, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * {@link #second second.} The addition of the value can have an effect on other values, for example
	 * the {@link #minute}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withSecondAdded(2).second()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 26
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose second is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current second of the calendar. Type: Number.
	 * @return A calendar with the changed value for the second.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withSecondAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.SECOND, value);
	}

	/**
	 * Creates a new calendar from the given calendar, increasing the {@link #millisecond} by
	 * <code>value</code>. The addition of the value can have an effect on other values, for example
	 * the {@link #second}.
	 *
	 * <pre>dateTime(2012, 8, 10, 7, 55, 24, 13).toUserCalendar().withMillisecondAdded(2).millisecond()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 16
	 * </p>
	 *
	 * @param calendar
	 *        The calendar whose millisecond is to be changed. It can be a
	 *        {@link DateFunctions#toSystemCalendar system} or
	 *        {@link DateFunctions#toUserCalendar user calendar}.
	 * @param value
	 *        Value to be added to the current millisecond of the calendar. Type: Number.
	 * @return A calendar with the changed value for the millisecond.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withMillisecondAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.MILLISECOND, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the <code>time
	 * zone offset</code>.
	 *
	 * <p>
	 * See {@link DateFunctions#toSystemCalendar} and
	 * {@link DateFunctions#toUserCalendar}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar in which the field is to be changed.
	 * @param value
	 *        The value to be added to the field.
	 * @return A calendar with the modified value for the time zone offset.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withZoneOffsetAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.ZONE_OFFSET, value);
	}

	/**
	 * Creates a new calendar from the given calendar, adding <code>value</code> to the
	 * <code>daylight saving time offset</code>.
	 *
	 * <p>
	 * See {@link DateFunctions#toSystemCalendar} and
	 * {@link DateFunctions#toUserCalendar}.
	 * </p>
	 *
	 * @param calendar
	 *        The calendar in which the field is to be changed.
	 * @param value
	 *        The value to be added to the field.
	 * @return A calendar with the modified value for the daylight saving time offset.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar withDstOffsetAdded(@Mandatory Object calendar, @Mandatory Object value) {
		return withAdded(calendar, Calendar.DST_OFFSET, value);
	}

	private static Calendar with(Object calendar, int field, Object value) {
		if (calendar == null) {
			return null;
		}
		int fieldValue = asInt(CALL, value);
		Calendar result = copy(calendar);
		result.set(field, fieldValue);
		return result;
	}

	private static Calendar withAdded(Object calendar, int field, Object value) {
		if (calendar == null) {
			return null;
		}
		int amount = asInt(CALL, value);
		Calendar result = copy(calendar);
		result.add(field, amount);
		return result;
	}

	private static Calendar copy(Object calendar) {
		return (Calendar) asCalendar(CALL, calendar).clone();
	}

}
