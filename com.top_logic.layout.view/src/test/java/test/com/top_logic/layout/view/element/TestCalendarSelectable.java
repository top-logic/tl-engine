/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import junit.framework.Test;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.control.calendar.CalendarViewControl;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.CalendarElement;

/**
 * Tests the selection of a {@code <calendar>} and the condition which of its events can be selected
 * ({@link CalendarElement.Config#getSelectable()}).
 */
public class TestCalendarSelectable extends AbstractSelectableTest {

	private static final String BOUND = "selection=\"selected\"";

	/** Name of the input holding the time of all events. */
	private static final String DAY = "day";

	/** Name of the input holding the object the calendar creates. */
	private static final String CREATED = "created";

	/** The steps of the project, of which the one on the input channel and closed ones are locked. */
	private static final String VIEW = """
		<view>
			<calendar entry-as="step" inputs="locked, project, day, created"
				objects="$project.get(`PROJECT#STEPS`)" on-create="$created" on-move="null" %s>
				<event start="$day" title="$step.get(`STEP#NAME`)"/>
				<selectable><![CDATA[$step != $locked && $step.get(`STEP#NAME`) != "closed"]]></selectable>
			</calendar>
		</view>
		""".replace("PROJECT", qualified(PROJECT)).replace("STEPS", STEPS).replace("STEP", qualified(STEP))
		.replace("NAME", NAME);

	private DefaultViewChannel _day;

