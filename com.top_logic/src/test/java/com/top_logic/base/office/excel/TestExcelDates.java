/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel;

import static test.com.top_logic.base.office.DistinctTimeZones.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import org.apache.poi.util.LocaleUtil;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.time.TimeZones;

/**
 * Test for {@link ExcelDates}.
 */
public class TestExcelDates extends BasicTestCase {

	private static final LocalDate DAY = LocalDate.of(2026, 3, 15);

	private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 15, 1, 30, 45);

	private DistinctTimeZones _zones;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_zones = new DistinctTimeZones();
	}

	@Override
	protected void tearDown() throws Exception {
		_zones.restore();
		super.tearDown();
	}

	/** Midnight in the system time zone is written as that day. */
	public void testWriteDay() {
		Date day = inSystemZone(DAY.atStartOfDay());

		assertEquals(DAY.atStartOfDay(), ExcelDates.toLocalDateTime(day));
		assertEquals(DAY.atStartOfDay(), ExcelDates.toLocalDateTime(day.toInstant()));
		assertEquals(DAY.atStartOfDay(), ExcelDates.toLocalDateTime(DAY));
		assertFalse(ExcelDates.hasTime(ExcelDates.toLocalDateTime(day)));
	}

	/** Any other point in time is written in the time zone of the user. */
	public void testWritePointInTime() {
		Date time = inUserZone(TIME);

		assertEquals(TIME, ExcelDates.toLocalDateTime(time));
		assertEquals(TIME, ExcelDates.toLocalDateTime(time.toInstant()));
		assertEquals(TIME, ExcelDates.toLocalDateTime(TIME));
		assertTrue(ExcelDates.hasTime(ExcelDates.toLocalDateTime(time)));
	}

	/** A value with its own time zone keeps it, and the given {@link Calendar} is not modified. */
	public void testWriteOwnZone() {
		TimeZone ownZone = TimeZone.getTimeZone("GMT-03:00");
		Calendar calendar = new GregorianCalendar(ownZone);
		calendar.setTime(Date.from(TIME.toInstant(ZoneOffset.ofHours(-3))));
		calendar.set(Calendar.MILLISECOND, 999);
		Calendar copy = CalendarUtil.clone(calendar);

		assertEquals(TIME, ExcelDates.toLocalDateTime(calendar));
		assertEquals(copy, calendar);
		assertEquals(999, calendar.get(Calendar.MILLISECOND));

		assertEquals(TIME, ExcelDates.toLocalDateTime(ZonedDateTime.of(TIME, ZoneId.of("America/New_York"))));
		assertEquals(TIME, ExcelDates.toLocalDateTime(OffsetDateTime.of(TIME, ZoneOffset.ofHours(9))));
	}

	/** Milliseconds are cut off, not rounded to the next day. */
	public void testMilliseconds() {
		LocalDateTime endOfDay = DAY.atTime(23, 59, 59);

		assertEquals(endOfDay, ExcelDates.toLocalDateTime(inUserZone(endOfDay.plusNanos(999_000_000))));
		assertEquals(endOfDay, ExcelDates.toLocalDateTime(endOfDay.plusNanos(999_999_999)));
		LocalDateTime before1970 = LocalDateTime.of(1965, 7, 8, 23, 59, 59);
		assertEquals(before1970, ExcelDates.toLocalDateTime(inUserZone(before1970.plusNanos(999_000_000))));
	}

	/** A value that is no date has no date for a cell. */
	public void testNoDate() {
		assertNull(ExcelDates.toLocalDateTime(null));
		assertNull(ExcelDates.toLocalDateTime("2026-03-15"));
		assertNull(ExcelDates.toLocalDateTime(42));
		assertNull(ExcelDates.toDate(null));
	}

	/** Reading a cell: 00:00 is a day, any other value a time of the user. */
	public void testRead() {
		assertEquals(inSystemZone(DAY.atStartOfDay()), ExcelDates.toDate(DAY.atStartOfDay()));
		assertEquals(inUserZone(TIME), ExcelDates.toDate(TIME));
	}

	/** What is written is read back. */
	public void testRoundTrip() {
		for (int year : new int[] { 1900, 1945, 1981, 2026, 9999 }) {
			for (int month = 1; month <= 12; month++) {
				// The offsets of the time zones differ between the years and months.
				Date day = inSystemZone(LocalDateTime.of(year, month, 28, 0, 0));
				assertEquals(day, ExcelDates.toDate(ExcelDates.toLocalDateTime(day)));

				Date time = inUserZone(LocalDateTime.of(year, month, 28, 23, 59, 59));
				assertEquals(time, ExcelDates.toDate(ExcelDates.toLocalDateTime(time)));
			}
		}
	}

	/**
	 * Before 1900, the offsets of {@link TimeZone} and {@link ZoneId} differ; a day created with a
	 * {@link Calendar} is still recognized.
	 */
	public void testDayBefore1900() {
		Calendar calendar = CalendarUtil.createCalendar(TimeZones.systemTimeZone());
		calendar.clear();
		calendar.set(1800, Calendar.JANUARY, 1);

		LocalDateTime local = ExcelDates.toLocalDateTime(calendar.getTime());
		assertEquals(LocalDateTime.of(1800, 1, 1, 0, 0), local);
		assertEquals(calendar.getTime(), ExcelDates.toDate(local));
	}

	/** A day whose midnight is skipped by the change to daylight saving time is a day. */
	public void testSkippedMidnight() {
		TimeZone zone = TimeZone.getTimeZone("America/Havana");
		LocalDate day = LocalDate.of(2024, 3, 10);
		Date start = Date.from(day.atStartOfDay(zone.toZoneId()).toInstant());

		executeInSystemTimeZone(zone, () -> {
			assertEquals(day.atStartOfDay(), ExcelDates.toLocalDateTime(start));
			assertEquals(start, ExcelDates.toDate(day.atStartOfDay()));
			return null;
		});
	}

	/** Excel has dates from 1900 to 9999, others have a readable text. */
	public void testRange() throws Exception {
		assertFalse(ExcelDates.isInRange(LocalDateTime.of(1899, 12, 31, 23, 59, 59)));
		assertTrue(ExcelDates.isInRange(LocalDateTime.of(1900, 1, 1, 0, 0)));
		assertTrue(ExcelDates.isInRange(LocalDateTime.of(9999, 12, 31, 23, 59, 59)));
		assertFalse(ExcelDates.isInRange(LocalDateTime.of(10000, 1, 1, 0, 0)));

		executeInLocale(Locale.GERMANY, () -> {
			assertEquals("31.12.1899", ExcelDates.toText(LocalDateTime.of(1899, 12, 31, 0, 0)));
			String text = ExcelDates.toText(LocalDateTime.of(1500, 2, 3, 4, 5, 6));
			assertTrue(text, text.contains("1500") && text.contains("04:05:06"));
		});
	}

	/** Formulas are evaluated in the time zone of the user, the setting before is restored. */
	public void testEvaluate() {
		TimeZone user = ThreadContext.getTimeZone();
		assertEquals(user, ExcelDates.evaluate(LocaleUtil::getUserTimeZone));
		assertEquals(TimeZone.getDefault(), LocaleUtil.getUserTimeZone());

		LocaleUtil.setUserTimeZone(TimeZones.UTC);
		try {
			assertEquals(user, ExcelDates.evaluate(LocaleUtil::getUserTimeZone));
			assertEquals(TimeZones.UTC, LocaleUtil.getUserTimeZone());
		} finally {
			LocaleUtil.resetUserTimeZone();
		}
	}

	/**
	 * The suite with the services needed for formatting.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestExcelDates.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE));
	}

}
