/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.calendar;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.Days;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.calendar.CalendarViewControl.Granularity;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link CalendarViewControl} goes on displaying the period it has published if its
 * {@link CalendarViewControl.RangeListener} refuses another one.
 */
public class TestCalendarRangeRefusal extends TestCase {

	/** The period the listener accepted last. */
	private List<Date> _range;

	/** What the listener refuses a period with, {@code null} to accept it. */
	private RuntimeException _refusal;

	private CalendarViewControl _calendar;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_calendar = new CalendarViewControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")),
			new DefaultCalendarModel());
		_calendar.setRangeListener((from, to) -> {
			if (_refusal != null && !List.of(from, to).equals(_range)) {
				throw _refusal;
			}
			_range = List.of(from, to);
		});
	}

	/**
	 * Every gesture changing the period is taken back when it is refused for good, and works once it
	 * is accepted.
	 */
	public void testRefusedPeriodIsNotDisplayed() {
		assertRefusable(CalendarViewControl.CMD_NAVIGATE,
			Map.of(CalendarViewControl.ARG_DIRECTION, CalendarViewControl.DIR_NEXT));
		assertRefusable(CalendarViewControl.CMD_SWITCH_GRANULARITY,
			Map.of(CalendarViewControl.ARG_GRANULARITY, Granularity.MONTH.name()));
		assertRefusable(CalendarViewControl.CMD_GOTO,
			Map.of(CalendarViewControl.ARG_DATE, "1970-01-01", CalendarViewControl.ARG_GRANULARITY,
				Granularity.DAY.name()));
	}

	private void assertRefusable(String command, Map<String, Object> arguments) {
		List<Object> before = displayed();
		_refusal = new IllegalStateException("Refused.");
		for (int n = 0; n < 2; n++) {
			try {
				_calendar.executeCommand(command, arguments);
				fail("The refusal is passed on, also for the same gesture again.");
			} catch (IllegalStateException ex) {
				assertSame(_refusal, ex);
			}
			assertEquals(before, displayed());
			assertPublished();
		}

		_refusal = null;
		_calendar.executeCommand(command, arguments);
		assertFalse(before.equals(displayed()));
		assertPublished();
	}

	/**
	 * A period refused because of unsaved changes is displayed as a whole by the retry.
	 */
	public void testRetryDisplaysThePeriod() {
		List<Object> before = displayed();
		List<Runnable> retries = new ArrayList<>();
		_refusal = new ChannelVetoException(List.of(), () -> fail("The change is retried as a whole.")) {
			@Override
			public ChannelVetoException withContinuation(Runnable continuation) {
				retries.add(continuation);
				return super.withContinuation(continuation);
			}
		};
		_calendar.executeCommand(CalendarViewControl.CMD_SWITCH_GRANULARITY,
			Map.of(CalendarViewControl.ARG_GRANULARITY, Granularity.YEAR.name()));
		assertEquals(before, displayed());

		_refusal = null;
		assertEquals(1, retries.size());
		retries.get(0).run();
		assertEquals(Granularity.YEAR.name(), displayed().get(0));
		assertPublished();
	}

	private void assertPublished() {
		assertEquals("What is displayed is what is published.",
			_range.stream().map(TestCalendarRangeRefusal::day).toList(),
			displayed().subList(1, 3));
	}

	/** The day starting at the given point in time, as it is displayed. */
	private static String day(Date start) {
		return Days.toLocalDateTime(start, ThreadContext.getTimeZone()).toLocalDate().toString();
	}

	private List<Object> displayed() {
		Map<String, Object> state = _calendar.scriptingScalarState();
		return List.of(state.get(CalendarViewControl.GRANULARITY), state.get(CalendarViewControl.RANGE_START),
			state.get(CalendarViewControl.RANGE_END), state.get(CalendarViewControl.ANCHOR));
	}

	/** Suite requiring the resources for the title of the period. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestCalendarRangeRefusal.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
