/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.Calendar;
import java.util.Date;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SearchExpressions;
import com.top_logic.model.search.expr.SideEffect;

/**
 * TL-Script functions creating, converting, and comparing date values.
 */
@ScriptPrefix("")
public class DateFunctions extends TLScriptFunctions {

	/**
	 * Constructs a date value representing a day of a year (in the system calendar). Compatible with
	 * <code>tl.core:Date</code> values.
	 *
	 * <p>
	 * This value can be stored in attributes of type <code>tl.core:Date</code> or can be further
	 * examined with {@link #toSystemCalendar}.
	 * </p>
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Unformatted date</b>
	 * </p>
	 *
	 * <pre>date(2012, 11, 31)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 31.12.2012
	 * </p>
	 *
	 * <p>
	 * <b>Formatted date</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yyy").format(date(2012, 11, 31))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 30-12-2012
	 * </p>
	 *
	 * @param year
	 *        Year of the date. Type: Number.
	 * @param month
	 *        Month of the date. Counting starts from 0 (January = 0, February = 1 etc.). Type: Number.
	 * @param day
	 *        Day of the date. Counting starts at 1 (1 = first day of the month). Type: Number.
	 * @return A date value for the specified day of the year in the system calendar.
	 */
	@Label("Construct date")
	@SideEffectFree
	@ResultType(TypeSpec.DATE_TYPE)
	public static Date date(@Mandatory Object year, @Mandatory Object month, @Mandatory Object day) {
		Calendar calendar = CalendarUtil.createCalendar();
		calendar.set(asInt(CALL, year), asInt(CALL, month), asInt(CALL, day), 0, 0, 0);
		calendar.set(Calendar.MILLISECOND, 0);
		return calendar.getTime();
	}

	/**
	 * Constructs a date value that represents a point in time (in the user calendar). Compatible
	 * with <code>tl.core:DateTime</code> values.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Unformatted date</b>
	 * </p>
	 *
	 * <pre>dateTime(2021, 11, 31, 23, 59, 59, 999)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 31.12.2021
	 * </p>
	 *
	 * <p>
	 * <b>Formatted date</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy HH:mm:ss").format(dateTime(2021, 11, 31, 23, 59, 59, 999))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 31-12-21 23:59:59
	 * </p>
	 *
	 * <p>
	 * <b>Incomplete date</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy HH:mm:ss").format(dateTime(2021, 11, 31))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 31-12-21 00:00:00
	 * </p>
	 *
	 * @param year
	 *        Year of the date. Type: Number.
	 * @param month
	 *        Month of the date. Counting starts from 0 (January = 0, February = 1 etc.). Type: Number.
	 * @param day
	 *        Day of the date. Counting starts at 1 (1 = first day of the month). Type: Number.
	 * @param hour
	 *        Hour of the date. Type: Number.
	 * @param minute
	 *        Minute of the date. Type: Number.
	 * @param second
	 *        Second of the date. Type: Number.
	 * @param millisecond
	 *        Millisecond of the date. Type: Number.
	 * @return A date value for the specified day of the year including the time in the user calendar.
	 */
	@Label("Construct time")
	@SideEffectFree
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Date dateTime(@Mandatory Object year, @Mandatory Object month, @Mandatory Object day,
			@IntDefault(0) Object hour, @IntDefault(0) Object minute, @IntDefault(0) Object second,
			@IntDefault(0) Object millisecond) {
		Calendar calendar = CalendarUtil.createCalendarInUserTimeZone();
		calendar.set(asInt(CALL, year), asInt(CALL, month), asInt(CALL, day), asInt(CALL, hour),
			asInt(CALL, minute), asInt(CALL, second));
		calendar.set(Calendar.MILLISECOND, asInt(CALL, millisecond));
		return calendar.getTime();
	}

	/**
	 * Constructs a date value that represents the current time (in the user calendar). Compatible
	 * with <code>tl.core:DateTime</code> values.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Unformatted date</b>
	 * </p>
	 *
	 * <pre>now()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 06.10.2021
	 * </p>
	 *
	 * <p>
	 * <b>Formatted date</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yyy hh:mm:ss").format(now())</pre>
	 *
	 * <p>
	 * <b>Output:</b> 06-10-2021 02:33:35
	 * </p>
	 *
	 * @return A date value corresponding to the current time according to the user calendar.
	 */
	@Label("Current time")
	@SideEffectFree
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Date now() {
		return new Date();
	}

