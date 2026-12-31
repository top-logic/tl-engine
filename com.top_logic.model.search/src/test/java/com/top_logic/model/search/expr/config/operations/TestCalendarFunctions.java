/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.util.error.TopLogicException;

/**
 * Test of the TL-Script functions that read and modify a field of a {@link Calendar}.
 */
@SuppressWarnings("javadoc")
public class TestCalendarFunctions extends AbstractSearchExpressionTest {

	/** 2020-09-13, 12:26:40, a Sunday. */
	private static final long TIME = 1600000000000L;

	private static final long SECOND = 1000;

	private static final long MINUTE = 60 * SECOND;

	private static final long HOUR = 60 * MINUTE;

	private static final long DAY = 24 * HOUR;

	public void testFields() throws Exception {
		assertField(1, "era");
		assertField(2020, "year");
		assertField(8, "month");
		assertField(37, "week");
		assertField(2, "weekOfMonth");
		assertField(257, "dayOfYear");
		assertField(13, "day");
		assertField(Calendar.SUNDAY, "dayOfWeek");
		assertField(2, "dayOfWeekInMonth");
		assertField(Calendar.PM, "amPm");
		assertField(12, "hour");
		assertField(0, "hour12");
		assertField(26, "minute");
		assertField(40, "second");
		assertField(0, "millisecond");
		assertField(0, "zoneOffset");
		assertField(0, "dstOffset");
	}

	public void testOffsets() throws Exception {
		Calendar calendar = calendar("Europe/Berlin");
		assertEquals((double) HOUR, eval("c -> $c.zoneOffset()", calendar));
		assertEquals((double) HOUR, eval("c -> $c.dstOffset()", calendar));
	}

	public void testUpdate() throws Exception {
		assertTime(-125860044800000L, "withEra", 0);
		assertTime(-62082156800000L, "withYear", 2);
		assertTime(1584102400000L, "withMonth", 2);
		assertTime(1578832000000L, "withWeek", 2);
		assertTime(TIME, "withWeekOfMonth", 2);
		assertTime(1577968000000L, "withDayOfYear", 2);
		assertTime(TIME - 11 * DAY, "withDay", 2);
		assertTime(TIME - 6 * DAY, "withDayOfWeek", 2);
		assertTime(TIME - 14 * DAY, "withDayOfWeekInMonth", 0);
		assertTime(TIME - 12 * HOUR, "withAmPm", Calendar.AM);
		assertTime(TIME - 10 * HOUR, "withHour", 2);
		assertTime(TIME + 2 * HOUR, "withHour12", 2);
		assertTime(TIME - 24 * MINUTE, "withMinute", 2);
		assertTime(TIME - 38 * SECOND, "withSecond", 2);
		assertTime(TIME + 2, "withMillisecond", 2);
		assertTime(TIME - 2, "withZoneOffset", 2);
		assertTime(TIME - 2, "withDstOffset", 2);
	}

	public void testAdd() throws Exception {
		assertTime(TIME, "withEraAdded", 0);
		assertTime(1663072000000L, "withYearAdded", 2);
		assertTime(1605270400000L, "withMonthAdded", 2);
		assertTime(TIME + 14 * DAY, "withWeekAdded", 2);
		assertTime(TIME + 14 * DAY, "withWeekOfMonthAdded", 2);
		assertTime(TIME + 2 * DAY, "withDayOfYearAdded", 2);
		assertTime(TIME + 2 * DAY, "withDayAdded", 2);
		assertTime(TIME + 2 * DAY, "withDayOfWeekAdded", 2);
		assertTime(TIME + 14 * DAY, "withDayOfWeekInMonthAdded", 2);
		assertTime(TIME + DAY, "withAmPmAdded", 2);
		assertTime(TIME + 2 * HOUR, "withHourAdded", 2);
		assertTime(TIME + 2 * HOUR, "withHour12Added", 2);
		assertTime(TIME + 2 * MINUTE, "withMinuteAdded", 2);
		assertTime(TIME - 2 * SECOND, "withSecondAdded", -2);
		assertTime(TIME + 2, "withMillisecondAdded", 2);
		// The offsets of a time zone cannot be added.
		assertTime(TIME, "withZoneOffsetAdded", 0);
		assertTime(TIME, "withDstOffsetAdded", 0);
	}

	public void testArgumentIsNotModified() throws Exception {
		Calendar calendar = calendar("UTC");
		eval("c -> $c.withDay(1)", calendar);
		assertEquals(TIME, calendar.getTimeInMillis());
	}

	public void testNull() throws Exception {
		assertNull(eval("withYear(null, 2)"));
		assertNull(eval("withYearAdded(null, 2)"));
		assertFails("c -> $c.year()", null);
	}

	public void testNoCalendar() throws Exception {
		assertFails("c -> $c.year()", new Date(TIME));
		assertFails("c -> $c.year()", "2020");
		assertFails("c -> $c.withYear(2)", new Date(TIME));
		assertFails("c -> $c.withYear('x')", calendar("UTC"));
	}

	private void assertField(int expected, String function) throws Exception {
		assertEquals(function, (double) expected, eval("c -> $c." + function + "()", calendar("UTC")));
	}

	private void assertTime(long expected, String function, int value) throws Exception {
		Calendar result = (Calendar) eval("c -> $c." + function + "(" + value + ")", calendar("UTC"));
		assertEquals(function, expected, result.getTimeInMillis());
	}

	private void assertFails(String script, Object argument) throws Exception {
		try {
			Object result = eval(script, argument);
			fail("Must fail for '" + argument + "', got: " + result);
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	private static Calendar calendar(String zone) {
		Calendar result = Calendar.getInstance(TimeZone.getTimeZone(zone), Locale.GERMANY);
		result.setTimeInMillis(TIME);
		return result;
	}

	public static Test suite() {
		return suite(TestCalendarFunctions.class);
	}

}
