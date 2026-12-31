/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.calendar;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.calendar.CalendarViewControl.Granularity;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link CalendarViewControl} exchanges local times in the time zone of the user with
 * its client, also on the days on which the clocks change.
 */
public class TestCalendarTimeZone extends TestCase {

	/** Summer time from 2026-03-29T01:00Z to 2026-10-25T01:00Z. */
	private static final TimeZone BERLIN = TimeZone.getTimeZone("Europe/Berlin");

	/** Summer time from 2026-03-08T05:00Z (skipping midnight) to 2026-11-01T05:00Z. */
	private static final TimeZone HAVANA = TimeZone.getTimeZone("America/Havana");

	private DefaultCalendarModel _model = new DefaultCalendarModel();

	private List<Date> _range;

	private CalendarViewControl _calendar;

	/** Days and times are written as they are read in the time zone of the user. */
	public void testDisplay() {
		event("2026-06-10T22:30:00Z", "2026-06-11T00:00:00Z");
		show(BERLIN, "2026-06-10T22:30:00Z", Granularity.DAY);

		assertRange("2026-06-11", "2026-06-12", "2026-06-10T22:00:00Z", "2026-06-11T22:00:00Z");
		assertDisplayed("2026-06-11T00:30", "2026-06-11T02:00");
	}

	/** The displayed interval starts and ends with a day, whatever the clocks do in it. */
	public void testRange() {
		show(BERLIN, "2026-03-29T10:00:00Z", Granularity.DAY);
		assertRange("2026-03-29", "2026-03-30", "2026-03-28T23:00:00Z", "2026-03-29T22:00:00Z");

		show(BERLIN, "2026-10-25T10:00:00Z", Granularity.WEEK);
		_calendar.executeCommand(CalendarViewControl.CMD_NAVIGATE,
			Map.of(CalendarViewControl.ARG_DIRECTION, CalendarViewControl.DIR_NEXT));
		assertEquals("2026-11-01", state().get(CalendarViewControl.ANCHOR));

		show(HAVANA, "2026-03-08T12:00:00Z", Granularity.DAY);
		assertRange("2026-03-08", "2026-03-09", "2026-03-08T05:00:00Z", "2026-03-09T04:00:00Z");
		_calendar.executeCommand(CalendarViewControl.CMD_GOTO, Map.of(CalendarViewControl.ARG_DATE, "2026-03-07"));
		assertRange("2026-03-07", "2026-03-08", "2026-03-07T05:00:00Z", "2026-03-08T05:00:00Z");

		// The week from Monday to the Sunday that has no midnight.
		show(HAVANA, "2026-03-08T12:00:00Z", Granularity.WEEK);
		assertRange("2026-03-02", "2026-03-09", "2026-03-02T05:00:00Z", "2026-03-09T04:00:00Z");
	}

	/** An event moved over a clock change keeps its time of day. */
	public void testMoveOverClockChange() {
		CalendarEvent event = event("2026-03-27T13:30:00Z", "2026-03-27T15:00:00Z");
		show(BERLIN, "2026-03-27T13:30:00Z", Granularity.MONTH);
		assertDisplayed("2026-03-27T14:30", "2026-03-27T16:00");

		move("2026-03-29T14:30:00", "2026-03-29T16:00:00");
		assertEvent(event, "2026-03-29T12:30:00Z", "2026-03-29T14:00:00Z");
		assertDisplayed("2026-03-29T14:30", "2026-03-29T16:00");
	}