	/**
	 * Constructs a date value representing the current day of the year from the user calendar point
	 * of view, represented by a <code>tl.core:Date</code> value (in the system calendar).
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Unformatted date</b>
	 * </p>
	 *
	 * <pre>today()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 06.10.2021
	 * </p>
	 *
	 * <p>
	 * <b>Formatted date</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yyy hh:mm:ss").format(today())</pre>
	 *
	 * <p>
	 * <b>Output:</b> 06-10-2021 05:00:00
	 * </p>
	 *
	 * @return A date value representing the actual day according to the user calendar.
	 */
	@Label("Current date")
	@SideEffectFree
	@ResultType(TypeSpec.DATE_TYPE)
	public static Date today() {
		Calendar now = CalendarUtil.createCalendarInUserTimeZone();
		Calendar target = CalendarUtil.clone(now);
		target.setTimeZone(TimeZones.systemTimeZone());
		target.clear();
		CalendarUtil.copyFieldValue(now, target, Calendar.YEAR);
		CalendarUtil.copyFieldValue(now, target, Calendar.MONTH);
		CalendarUtil.copyFieldValue(now, target, Calendar.DAY_OF_MONTH);
		target.set(Calendar.HOUR_OF_DAY, 0);
		target.set(Calendar.MINUTE, 0);
		target.set(Calendar.SECOND, 0);
		target.set(Calendar.MILLISECOND, 0);
		return target.getTime();
	}

	/**
	 * Converts the given parameter into a date value.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Calendar as parameter</b>
	 * </p>
	 *
	 * <pre>toDate(date(2012, 5, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 05.06.2012
	 * </p>
	 *
	 * <p>
	 * <b>Number as parameter</b>
	 * </p>
	 *
	 * <pre>toDate(1338822000000)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 05.06.2012
	 * </p>
	 *
	 * @param timestamp
	 *        A calendar with a date value. Depending on the calendar (system calendar or user calendar),
	 *        the value is compatible with <code>tl.core:Date</code> or <code>tl.core:DateTime</code>.
	 *        Milliseconds since 1970-01-01:00:00.000. The inverse of this is
	 *        {@link #toMillis toMillis()}. Type:
	 *        Number.
	 * @return A date value representing the day of the calendar or the day of the milliseconds.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Date toDate(@Mandatory Object timestamp) {
		return timestamp == null ? null : asDate(CALL, timestamp);
	}

	/**
	 * Constructs a millisecond value (since 1970-01-01:00:00.000) from the given date value
	 * <code>date</code>.
	 *
	 * <p>
	 * The inverse function is {@link #toDate toDate($number)}.
	 * </p>
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>date(2012, 5, 5).toMillis()</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1.338.822.000.000
	 * </p>
	 *
	 * @param date
	 *        A date value to be converted into milliseconds.
	 * @return The milliseconds representing the date value since 1970-01-01:00:00:00,000.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.LONG_TYPE)
	public static Double toMillis(@Mandatory Object date) {
		return date == null ? null : toNumber(asDate(CALL, date).getTime());
	}

	/**
	 * Transforms a date value to a user calendar to be able to <a class="tlObject" href="?page=DateAccess">access</a> and
	 * <a class="tlObject" href="?page=DateManipulation">manipulate</a> fields like year, month, etc.
	 *
	 * <p>
	 * The date value is expected to be of type <code>tl.core:DateTime</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>toUserCalendar(date(2012, 5, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> (User) calendar object
	 * </p>
	 *
	 * @param date
	 *        A date value to be represented by the calendar.
	 * @return A user calendar representing the date from <code>date</code>.
	 */
	@Effect(SideEffect.NONE)
	@CallDependent(CallProperties.ConstantForNull.class)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar toUserCalendar(@Mandatory Object date) {
		if (date == null) {
			return null;
		}
		Calendar result = CalendarUtil.createCalendarInUserTimeZone();
		result.setTime(asDate(CALL, date));
		return result;
	}

