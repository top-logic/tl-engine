/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.base.office.DistinctTimeZones;

import com.top_logic.basic.time.Days;
import com.top_logic.layout.react.control.calendar.CalendarEvent;
import com.top_logic.layout.view.element.ExpressionCalendarModel;
import com.top_logic.layout.view.element.ExpressionCalendarModel.EventExprs;

/**
 * Tests that an all-day event of a {@code <calendar>} given by {@link Days days} lies on the same day
 * for every user, and that the write-back functions receive days for it.
 *
 * @see ExpressionCalendarModel
 */
public class TestCalendarAllDay extends AbstractSelectableTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 24);

	/** A day of 23 hours in the system time zone. */
	private static final LocalDate SHORT_DAY = LocalDate.of(2026, 3, 29);

	private Date _start;

	private Date _end;

	private boolean _allDay;

	/** What the last write-back function received. */
	private Date _writtenStart;

	/** @see #_writtenStart */
	private Date _writtenEnd;

	/** A day is displayed as this day, also at the borders of the displayed interval. */
	public void testDisplayedOnSameDay() {
		DistinctTimeZones.forEachUser(() -> {
			for (LocalDate day : List.of(DAY, SHORT_DAY)) {
				event(system(day), system(day.plusDays(1)), true);

				CalendarEvent event = displayed(day, day.plusDays(1));
				assertEquals(user(day), event.getStart());
				assertEquals(user(day.plusDays(1)), event.getEnd());
				assertDisplayed(0, day.minusDays(7), day);
				assertDisplayed(0, day.plusDays(1), day.plusDays(8));
				assertDisplayed(1, day.minusDays(6), day.plusDays(1));
				assertDisplayed(1, day, day.plusDays(7));
			}
		});
	}

	/** An event of a single day without an end is displayed on this day. */
	public void testWithoutEnd() {
		DistinctTimeZones.forEachUser(() -> {
			event(system(DAY), null, true);
			assertEquals(user(DAY), displayed(DAY, DAY.plusDays(1)).getStart());
			assertDisplayed(0, DAY.minusDays(1), DAY);
			assertDisplayed(0, DAY.plusDays(1), DAY.plusDays(2));

			CalendarEvent event = displayed(DAY, DAY.plusDays(1));
			Date newStart = user(DAY.plusDays(2));
			calendar().moveEvent(event, newStart, new Date(newStart.getTime() + 60 * 60 * 1000));
			assertWritten(system(DAY.plusDays(2)), system(DAY.plusDays(3)));
		});
	}

	/** An event given by days is moved to days. */
	public void testMoveDays() {
		DistinctTimeZones.forEachUser(() -> {
			event(system(DAY), system(DAY.plusDays(2)), true);
			CalendarEvent event = displayed(DAY, DAY.plusDays(1));

			calendar().moveEvent(event, user(DAY.plusDays(3)), user(DAY.plusDays(5)));
			assertWritten(system(DAY.plusDays(3)), system(DAY.plusDays(5)));

			calendar().resizeEvent(event, user(DAY.plusDays(4)));
			assertWritten(null, system(DAY.plusDays(4)));
		});
	}

	/** One of both values being a day is enough for the event to be given by days. */
	public void testMoveWithOneDay() {
		DistinctTimeZones.forEachUser(() -> {
			event(system(DAY), system(DAY.atTime(23, 59, 59)), true);
			CalendarEvent event = displayed(DAY, DAY.plusDays(1));
			calendar().moveEvent(event, user(DAY.plusDays(3)), user(DAY.plusDays(3).atTime(23, 59, 59)));
			assertWritten(system(DAY.plusDays(3)), system(DAY.plusDays(4)));
		});
	}

	/** A slot of whole days creates an event given by days, any other slot one given by times. */
	public void testCreate() {
		DistinctTimeZones.forEachUser(() -> {
			event(null, null, true);
			calendar().createEvent(user(DAY), user(DAY.plusDays(1)), true, "Holiday");
			assertWritten(system(DAY), system(DAY.plusDays(1)));

			calendar().createEvent(user(DAY), user(DAY.atTime(1, 0)), false, "Meeting");
			assertWritten(user(DAY), user(DAY.atTime(1, 0)));
		});
	}

	/** An all-day event given by midnight of the user keeps its times, displayed and moved. */
	public void testMidnightOfTheUser() {
		DistinctTimeZones.forEachUser(() -> {
			event(user(DAY), user(DAY.plusDays(1)), true);
			assertUnchanged();
		});
	}

	/** An event that is not all-day keeps its times, also if one is midnight in the system time zone. */
	public void testTimes() {
		DistinctTimeZones.forEachUser(() -> {
			event(system(DAY), system(DAY.atTime(1, 0)), false);
			assertUnchanged();
		});
	}

	private void assertUnchanged() {
		CalendarEvent event = displayed(DAY.minusDays(1), DAY.plusDays(2));
		assertEquals(_start, event.getStart());
		assertEquals(_end, event.getEnd());

		Date start = user(DAY.plusDays(3));
		Date end = user(DAY.plusDays(4));
		calendar().moveEvent(event, start, end);
		assertWritten(start, end);
		calendar().resizeEvent(event, end);
		assertWritten(null, end);
	}

	private void assertWritten(Date start, Date end) {
		assertEquals(start, _writtenStart);
		assertEquals(end, _writtenEnd);
		_writtenStart = null;
		_writtenEnd = null;
	}

	private void assertDisplayed(int expected, LocalDate from, LocalDate to) {
		assertEquals(expected, calendar().getEvents(user(from), user(to)).size());
	}

	/** The event in the interval the calendar displays from the start of one day to that of another. */
	private CalendarEvent displayed(LocalDate from, LocalDate to) {
		Collection<? extends CalendarEvent> events = calendar().getEvents(user(from), user(to));
		assertEquals(1, events.size());
		return events.iterator().next();
	}

	private void event(Date start, Date end, boolean allDay) {
		_start = start;
		_end = end;
		_allDay = allDay;
	}

	private ExpressionCalendarModel calendar() {
		EventExprs exprs = new EventExprs((inputs, item) -> _start, (inputs, item) -> _end,
			(inputs, item) -> Boolean.valueOf(_allDay), null, null, null, null, null, null);
		return new ExpressionCalendarModel(List.of(), List.of(), List.of(_first), exprs,
			(inputs, entry, start, end) -> written(start, end),
			(inputs, entry, end) -> written(null, end),
			(inputs, start, end, allDay, title) -> written(start, end));
	}

	private Object written(Date start, Date end) {
		_writtenStart = start;
		_writtenEnd = end;
		return null;
	}

	private static Date system(LocalDate day) {
		return system(day.atStartOfDay());
	}

	private static Date system(LocalDateTime time) {
		return DistinctTimeZones.inSystemZone(time);
	}

	private static Date user(LocalDate day) {
		return user(day.atStartOfDay());
	}

	private static Date user(LocalDateTime time) {
		return DistinctTimeZones.inUserZone(time);
	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestCalendarAllDay.class);
	}

}