	private DefaultViewChannel _created;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_day = register(DAY);
		_day.set(noon());
		_created = register(CREATED);
	}

	/** Noon of the current day, so that an event of one hour does not reach into the next day. */
	private static Date noon() {
		Calendar calendar = Calendar.getInstance();
		calendar.set(Calendar.HOUR_OF_DAY, 12);
		return calendar.getTime();
	}

	@Override
	protected void tearDown() throws Exception {
		_day = null;
		_created = null;
		super.tearDown();
	}

	/** A click on a locked event leaves the selection as it is, with and without a channel. */
	public void testLockedEvent() throws Exception {
		_locked.set(_second);
		for (String channel : List.of(BOUND, "")) {
			CalendarViewControl calendar = calendar(channel);
			assertEquals(Set.of("second"), titles(calendar, CalendarViewControl.EVENT_LOCKED));
			assertEquals("Moving is not a matter of the selection.", Set.of("first", "second"),
				titles(calendar, CalendarViewControl.EVENT_MOVABLE));
			select(calendar, "second");
			assertNull(calendar.getSelectedBusinessObject());
			select(calendar, "first");
			select(calendar, "second");
			assertEquals(Set.of("first"), titles(calendar, CalendarViewControl.EVENT_SELECTED));
			assertEquals(channel.isEmpty() ? null : _first, _selected.get());
			dispose(calendar);
			_selected.set(null);
		}
	}

	/** A locked object leaves the channel; one the calendar has no event for stays. */
	public void testChannelReduced() throws Exception {
		_locked.set(_first);
		_selected.set(_first);
		CalendarViewControl calendar = calendar(BOUND);
		assertNull("The value the calendar starts with.", _selected.get());

		_selected.set(_second);
		assertEquals(Set.of("second"), titles(calendar, CalendarViewControl.EVENT_SELECTED));
		_selected.set(_first);
		assertNull("A value written later.", _selected.get());
		assertEquals(Set.of(), titles(calendar, CalendarViewControl.EVENT_SELECTED));

		_selected.set(FOREIGN);
		renameStep(_second, "open");
		assertEquals(FOREIGN, _selected.get());
		Set<Object> several = Set.of(_second, FOREIGN);
		_selected.set(several);
		assertEquals("Not a selection of a calendar.", several, _selected.get());
		assertEquals(Set.of(), titles(calendar, CalendarViewControl.EVENT_SELECTED));
	}

	/** An input locks and unlocks events; no other event is selected instead. */
	public void testInputChange() throws Exception {
		for (String channel : List.of(BOUND, "")) {
			_locked.set(null);
			CalendarViewControl calendar = calendar(channel);
			select(calendar, "first");
			_locked.set(_second);
			assertEquals("Another event is locked.", _first, calendar.getSelectedBusinessObject());

			_locked.set(_first);
			assertNull(calendar.getSelectedBusinessObject());
			assertNull(_selected.get());
			assertEquals(Set.of(), titles(calendar, CalendarViewControl.EVENT_SELECTED));
			assertEquals(Set.of("first"), titles(calendar, CalendarViewControl.EVENT_LOCKED));

			select(calendar, "second");
			assertEquals("The event is unlocked.", _second, calendar.getSelectedBusinessObject());
			dispose(calendar);
			_selected.set(null);
		}
	}

	/**
	 * An input written between building and displaying the calendar locks and moves the events of the
	 * same objects.
	 */
	public void testInputChangedBeforeDisplay() throws Exception {
		CalendarViewControl calendar = (CalendarViewControl) createdControl(VIEW.formatted(BOUND));
		select(calendar, "first");
		_locked.set(_first);
		calendar.attach();
		assertNull(_selected.get());
		assertEquals(Set.of("first"), titles(calendar, CalendarViewControl.EVENT_LOCKED));
		dispose(calendar);

		calendar = (CalendarViewControl) createdControl(VIEW.formatted(BOUND));
		assertEquals(2, events(calendar).size());
		_day.set(new Date(0));
		calendar.attach();
		assertEquals("The events are not in the displayed interval.", List.of(), events(calendar));
	}

	/** A change of the object locks its event. */
	public void testDataChange() throws Exception {
		CalendarViewControl calendar = calendar(BOUND);
		select(calendar, "first");
		renameStep(_second, "closed");
		assertEquals(_first, _selected.get());
		renameStep(_first, "closed");
		assertNull(_selected.get());
	}

	/** A created object is selected, unless its event is locked. */
	public void testCreate() throws Exception {
		CalendarViewControl calendar = calendar(BOUND);
		_created.set(_second);
		create(calendar);
		assertEquals(_second, _selected.get());

		_selected.set(_first);
		_locked.set(_second);
		create(calendar);
		assertEquals(_first, _selected.get());
	}

	/** An event keeps the selection while another interval is displayed. */
	public void testNavigation() throws Exception {
		CalendarViewControl calendar = calendar(BOUND);
		select(calendar, "first");
		navigate(calendar, CalendarViewControl.DIR_NEXT);
		assertEquals(List.of(), events(calendar));
		assertEquals(_first, _selected.get());
		navigate(calendar, CalendarViewControl.DIR_PREV);
		assertEquals(Set.of("first"), titles(calendar, CalendarViewControl.EVENT_SELECTED));
	}

	/** A selection the channel refuses is not kept by the calendar. */
	public void testVeto() throws Exception {
		CalendarViewControl calendar = calendar("");
		select(calendar, "first");
		calendar.setSelectionListener(selected -> {
			throw new IllegalStateException("Refused.");
		});
		try {
			select(calendar, "second");
		} catch (IllegalStateException ex) {
			assertEquals("Refused.", ex.getMessage());
		}
		assertEquals(_first, calendar.getSelectedBusinessObject());
	}

	private CalendarViewControl calendar(String attributes) throws Exception {
		return (CalendarViewControl) attachedControl(VIEW.formatted(attributes));
	}

	private static void select(CalendarViewControl calendar, String title) throws Exception {
		Object id = events(calendar).stream()
			.filter(event -> title.equals(event.get(CalendarViewControl.EVENT_TITLE)))
			.findFirst().orElseThrow().get(CalendarViewControl.EVENT_ID);
		calendar.executeClientCommand(CalendarViewControl.CMD_SELECT_EVENT,
			Map.of(CalendarViewControl.ARG_EVENT_ID, id));
	}

	private static void create(CalendarViewControl calendar) throws Exception {
		LocalDateTime noon = LocalDate.now().atTime(12, 0);
		calendar.executeClientCommand(CalendarViewControl.CMD_CREATE_SLOT,
			Map.of(CalendarViewControl.ARG_START, noon.toString(),
				CalendarViewControl.ARG_END, noon.plusHours(1).toString()));
	}

	private static void navigate(CalendarViewControl calendar, String direction) throws Exception {
		calendar.executeClientCommand(CalendarViewControl.CMD_NAVIGATE,
			Map.of(CalendarViewControl.ARG_DIRECTION, direction));
	}

	/** The titles of the events with the given flag. */
	private static Set<Object> titles(CalendarViewControl calendar, String flag) throws Exception {
		return events(calendar).stream().filter(event -> Boolean.TRUE.equals(event.get(flag)))
			.map(event -> (Object) event.get(CalendarViewControl.EVENT_TITLE))
			.collect(Collectors.toSet());
	}

	@SuppressWarnings("unchecked")
	private static List<Map<?, ?>> events(CalendarViewControl calendar) throws Exception {
		return (List<Map<?, ?>>) ((Map<?, ?>) JSON.fromString(calendar.stateAsJSON())).get(CalendarViewControl.EVENTS);
	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestCalendarSelectable.class);
	}

}