	/** An event moved to an hour that is skipped lies after it, and keeps its duration. */
	public void testSkippedHour() {
		CalendarEvent event = event("2026-03-29T08:00:00Z", "2026-03-29T08:30:00Z");
		show(BERLIN, "2026-03-29T08:00:00Z", Granularity.DAY);

		move("2026-03-29T02:15:00", "2026-03-29T02:45:00");
		assertEvent(event, "2026-03-29T01:15:00Z", "2026-03-29T01:45:00Z");

		// The end is read as 03:15, too.
		move("2026-03-29T02:45:00", "2026-03-29T03:15:00");
		assertEvent(event, "2026-03-29T01:45:00Z", "2026-03-29T02:15:00Z");

		create("2026-03-29T01:30:00", "2026-03-29T02:30:00", false);
		assertEvent(last(), "2026-03-29T00:30:00Z", "2026-03-29T01:30:00Z");
	}

	/** In an hour that exists twice, an event stays in the one it is in. */
	public void testDoubledHour() {
		CalendarEvent first = event("2026-10-25T00:15:00Z", "2026-10-25T00:30:00Z");
		show(BERLIN, "2026-10-25T10:00:00Z", Granularity.DAY);
		assertDisplayed("2026-10-25T02:15", "2026-10-25T02:30");
		resize("2026-10-25T02:45:00");
		assertEvent(first, "2026-10-25T00:15:00Z", "2026-10-25T00:45:00Z");
		_model.removeEvent(first);

		CalendarEvent second = event("2026-10-25T01:15:00Z", "2026-10-25T01:30:00Z");
		assertDisplayed("2026-10-25T02:15", "2026-10-25T02:30");
		resize("2026-10-25T02:45:00");
		assertEvent(second, "2026-10-25T01:15:00Z", "2026-10-25T01:45:00Z");
		move("2026-10-25T02:00:00", "2026-10-25T02:30:00");
		assertEvent(second, "2026-10-25T01:00:00Z", "2026-10-25T01:30:00Z");
		_model.removeEvent(second);

		// From the first 02:45 to the second 02:15: the local end is before the local start.
		CalendarEvent over = event("2026-10-25T00:45:00Z", "2026-10-25T01:15:00Z");
		assertDisplayed("2026-10-25T02:45", "2026-10-25T02:15");
		move("2026-10-24T02:45:00", "2026-10-24T02:15:00");
		assertEvent(over, "2026-10-24T00:45:00Z", "2026-10-24T01:15:00Z");
	}

	/** An all-day event consists of whole days, also of one without a midnight. */
	public void testAllDay() {
		CalendarEvent event = allDay("2026-03-08T05:00:00Z", "2026-03-09T04:00:00Z");
		show(HAVANA, "2026-03-08T12:00:00Z", Granularity.MONTH);
		assertDisplayed("2026-03-08T00:00", "2026-03-09T00:00");

		move("2026-03-07T00:00:00", "2026-03-08T00:00:00");
		assertEvent(event, "2026-03-07T05:00:00Z", "2026-03-08T05:00:00Z");
		assertDisplayed("2026-03-07T00:00", "2026-03-08T00:00");

		resize("2026-03-09T00:00:00");
		assertEvent(event, "2026-03-07T05:00:00Z", "2026-03-09T04:00:00Z");

		create("2026-03-08T00:00:00", "2026-03-09T00:00:00", true);
		assertEvent(last(), "2026-03-08T05:00:00Z", "2026-03-09T04:00:00Z");
	}

	/** The client learns the offset now and the next changes. */
	public void testOffsets() {
		long hour = 3600000L;
		List<Map<String, Object>> offsets =
			CalendarViewControl.utcOffsets(BERLIN, Instant.parse("2026-01-01T00:00:00Z"));
		assertEquals(Map.of(CalendarViewControl.OFFSET, hour), offsets.get(0));
		assertEquals(Map.of(CalendarViewControl.OFFSET, 2 * hour,
			CalendarViewControl.OFFSET_FROM, Instant.parse("2026-03-29T01:00:00Z").toEpochMilli()), offsets.get(1));
		assertEquals(Map.of(CalendarViewControl.OFFSET, hour,
			CalendarViewControl.OFFSET_FROM, Instant.parse("2026-10-25T01:00:00Z").toEpochMilli()), offsets.get(2));

		assertEquals(List.of(Map.of(CalendarViewControl.OFFSET, 5 * hour + hour / 2)),
			CalendarViewControl.utcOffsets(TimeZone.getTimeZone("Asia/Kolkata"), Instant.now()));

		show(BERLIN, "2026-01-01T00:00:00Z", Granularity.DAY);
		assertNotNull(state().get(CalendarViewControl.UTC_OFFSETS));
	}