	/**
	 * Transforms a date value to a system calendar to be able to <a class="tlObject" href="?page=DateAccess">access</a> and
	 * <a class="tlObject" href="?page=DateManipulation">manipulate</a> fields like year, month, etc.
	 *
	 * <p>
	 * The date value is expected to be of type <code>tl.core:Date</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>toSystemCalendar(date(2012, 5, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> (System) calendar object
	 * </p>
	 *
	 * @param date
	 *        A date value to be represented by the calendar.
	 * @return A system calendar representing the date value from <code>date</code>.
	 */
	@Effect(SideEffect.NONE)
	@CallDependent(CallProperties.ConstantForNull.class)
	@ResultType(TypeSpec.DATE_TIME_TYPE)
	public static Calendar toSystemCalendar(@Mandatory Object date) {
		return date == null ? null : CalendarUtil.createCalendar(asDate(CALL, date));
	}

	/**
	 * Converts the time <code>timestamp</code> to a date.
	 *
	 * <p>
	 * <b>Note: </b>The output may differ depending on the calendar's time zone.
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy hh:mm:ss").format(roundDay(now()))</pre>
	 *
	 * <p>
	 * <b>Output: </b>07-10-21 05:00:00
	 * </p>
	 *
	 * @param timestamp
	 *        A date value that represents a point in time.
	 * @return A date value representing the specified point in time. Specifications for time (hours, minutes
	 *         etc.) are reset.
	 */
	@Label("Convert timestamp to date")
	public static SearchExpression roundDay(@Mandatory SearchExpression timestamp) {
		return SearchExpressionFactory.day(timestamp);
	}

	/**
	 * Checks if the date <code>e1</code> is equal to the date <code>e2</code>. Only whole days are
	 * compared and no clock times are taken into account.
	 *
	 * <p>
	 * Is equivalent to
	 * </p>
	 *
	 * <pre>$e1.day() == $e2.day()</pre>
	 *
	 * <p>
	 * <b>Simple date</b>
	 * </p>
	 *
	 * <pre>date(2021, 10, 5).isDateEqual(date(2021, 10, 5))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Date with time</b>
	 * </p>
	 *
	 * <pre>dateTime(2021, 10, 5, 12, 24, 55).isDateEqual(dateTime(2021, 10, 5, 15, 24, 23))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since only the day is compared and the time of day is ignored, <code>true</code> is returned
	 * here as well.
	 * </p>
	 *
	 * @param e1
	 *        Date to be compared with <code>e2</code>.
	 * @param e2
	 *        Date to be compared with <code>e1</code>.
	 * @return <code>true</code>, if the result of the evaluation says that the two dates are identical to
	 *         the day.
	 */
	@Label("Equality on daily data")
	public static SearchExpression isDateEqual(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressions.isDateEqual(e1, e2);
	}

	/**
	 * Checks if the date <code>e1</code> is greater than the date <code>e2</code>. Only whole days
	 * are compared and no clock times are taken into account.
	 *
	 * <p>
	 * Is equivalent to
	 * </p>
	 *
	 * <pre>$e1.day() &gt; $e2.day()</pre>
	 *
	 * <p>
	 * <b>Simple date</b>
	 * </p>
	 *
	 * <pre>date(2021, 10, 5).isDateGreater(date(2021, 10, 4))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Simple same date</b>
	 * </p>
	 *
	 * <pre>date(2021, 10, 5).isDateGreater(date(2021, 10, 5))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>false</code>
	 * </p>
	 *
	 * <p>
	 * Since the dates are equal, the first date is not greater than the second.
	 * </p>
	 *
	 * <p>
	 * <b>Date with time</b>
	 * </p>
	 *
	 * <pre>dateTime(2021, 10, 5, 12, 24, 55).isDateGreater(dateTime(2021, 10, 5, 1, 24, 23))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>false</code>
	 * </p>
	 *
	 * <p>
	 * Since only to the day is compared and the time of day is not considered, <code>false</code> is
	 * returned here.
	 * </p>
	 *
	 * @param e1
	 *        Date to be compared with <code>e2</code>.
	 * @param e2
	 *        Date to be compared with <code>e1</code>.
	 * @return <code>true</code>, if the result of the evaluation says that the date <code>e1</code> is
	 *         greater than the date <code>e2</code>.
	 */
	@Label("Order of day data")
	public static SearchExpression isDateGreater(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressions.isDateGreater(e1, e2);
	}

}
