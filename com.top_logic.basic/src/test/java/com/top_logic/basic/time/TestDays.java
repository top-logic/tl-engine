/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.time;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

/**
 * Test for {@link Days}.
 */
public class TestDays extends BasicTestCase {

	private static final TimeZone SYSTEM = TimeZone.getTimeZone("Europe/Berlin");

	private static final TimeZone EAST = TimeZone.getTimeZone("Asia/Kolkata");

	private static final TimeZone WEST = TimeZone.getTimeZone("America/New_York");

	/** A time zone in which the midnight of {@link #SKIPPED_MIDNIGHT} does not exist. */
	private static final TimeZone HAVANA = TimeZone.getTimeZone("America/Havana");

	private static final LocalDate SKIPPED_MIDNIGHT = LocalDate.of(2024, 3, 10);

	private static final LocalDate DAY = LocalDate.of(2026, 12, 24);

	/** Only midnight in the system time zone is a day, whatever class the date is of. */
	public void testIsDay() {
		inSystemZone(SYSTEM, () -> {
			Date day = at(DAY.atStartOfDay(), SYSTEM);
			assertTrue(Days.isDay(day));
			assertTrue(Days.isDay(new Timestamp(day.getTime())));
			assertFalse(Days.isDay(new Date(day.getTime() + 1)));
			assertFalse(Days.isDay(new Date(day.getTime() - 1)));
			assertFalse(Days.isDay(at(DAY.atStartOfDay(), EAST)));
			assertFalse(Days.isDay(at(DAY.atStartOfDay(), WEST)));
		});
	}

	/** A point in time belongs to the day read in the given time zone. */
	public void testToDay() {
		inSystemZone(SYSTEM, () -> {
			Date day = at(DAY.atStartOfDay(), SYSTEM);
			for (TimeZone zone : List.of(SYSTEM, EAST, WEST)) {
				assertEquals(day, Days.toDay(at(DAY.atStartOfDay(), zone), zone));
				assertEquals(day, Days.toDay(at(DAY.atTime(23, 59, 59), zone), zone));
				assertEquals(at(DAY.atStartOfDay(), zone), Days.fromDay(day, zone));
			}
			assertEquals("At midnight of the system, it is still the day before in the west.",
				at(DAY.minusDays(1).atStartOfDay(), SYSTEM), Days.toDay(day, WEST));
		});
	}

	/** A period ending within a day includes this day. */
	public void testToEndDay() {
		inSystemZone(SYSTEM, () -> {
			Date day = at(DAY.atStartOfDay(), SYSTEM);
			for (TimeZone zone : List.of(SYSTEM, EAST, WEST)) {
				assertEquals(day, Days.toEndDay(at(DAY.atStartOfDay(), zone), zone));
				assertEquals(day, Days.toEndDay(at(DAY.minusDays(1).atTime(0, 1), zone), zone));
				assertEquals(day, Days.toEndDay(at(DAY.minusDays(1).atTime(23, 59, 59), zone), zone));
			}
		});
	}

	/** A day whose midnight is skipped by the change to daylight saving time starts later. */
	public void testSkippedMidnight() {
		Date start = at(SKIPPED_MIDNIGHT.atTime(1, 0), HAVANA);
		inSystemZone(HAVANA, () -> {
			assertTrue(Days.isDay(start));
			assertEquals(at(SKIPPED_MIDNIGHT.atStartOfDay(), EAST), Days.fromDay(start, EAST));
			assertEquals(start, Days.toDay(at(SKIPPED_MIDNIGHT.atTime(12, 0), EAST), EAST));
		});
		inSystemZone(SYSTEM, () -> {
			Date day = at(SKIPPED_MIDNIGHT.atStartOfDay(), SYSTEM);
			assertEquals(start, Days.fromDay(day, HAVANA));
			assertEquals(day, Days.toDay(start, HAVANA));
			assertEquals(day, Days.toEndDay(start, HAVANA));
		});
	}

	private static Date at(LocalDateTime local, TimeZone zone) {
		return Date.from(local.atZone(zone.toZoneId()).toInstant());
	}

	private static void inSystemZone(TimeZone zone, Runnable check) {
		executeInSystemTimeZone(zone, () -> {
			check.run();
			return null;
		});
	}

	/** The test suite with the system time zone. */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(
			ServiceTestSetup.createSetup(TestDays.class, TimeZones.Module.INSTANCE));
	}

}