	private CalendarEvent event(String start, String end) {
		return _model.addEvent(new DefaultCalendarEvent("Event", date(start), date(end)));
	}

	private CalendarEvent allDay(String start, String end) {
		return _model.addEvent(new DefaultCalendarEvent("Event", date(start), date(end)).setAllDay(true));
	}

	/** Displays the calendar for a user in the given time zone whose week starts on Monday. */
	private void show(TimeZone zone, String anchor, Granularity granularity) {
		_calendar = ThreadContext.inSystemContext(TestCalendarTimeZone.class, () -> {
			ThreadContext.getThreadContext().setCurrentTimeZone(zone);
			ThreadContext.getThreadContext().setCurrentLocale(Locale.GERMANY);
			return new CalendarViewControl(
				new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), _model);
		});
		_calendar.setAnchor(date(anchor)).setGranularity(granularity);
		_calendar.setRangeListener((from, to) -> _range = List.of(from, to));
	}

	private void move(String start, String end) {
		_calendar.executeCommand(CalendarViewControl.CMD_MOVE_EVENT, Map.of(
			CalendarViewControl.ARG_EVENT_ID, displayedEvent().get(CalendarViewControl.EVENT_ID),
			CalendarViewControl.ARG_START, start, CalendarViewControl.ARG_END, end));
	}

	private void resize(String end) {
		_calendar.executeCommand(CalendarViewControl.CMD_RESIZE_EVENT, Map.of(
			CalendarViewControl.ARG_EVENT_ID, displayedEvent().get(CalendarViewControl.EVENT_ID),
			CalendarViewControl.ARG_END, end));
	}

	private void create(String start, String end, boolean allDay) {
		_calendar.executeCommand(CalendarViewControl.CMD_CREATE_SLOT, Map.of(
			CalendarViewControl.ARG_START, start, CalendarViewControl.ARG_END, end,
			CalendarViewControl.ARG_ALL_DAY, allDay, CalendarViewControl.ARG_TITLE, "New"));
	}

	/** The event created last. */
	private CalendarEvent last() {
		List<CalendarEvent> events = new ArrayList<>(_model.getEvents(new Date(0), new Date(Long.MAX_VALUE)));
		return events.get(events.size() - 1);
	}

	private void assertRange(String startDay, String endDay, String start, String end) {
		assertEquals(startDay, state().get(CalendarViewControl.RANGE_START));
		assertEquals(endDay, state().get(CalendarViewControl.RANGE_END));
		assertEquals(List.of(date(start), date(end)), _range);
	}

	/** Checks the local times of the first displayed event. */
	private void assertDisplayed(String start, String end) {
		assertEquals(start, displayedEvent().get(CalendarViewControl.EVENT_START));
		assertEquals(end, displayedEvent().get(CalendarViewControl.EVENT_END));
	}

	private static void assertEvent(CalendarEvent event, String start, String end) {
		assertEquals(date(start), event.getStart());
		assertEquals(date(end), event.getEnd());
	}

	private Map<?, ?> displayedEvent() {
		return (Map<?, ?>) ((List<?>) state().get(CalendarViewControl.EVENTS)).get(0);
	}

	private Map<?, ?> state() {
		try {
			return (Map<?, ?>) JSON.fromString(_calendar.stateAsJSON());
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	private static Date date(String instant) {
		return Date.from(Instant.parse(instant));
	}

	/** Suite requiring the resources for the title of the period. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestCalendarTimeZone.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
