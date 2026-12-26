/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;
import java.util.function.Supplier;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.util.LocaleUtil;

import com.top_logic.basic.format.configured.Formatter;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.mig.html.HTMLFormatter;

/**
 * Conversion between the dates of the application and the dates of Excel cells.
 * 
 * <p>
 * The date of an Excel cell has no time zone. Therefore, a cell holds what the application displays
 * to the user:
 * </p>
 * 
 * <ul>
 * <li>A {@link Date} or {@link Instant} at midnight of the {@link TimeZones#systemTimeZone() system
 * time zone} is a day. That is how the application stores a date without a time. The cell holds that
 * day at 00:00, independently of the time zone of the user.</li>
 * <li>Any other {@link Date} or {@link Instant} is a point in time. The cell holds its date and time
 * in the {@link ThreadContext#getTimeZone() time zone of the user}.</li>
 * <li>A value with its own time zone ({@link Calendar}, {@link ZonedDateTime},
 * {@link OffsetDateTime}) keeps the date and time of that zone.</li>
 * <li>A {@link LocalDate} or {@link LocalDateTime} is taken as it is.</li>
 * </ul>
 * 
 * <p>
 * Reading a cell is the inverse operation: a value at 00:00 is a day, any other value is a time in
 * the time zone of the user. The time 00:00 always stands for a day, therefore a point in time that
 * happens to be midnight in the time zone of the user is read as the day.
 * </p>
 * 
 * @see #toLocalDateTime(Object)
 * @see #toDate(LocalDateTime)
 */
public class ExcelDates {

	/** The first year Excel has dates for. */
	public static final int MIN_YEAR = 1900;

	/** The last year Excel has dates for. */
	public static final int MAX_YEAR = 9999;

	private ExcelDates() {
		// Only static methods.
	}

	/**
	 * The date and time to write to an Excel cell for the given value.
	 * 
	 * <p>
	 * The result has no fraction of a second: Excel rounds when displaying a value, so that the last
	 * millisecond of a day would be displayed as the next day.
	 * </p>
	 * 
	 * @param value
	 *        The application value, may be <code>null</code>. It is not modified.
	 * @return The date and time without a time zone, or <code>null</code> if the given value is no
	 *         date. The result may be {@link #isInRange(LocalDateTime) outside the range} of Excel.
	 */
	public static LocalDateTime toLocalDateTime(Object value) {
		LocalDateTime result = toExactLocalDateTime(value);
		return result == null ? null : result.truncatedTo(ChronoUnit.SECONDS);
	}

	private static LocalDateTime toExactLocalDateTime(Object value) {
		if (value instanceof Date date) {
			return pointInTime(date.getTime(), ThreadContext.getTimeZone());
		} else if (value instanceof Instant instant) {
			return pointInTime(instant.toEpochMilli(), ThreadContext.getTimeZone());
		} else if (value instanceof Calendar calendar) {
			return inZone(calendar.getTimeInMillis(), calendar.getTimeZone());
		} else if (value instanceof LocalDate day) {
			return day.atStartOfDay();
		} else if (value instanceof LocalDateTime dateTime) {
			return dateTime;
		} else if (value instanceof ZonedDateTime zoned) {
			return zoned.toLocalDateTime();
		} else if (value instanceof OffsetDateTime offset) {
			return offset.toLocalDateTime();
		}
		return null;
	}

	/**
	 * The day for midnight in the system time zone, the local time in the given zone otherwise.
	 */
	private static LocalDateTime pointInTime(long millis, TimeZone zone) {
		TimeZone systemZone = TimeZones.systemTimeZone();
		LocalDateTime systemTime = inZone(millis, systemZone);
		LocalDateTime day = systemTime.toLocalDate().atStartOfDay();
		// A day whose midnight is skipped by a change to daylight saving time starts later.
		if (systemTime.equals(day) || millis == inZone(day, systemZone).getTime()) {
			return day;
		}
		return inZone(millis, zone);
	}

	/**
	 * The day a point in time belongs to.
	 * 
	 * @param date
	 *        The point in time.
	 * @param zone
	 *        The time zone deciding the day of a value that has a time.
	 * @return The day as the application stores it, midnight in the {@link TimeZones#systemTimeZone()
	 *         system time zone}. A value that already is such a day represents the same day in the
	 *         result, independently of the given time zone.
	 */
	public static Date toDay(Date date, TimeZone zone) {
		LocalDateTime local = pointInTime(date.getTime(), zone);
		return toDate(local.toLocalDate().atStartOfDay());
	}

