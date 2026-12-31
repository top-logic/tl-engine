/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.time;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoField;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 * Conversion between days and points in time.
 * 
 * <p>
 * The application stores a day - a date without a time - as {@link Date} at midnight of the
 * {@link TimeZones#systemTimeZone() system time zone}. Such a value stands for the same day for every
 * user, whatever the time zone of the user is.
 * </p>
 * 
 * <p>
 * A day whose midnight is skipped by a change to daylight saving time starts at its first moment.
 * </p>
 */
public class Days {

	private Days() {
		// Only static methods.
	}

	/**
	 * Whether the given value is a day: midnight in the {@link TimeZones#systemTimeZone() system time
	 * zone}.
	 */
	public static boolean isDay(Date date) {
		return isStartOfDay(date, TimeZones.systemTimeZone());
	}

	/**
	 * The day the given point in time falls on in the given time zone.
	 * 
	 * @param date
	 *        The point in time.
	 * @param zone
	 *        The time zone in which the date of the point in time is read.
	 * @return The day as the application stores it, midnight in the {@link TimeZones#systemTimeZone()
	 *         system time zone}.
	 */
	public static Date toDay(Date date, TimeZone zone) {
		return startOf(localDate(date, zone), TimeZones.systemTimeZone());
	}

	/**
	 * The start of the given day in the given time zone, the inverse of
	 * {@link #toDay(Date, TimeZone)}.
	 * 
	 * @param day
	 *        A value that {@link #isDay(Date) is a day}.
	 * @param zone
	 *        The time zone in which the day starts.
	 * @return Midnight of the same date in the given time zone.
	 */
	public static Date fromDay(Date day, TimeZone zone) {
		return startOf(localDate(day, TimeZones.systemTimeZone()), zone);
	}

	/**
	 * The day at which a period ends that lasts until the given point in time.
	 * 
	 * @param end
	 *        The exclusive end of the period.
	 * @param zone
	 *        The time zone in which the date of the end is read.
	 * @return The first day after the period, as the application stores it: the
	 *         {@link #toDay(Date, TimeZone) day} of the given end if the period ends at the start of
	 *         this day, the following day otherwise.
	 */
	public static Date toEndDay(Date end, TimeZone zone) {
		LocalDate day = localDate(end, zone);
		return startOf(isStartOfDay(end, zone) ? day : day.plusDays(1), TimeZones.systemTimeZone());
	}

	/**
	 * Whether the given point in time is the start of a day in the given time zone.
	 */
	public static boolean isStartOfDay(Date date, TimeZone zone) {
		LocalDateTime local = toLocalDateTime(date, zone);
		LocalDateTime midnight = local.toLocalDate().atStartOfDay();
		// A day whose midnight is skipped by a change to daylight saving time starts later.
		return local.equals(midnight) || date.getTime() == toDate(midnight, zone).getTime();
	}

	private static Date startOf(LocalDate day, TimeZone zone) {
		return toDate(day.atStartOfDay(), zone);
	}

	private static LocalDate localDate(Date date, TimeZone zone) {
		return toLocalDateTime(date, zone).toLocalDate();
	}

	/**
	 * The local time of the given point in time in the given time zone.
	 * 
	 * @implNote Uses the offset of the {@link TimeZone} instead of the one of its
	 *           {@link TimeZone#toZoneId() zone ID}. For dates before 1900, the two differ, and the
	 *           application creates and displays a {@link Date} with the former.
	 */
	public static LocalDateTime toLocalDateTime(Date date, TimeZone zone) {
		long millis = date.getTime();
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis + zone.getOffset(millis)), ZoneOffset.UTC);
	}

	/**
	 * The point in time of the given local time in the given time zone, the inverse of
	 * {@link #toLocalDateTime(Date, TimeZone)}.
	 */
	public static Date toDate(LocalDateTime date, TimeZone zone) {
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