	/**
	 * Whether Excel can represent the given date.
	 * 
	 * <p>
	 * A date outside is written as {@link #toText(LocalDateTime) text}.
	 * </p>
	 * 
	 * @param date
	 *        The result of {@link #toLocalDateTime(Object)}, not <code>null</code>.
	 */
	public static boolean isInRange(LocalDateTime date) {
		return date.getYear() >= MIN_YEAR && date.getYear() <= MAX_YEAR;
	}

	/**
	 * Whether the given date is a point in time that must be displayed with its time, in contrast to
	 * a day.
	 * 
	 * @param date
	 *        The result of {@link #toLocalDateTime(Object)}, not <code>null</code>.
	 */
	public static boolean hasTime(LocalDateTime date) {
		return !date.toLocalTime().equals(LocalTime.MIDNIGHT);
	}

	/**
	 * The text for a date in the format of the current user, for a date that is
	 * {@link #isInRange(LocalDateTime) outside the range} of Excel or part of a longer text.
	 * 
	 * @param date
	 *        The result of {@link #toLocalDateTime(Object)}, not <code>null</code>.
	 */
	public static String toText(LocalDateTime date) {
		Formatter formatter = HTMLFormatter.getInstance();
		return hasTime(date) ? formatter.formatDateTime(toDate(date)) : formatter.formatDate(toDate(date));
	}

	/**
	 * The application value for the date and time read from an Excel cell.
	 * 
	 * @param date
	 *        The date and time of the cell, may be <code>null</code>.
	 * @return Midnight in the {@link TimeZones#systemTimeZone() system time zone} for a value at
	 *         00:00, the time in the {@link ThreadContext#getTimeZone() time zone of the user} for
	 *         any other value, <code>null</code> for <code>null</code>.
	 */
	public static Date toDate(LocalDateTime date) {
		if (date == null) {
			return null;
		}
		return inZone(date, hasTime(date) ? ThreadContext.getTimeZone() : TimeZones.systemTimeZone());
	}

	/**
	 * The application value of the given cell containing a date.
	 * 
	 * @param cell
	 *        A numeric cell, or a formula cell with a numeric result.
	 * @return See {@link #toDate(LocalDateTime)}, <code>null</code> if the cell contains no valid
	 *         date.
	 */
	public static Date getDate(Cell cell) {
		return toDate(cell.getLocalDateTimeCellValue());
	}

	/**
	 * Evaluates formulas such that a computed date is one {@link #getDate(Cell)} expects.
	 * 
	 * <p>
	 * POI computes the current time and the current day (<code>NOW()</code>, <code>TODAY()</code>) in
	 * the time zone of {@link LocaleUtil#getUserTimeZone()}. During the evaluation, this is the
	 * {@link ThreadContext#getTimeZone() time zone of the user}.
	 * </p>
	 * 
	 * @param evaluation
	 *        Performs the evaluation using a {@link FormulaEvaluator}.
	 * @return The result of the given evaluation.
	 */
	public static <T> T evaluate(Supplier<T> evaluation) {
		TimeZone before = LocaleUtil.getUserTimeZone();
		LocaleUtil.setUserTimeZone(ThreadContext.getTimeZone());
		try {
			return evaluation.get();
		} finally {
			if (before.equals(TimeZone.getDefault())) {
				// The value without a setting for the current thread.
				LocaleUtil.resetUserTimeZone();
			} else {
				LocaleUtil.setUserTimeZone(before);
			}
		}
	}

	/**
	 * The local time of the given point in time.
	 * 
	 * @implNote Uses the offset of the {@link TimeZone} instead of the one of its
	 *           {@link TimeZone#toZoneId() zone ID}. For dates before 1900, the two differ, and the
	 *           application creates and displays a {@link Date} with the former.
	 */
	private static LocalDateTime inZone(long millis, TimeZone zone) {
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis + zone.getOffset(millis)), ZoneOffset.UTC);
	}

	/**
	 * The point in time of the given local time, the inverse of {@link #inZone(long, TimeZone)}.
	 */
	private static Date inZone(LocalDateTime date, TimeZone zone) {
		GregorianCalendar calendar = new GregorianCalendar(zone);
		// A local date uses the Gregorian calendar for all times.
		calendar.setGregorianChange(new Date(Long.MIN_VALUE));
		calendar.clear();
		calendar.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth(), date.getHour(), date.getMinute(),
			date.getSecond());
		calendar.set(Calendar.MILLISECOND, date.get(ChronoField.MILLI_OF_SECOND));
		return calendar.getTime();
	}

}
