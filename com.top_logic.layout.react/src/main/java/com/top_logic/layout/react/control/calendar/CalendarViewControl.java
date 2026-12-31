/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.calendar;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Predicate;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.time.Days;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;

/**
 * React control rendering a {@link CalendarModel} as an Outlook-style calendar.
 *
 * <p>
 * The control keeps a {@link Granularity} (day, work week, week, month or year) and an anchor date
 * that together determine the displayed interval. It queries the {@link CalendarModel} for the
 * events overlapping that interval, pushes them to the client together with the layout parameters,
 * and translates the pointer gestures reported by the client (navigation, selection, drag-move,
 * resize, slot creation) back into {@link CalendarModel} calls.
 * </p>
 *
 * <p>
 * Everything is displayed and edited in the time zone of the user's account, whatever the time zone
 * of the browser is. The client therefore receives and sends no points in time: a day is exchanged
 * in the ISO form of a {@link LocalDate}, a time in the one of a {@link LocalDateTime}, both read in
 * the time zone of the account.
 * </p>
 *
 * @see CalendarModel
 * @see CalendarEvent
 */
public class CalendarViewControl extends ReactControl {

	/**
	 * The zoom level of a {@link CalendarViewControl}, selecting which interval is displayed and how
	 * navigation steps.
	 */
	public enum Granularity {
		/** A single day. */
		DAY,

		/** The working days of the week containing the anchor. */
		WORK_WEEK,

		/** The seven days of the week containing the anchor. */
		WEEK,

		/** The six-week grid covering the month containing the anchor. */
		MONTH,

		/** The twelve months of the year containing the anchor. */
		YEAR;
	}

	/** Value of {@link #ARG_DIRECTION}: to the interval before the displayed one. */
	public static final String DIR_PREV = "PREV";

	/** Value of {@link #ARG_DIRECTION}: to the interval after the displayed one. */
	public static final String DIR_NEXT = "NEXT";

	private static final String DIR_TODAY = "TODAY";

	// State keys (control -> client).
	static final String GRANULARITY = "granularity";

	private static final String TITLE = "title";

	/** State key holding the first displayed day. */
	static final String RANGE_START = "rangeStart";

	/** State key holding the day after the last displayed one. */
	static final String RANGE_END = "rangeEnd";

	/** State key holding the day whose period is displayed. */
	static final String ANCHOR = "anchor";

	/**
	 * State key holding the offsets from UTC in the time zone of the account, by which the client
	 * reads the current time: the offset now, followed by the next changes, each with
	 * {@link #OFFSET_FROM}.
	 */
	static final String UTC_OFFSETS = "utcOffsets";

	/** Key of an entry of {@link #UTC_OFFSETS}: the offset in milliseconds, positive east of UTC. */
	static final String OFFSET = "offset";

	/**
	 * Key of an entry of {@link #UTC_OFFSETS}: the point in time from which on it applies, in
	 * milliseconds. Absent for the offset now.
	 */
	static final String OFFSET_FROM = "from";

	/** The number of changes in {@link #UTC_OFFSETS}: enough for a page staying open for more than a year. */
	private static final int OFFSET_CHANGES = 4;

	private static final String FIRST_DAY_OF_WEEK = "firstDayOfWeek";

	private static final String DAY_START_HOUR = "dayStartHour";

	private static final String DAY_END_HOUR = "dayEndHour";

	private static final String NON_WORKING_DAYS = "nonWorkingDays";

	private static final String LOCALE = "locale";

	/** State key holding the events of the displayed interval. */
	public static final String EVENTS = "events";

	private static final String EDITABLE = "editable";

	// Event field keys (part of the EVENTS state).
	/** Key of an entry of {@link #EVENTS}: the ID the client names the event by. */
	public static final String EVENT_ID = "id";

	/** Key of an entry of {@link #EVENTS}: the local time at which the event starts. */
	static final String EVENT_START = "start";

	/** Key of an entry of {@link #EVENTS}: the local time at which the event ends. */
	static final String EVENT_END = "end";

	private static final String EVENT_ALL_DAY = "allDay";

	/** Key of an entry of {@link #EVENTS}: the title of the event. */
	public static final String EVENT_TITLE = "title";

	private static final String EVENT_TOOLTIP = "tooltip";

	private static final String EVENT_CATEGORY = "category";

	private static final String EVENT_COLOR = "color";

	/**
	 * Key of an entry of {@link #EVENTS}: <code>true</code> for an event that is
	 * {@link #isLocked(Object) locked}, absent for any other.
	 */
	public static final String EVENT_LOCKED = "locked";

	/** Key of an entry of {@link #EVENTS}: whether the user can move the event. */
	public static final String EVENT_MOVABLE = "movable";

	private static final String EVENT_RESIZABLE = "resizable";

	/** Key of an entry of {@link #EVENTS}: whether the event is the selected one. */
	public static final String EVENT_SELECTED = "selected";

	// Command names (client -> control).
	/** The command displaying another interval, see {@link #ARG_DIRECTION}. */
	public static final String CMD_NAVIGATE = "navigate";

	static final String CMD_GOTO = "goto";

	static final String CMD_SWITCH_GRANULARITY = "switchGranularity";

	/** The command selecting the event {@link #ARG_EVENT_ID}. */
	public static final String CMD_SELECT_EVENT = "selectEvent";

	static final String CMD_MOVE_EVENT = "moveEvent";

	static final String CMD_RESIZE_EVENT = "resizeEvent";

	/** The command creating an event from {@link #ARG_START} to {@link #ARG_END}. */
	public static final String CMD_CREATE_SLOT = "createSlot";

	// Command argument keys.
	/** Argument of {@link #CMD_NAVIGATE}: where to. */
	public static final String ARG_DIRECTION = "direction";

	/** Argument of {@link #CMD_GOTO}: the day to display. */
	static final String ARG_DATE = "date";

	static final String ARG_GRANULARITY = "granularity";

	/** Argument of a command on an event: its {@link #EVENT_ID}. */
	public static final String ARG_EVENT_ID = "eventId";

	/** Argument of a command placing an event: its start as local time. */
	public static final String ARG_START = "start";

	/** Argument of a command placing an event: its end as local time. */
	public static final String ARG_END = "end";

	static final String ARG_ALL_DAY = "allDay";

	static final String ARG_TITLE = "title";

	private final CalendarModel _model;

	private final CalendarModelListener _modelListener = source -> rebuild();

	private final TimeZone _timeZone;

	private final Locale _locale;

	private Granularity _granularity = Granularity.WEEK;

	private LocalDate _anchor;

	private int _dayStartHour = 8;

	private int _dayEndHour = 18;

	private List<Integer> _nonWorkingDays = new ArrayList<>(List.of(Integer.valueOf(0), Integer.valueOf(6)));

	private boolean _editable = true;

	private Object _selectedKey;

	/** @see #setSelectable(Predicate) */
	private Predicate<Object> _selectable;

	private final Map<String, CalendarEvent> _eventsById = new LinkedHashMap<>();

	private SelectionListener _selectionListener;

	private RangeListener _rangeListener;

	private LocalDate _rangeFrom;

	private LocalDate _rangeTo;

	private LocalDate _publishedFrom;

	private LocalDate _publishedTo;

	/**
	 * Notified when the selected event changes, e.g. to write the selection onto a channel.
	 */
	public interface SelectionListener {
		/**
		 * Announces that the selected event changed.
		 *
		 * @param businessObject
		 *        The {@link CalendarEvent#getBusinessObject() business object} of the newly selected
		 *        event, or <code>null</code> if the selection was cleared.
		 */
		void selectionChanged(Object businessObject);
	}

	/**
	 * Notified when the displayed time interval changes, e.g. to publish it onto output channels so a
	 * supplier can load only the events of the visible window.
	 */
	public interface RangeListener {
		/**
		 * Announces the currently displayed half-open interval <code>[from, to)</code>.
		 *
		 * @param from
		 *        The inclusive start of the displayed interval.
		 * @param to
		 *        The exclusive end of the displayed interval.
		 * @throws RuntimeException
		 *         To refuse a change the user has made; the calendar then displays the former interval
		 *         again.
		 */
		void rangeChanged(Date from, Date to);
	}

	/**
	 * Creates a {@link CalendarViewControl} rendering the given model in the current session's locale
	 * and time zone.
	 *
	 * @param context
	 *        The React context.
	 * @param model
	 *        The event source and edit sink.
	 */
	public CalendarViewControl(ReactContext context, CalendarModel model) {
		super(context, null, "TLCalendar");
		_model = model;
		_timeZone = ThreadContext.getTimeZone();
		_locale = ThreadContext.getLocale();
		_anchor = today();
		_model.addCalendarModelListener(_modelListener);
		buildState();
	}

	/**
	 * The initially displayed {@link Granularity}.
	 *
	 * @param granularity
	 *        The granularity to show.
	 * @return This control, for chaining.
	 */
	public CalendarViewControl setGranularity(Granularity granularity) {
		_granularity = granularity;
		rebuild();
		return this;
	}

	/**
	 * The date whose period is initially displayed.
	 *
	 * @param anchor
	 *        A date within the interval to show.
	 * @return This control, for chaining.
	 */
	public CalendarViewControl setAnchor(Date anchor) {
		_anchor = localDate(anchor);
		rebuild();
		return this;
	}

	/**
	 * Sets the working-hours band highlighted in the time grid.
	 *
	 * @param startHour
	 *        The first working hour (0..24).
	 * @param endHour
	 *        The hour after the last working hour (0..24).
	 * @return This control, for chaining.
	 */
	public CalendarViewControl setWorkingHours(int startHour, int endHour) {
		_dayStartHour = startHour;
		_dayEndHour = endHour;
		rebuild();
		return this;
	}

	/**
	 * Sets the weekdays shaded as non-working, as JavaScript weekday numbers (0 = Sunday .. 6 =
	 * Saturday).
	 *
	 * @param weekdays
	 *        The non-working weekdays.
	 * @return This control, for chaining.
	 */
	public CalendarViewControl setNonWorkingDays(List<Integer> weekdays) {
		_nonWorkingDays = new ArrayList<>(weekdays);
		rebuild();
		return this;
	}

	/**
	 * Whether the user may edit events by dragging.
	 *
	 * @param editable
	 *        Whether editing is allowed.
	 * @return This control, for chaining.
	 */
	public CalendarViewControl setEditable(boolean editable) {
		_editable = editable;
		rebuild();
		return this;
	}

	/**
	 * Registers the listener notified when the selected event changes.
	 *
	 * @param listener
	 *        The listener, or <code>null</code> to remove.
	 */
	public void setSelectionListener(SelectionListener listener) {
		_selectionListener = listener;
	}

	/**
	 * Registers the listener notified when the displayed interval changes, and immediately publishes
	 * the current interval to it.
	 *
	 * @param listener
	 *        The listener, or <code>null</code> to remove.
	 */
	public void setRangeListener(RangeListener listener) {
		_rangeListener = listener;
		publishRange(true);
	}

	private void publishRange(boolean force) {
		if (_rangeListener == null) {
			return;
		}
		if (!force && _rangeFrom.equals(_publishedFrom) && _rangeTo.equals(_publishedTo)) {
			return;
		}
		_publishedFrom = _rangeFrom;
		_publishedTo = _rangeTo;
		_rangeListener.rangeChanged(startOf(_rangeFrom), startOf(_rangeTo));
	}

	/**
	 * Selects the event backed by the given business object, e.g. in reaction to a selection channel
	 * change.
	 *
	 * @param businessObject
	 *        The business object to select, or <code>null</code> to clear the selection.
	 */
	public void setSelectedBusinessObject(Object businessObject) {
		if (!equalKeys(_selectedKey, businessObject)) {
			_selectedKey = businessObject;
			rebuild();
		}
	}

	/**
	 * The business object of the selected event, also while the displayed interval does not contain
	 * the event; <code>null</code> if nothing is selected.
	 */
	public Object getSelectedBusinessObject() {
		return _selectedKey;
	}

	/**
	 * Restricts which events the user can select.
	 *
	 * <p>
	 * An event whose business object the condition refuses is displayed, but a click on it leaves the
	 * selection as it is. Whether it can be moved or resized is decided by the event alone, see
	 * {@link CalendarEvent#isMovable()} and {@link CalendarEvent#isResizable()}.
	 * </p>
	 *
	 * <p>
	 * An event that is locked while it is selected stays selected until the owner of the control
	 * takes it out by {@link #setSelectedBusinessObject(Object)}.
	 * </p>
	 *
	 * @param selectable
	 *        Accepts the business objects that can be selected, <code>null</code> for all objects.
	 *        Asked whenever the events are displayed.
	 */
	public void setSelectable(Predicate<Object> selectable) {
		_selectable = selectable;
		rebuild();
	}

	/**
	 * Whether the event of the given business object cannot be {@link #setSelectable(Predicate)
	 * selected}.
	 */
	public boolean isLocked(Object businessObject) {
		return _selectable != null && businessObject != null && !_selectable.test(businessObject);
	}

	private void rebuild() {
		buildState();
	}

	private void buildState() {
		LocalDate rangeStart = displayStart();
		LocalDate rangeEnd = displayEnd(rangeStart);
		_rangeFrom = rangeStart;
		_rangeTo = rangeEnd;
		publishRange(false);

		// One patch: separate patches let the client render granularity and range out of step.
		Object update = beginUpdate();
		try {
			putState(GRANULARITY, _granularity.name());
			putState(TITLE, title(rangeStart));
			putState(RANGE_START, rangeStart.toString());
			putState(RANGE_END, rangeEnd.toString());
			putState(ANCHOR, _anchor.toString());
			putState(UTC_OFFSETS, utcOffsets());
			putState(FIRST_DAY_OF_WEEK, Integer.valueOf(weekday(firstDayOfWeek())));
			putState(DAY_START_HOUR, Integer.valueOf(_dayStartHour));
			putState(DAY_END_HOUR, Integer.valueOf(_dayEndHour));
			putState(NON_WORKING_DAYS, new ArrayList<>(_nonWorkingDays));
			putState(LOCALE, _locale.toLanguageTag());
			putState(EDITABLE, Boolean.valueOf(_editable));
			putState(EVENTS, buildEvents(rangeStart, rangeEnd));
		} finally {
			commitUpdate(update);
		}
	}

	private List<Map<String, Object>> buildEvents(LocalDate rangeStart, LocalDate rangeEnd) {
		_eventsById.clear();
		List<Map<String, Object>> result = new ArrayList<>();
		int index = 0;
		for (CalendarEvent event : _model.getEvents(startOf(rangeStart), startOf(rangeEnd))) {
			String id = "evt_" + index++;
			_eventsById.put(id, event);

			Map<String, Object> state = new LinkedHashMap<>();
			state.put(EVENT_ID, id);
			state.put(EVENT_START, displayed(event, event.getStart()).toString());
			state.put(EVENT_END, displayed(event, event.getEnd()).toString());
			state.put(EVENT_ALL_DAY, Boolean.valueOf(event.isAllDay()));
			state.put(EVENT_TITLE, event.getTitle() != null ? event.getTitle() : "");
			if (event.getTooltip() != null) {
				state.put(EVENT_TOOLTIP, event.getTooltip());
			}
			if (event.getCategory() != null) {
				state.put(EVENT_CATEGORY, event.getCategory());
			}
			if (event.getColor() != null) {
				state.put(EVENT_COLOR, event.getColor());
			}
			state.put(EVENT_MOVABLE, Boolean.valueOf(_editable && event.isMovable()));
			state.put(EVENT_RESIZABLE, Boolean.valueOf(_editable && event.isResizable()));
			state.put(EVENT_SELECTED, Boolean.valueOf(isSelected(event)));
			if (isLocked(event.getBusinessObject())) {
				state.put(EVENT_LOCKED, Boolean.TRUE);
			}
			result.add(state);
		}
		return result;
	}

	private boolean isSelected(CalendarEvent event) {
		return _selectedKey != null && equalKeys(_selectedKey, event.getBusinessObject());
	}

	private static boolean equalKeys(Object a, Object b) {
		return a == null ? b == null : a.equals(b);
	}

	// Date math.

	private LocalDate today() {
		return localDate(new Date());
	}

	private LocalDate localDate(Date date) {
		return Days.toLocalDateTime(date, _timeZone).toLocalDate();
	}

	/** The point in time at which the given day starts for the user. */
	private Date startOf(LocalDate day) {
		return Days.toDate(day.atStartOfDay(), _timeZone);
	}

	/** The offsets by which the client reads the current time, see {@link #UTC_OFFSETS}. */
	private List<Map<String, Object>> utcOffsets() {
		return utcOffsets(_timeZone, Instant.now());
	}

	/**
	 * The {@link #UTC_OFFSETS} of the given time zone.
	 *
	 * @param now
	 *        The point in time of the first offset.
	 */
	static List<Map<String, Object>> utcOffsets(TimeZone timeZone, Instant now) {
		ZoneRules rules = timeZone.toZoneId().getRules();
		List<Map<String, Object>> result = new ArrayList<>();
		result.add(Map.of(OFFSET, millis(rules.getOffset(now))));
		ZoneOffsetTransition change = rules.nextTransition(now);
		while (change != null && result.size() <= OFFSET_CHANGES) {
			result.add(Map.of(OFFSET, millis(change.getOffsetAfter()), OFFSET_FROM,
				Long.valueOf(change.getInstant().toEpochMilli())));
			change = rules.nextTransition(change.getInstant());
		}
		return result;
	}

	private static Long millis(ZoneOffset offset) {
		return Long.valueOf(Duration.ofSeconds(offset.getTotalSeconds()).toMillis());
	}

	/**
	 * The local time at which the client shows the given start or end of the given event.
	 *
	 * <p>
	 * An all-day event starts and ends at midnight, also on a day whose midnight is skipped by a
	 * change to daylight saving time.
	 * </p>
	 */
	private LocalDateTime displayed(CalendarEvent event, Date date) {
		LocalDateTime local = localTime(date);
		return event.isAllDay() && Days.isStartOfDay(date, _timeZone) ? local.toLocalDate().atStartOfDay() : local;
	}

	private LocalDateTime localTime(Date date) {
		return Days.toLocalDateTime(date, _timeZone).truncatedTo(ChronoUnit.SECONDS);
	}

	/**
	 * The point in time of the given local time.
	 *
	 * @param reference
	 *        Decides about a local time that exists twice because of a change from daylight saving
	 *        time: the one with the offset from UTC at this point in time is chosen.
	 */
	private Date pointInTime(LocalDateTime local, Date reference) {
		Date sameOffset =
			new Date(local.toInstant(ZoneOffset.UTC).toEpochMilli() - _timeZone.getOffset(reference.getTime()));
		return Days.toLocalDateTime(sameOffset, _timeZone).equals(local) ? sameOffset : Days.toDate(local, _timeZone);
	}

	/**
	 * The point in time at which an event ends that is displayed from and to the given local times.
	 *
	 * <p>
	 * Around a clock change, the order of two local times is not always the one of their points in
	 * time. The end nevertheless lies after the start.
	 * </p>
	 *
	 * @param start
	 *        The start of the event.
	 * @param localEnd
	 *        The local time at which the event ends.
	 * @param duration
	 *        The duration for an event that is displayed with no length.
	 */
	private Date endAfter(Date start, LocalDateTime localEnd, Duration duration) {
		Date end = pointInTime(localEnd, start);
		if (end.after(start)) {
			return end;
		}
		Date laterEnd = Days.toDate(localEnd, _timeZone);
		if (laterEnd.after(start)) {
			return laterEnd;
		}
		return new Date(start.getTime() + duration.toMillis());
	}

	private DayOfWeek firstDayOfWeek() {
		int day = CalendarUtil.createCalendar(_locale).getFirstDayOfWeek();
		return day == Calendar.SUNDAY ? DayOfWeek.SUNDAY : DayOfWeek.of(day - 1);
	}

	/** The number of the given day of the week in JavaScript. */
	private static int weekday(DayOfWeek day) {
		return day.getValue() % DayOfWeek.values().length;
	}

	private LocalDate startOfWeek(LocalDate day) {
		return day.with(TemporalAdjusters.previousOrSame(firstDayOfWeek()));
	}

	private LocalDate displayStart() {
		return switch (_granularity) {
			case DAY -> _anchor;
			case WORK_WEEK, WEEK -> startOfWeek(_anchor);
			case MONTH -> startOfWeek(_anchor.withDayOfMonth(1));
			case YEAR -> _anchor.withDayOfYear(1);
		};
	}

	private LocalDate displayEnd(LocalDate start) {
		return switch (_granularity) {
			case DAY -> start.plusDays(1);
			case WORK_WEEK, WEEK -> start.plusWeeks(1);
			case MONTH -> start.plusWeeks(6);
			case YEAR -> start.plusYears(1);
		};
	}

	private String title(LocalDate rangeStart) {
		switch (_granularity) {
			case DAY:
				return format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL), rangeStart);
			case WORK_WEEK: {
				// Only the working days are displayed as columns, so the title must not span the
				// non-working days that are left out.
				List<Integer> offsets = workWeekOffsets(rangeStart);
				if (offsets.isEmpty()) {
					// Every weekday is configured as non-working: no column is displayed.
					return format("yMMMd", rangeStart);
				}
				return weekTitle(rangeStart, offsets.get(0).intValue(),
					offsets.get(offsets.size() - 1).intValue());
			}
			case WEEK:
				// The displayed week spans seven days from rangeStart.
				return weekTitle(rangeStart, 0, 6);
			case MONTH:
				// The anchor's month, not the grid start (which may lie in the previous month).
				return format("yMMMM", _anchor);
			case YEAR:
				return format("y", rangeStart);
		}
		throw new IllegalStateException("Unhandled granularity: " + _granularity);
	}

	/**
	 * The offsets in days from the start of the week of those days that
	 * {@link Granularity#WORK_WEEK} displays, i.e. all days not excluded by
	 * {@link #setNonWorkingDays(List)}.
	 *
	 * @param weekStart
	 *        The start of the displayed week.
	 * @return The offsets of the displayed days, in ascending order.
	 */
	private List<Integer> workWeekOffsets(LocalDate weekStart) {
		List<Integer> result = new ArrayList<>(7);
		for (int offset = 0; offset < 7; offset++) {
			if (!_nonWorkingDays.contains(Integer.valueOf(weekday(weekStart.plusDays(offset).getDayOfWeek())))) {
				result.add(Integer.valueOf(offset));
			}
		}
		return result;
	}

	/**
	 * The title of a week view displaying the days at the given offsets from the start of the week.
	 *
	 * @param weekStart
	 *        The start of the displayed week.
	 * @param firstOffset
	 *        The offset in days of the first displayed day.
	 * @param lastOffset
	 *        The offset in days of the last displayed day.
	 * @return The title spanning the displayed days.
	 */
	private String weekTitle(LocalDate weekStart, int firstOffset, int lastOffset) {
		return format("MMMd", weekStart.plusDays(firstOffset)) + " – "
			+ format("yMMMd", weekStart.plusDays(lastOffset));
	}

	/**
	 * Formats a day in the form the locale of the calendar writes the given fields in.
	 *
	 * @param skeleton
	 *        The fields to write, as for {@link DateTimeFormatter#ofLocalizedPattern(String)}, e.g.
	 *        {@code yMMMd}: the order, the separators and the punctuation (e.g. the period after the
	 *        day in German) come from the locale.
	 * @param day
	 *        The day.
	 */
	private String format(String skeleton, LocalDate day) {
		return format(DateTimeFormatter.ofLocalizedPattern(skeleton), day);
	}

	private String format(DateTimeFormatter format, LocalDate day) {
		return format.withLocale(_locale).format(day);
	}

	// Command handlers.

	@ReactCommandHandler(CMD_NAVIGATE)
	void handleNavigate(Map<String, Object> args) {
		String direction = (String) args.get(ARG_DIRECTION);
		if (DIR_TODAY.equals(direction)) {
			show(today(), _granularity);
		} else {
			int step = DIR_PREV.equals(direction) ? -1 : 1;
			show(switch (_granularity) {
				case DAY -> _anchor.plusDays(step);
				case WORK_WEEK, WEEK -> _anchor.plusWeeks(step);
				case MONTH -> _anchor.plusMonths(step);
				case YEAR -> _anchor.plusYears(step);
			}, _granularity);
		}
	}

	@ReactCommandHandler(CMD_GOTO)
	void handleGoto(Map<String, Object> args) {
		String date = (String) args.get(ARG_DATE);
		String granularity = (String) args.get(ARG_GRANULARITY);
		show(date == null ? _anchor : LocalDate.parse(date),
			granularity == null ? _granularity : Granularity.valueOf(granularity));
	}

	@ReactCommandHandler(CMD_SWITCH_GRANULARITY)
	void handleSwitchGranularity(Map<String, Object> args) {
		String granularity = (String) args.get(ARG_GRANULARITY);
		if (granularity != null) {
			show(_anchor, Granularity.valueOf(granularity));
		}
	}

	/**
	 * Displays the period of the given granularity around the given day.
	 *
	 * <p>
	 * The {@link RangeListener} may refuse the change with an exception, e.g. because unsaved input
	 * elsewhere depends on the displayed range. The calendar then displays the former period again. If
	 * the refusal asks about unsaved changes, the period is changed once the user has given them up.
	 * </p>
	 */
	private void show(LocalDate anchor, Granularity granularity) {
		LocalDate formerAnchor = _anchor;
		Granularity formerGranularity = _granularity;
		_anchor = anchor;
		_granularity = granularity;
		try {
			rebuild();
		} catch (RuntimeException ex) {
			_anchor = formerAnchor;
			_granularity = formerGranularity;
			rebuild();
			if (ex instanceof ChannelVetoException veto) {
				throw veto.withContinuation(() -> show(anchor, granularity));
			}
			throw ex;
		}
	}

	@ReactCommandHandler(CMD_SELECT_EVENT)
	void handleSelectEvent(Map<String, Object> args) {
		String eventId = (String) args.get(ARG_EVENT_ID);
		CalendarEvent event = eventId != null ? _eventsById.get(eventId) : null;
		if (event != null && isLocked(event.getBusinessObject())) {
			return;
		}
		if (applySelection(event != null ? event.getBusinessObject() : null)) {
			rebuild();
		}
	}

	/**
	 * Updates the selected business object and notifies the {@link SelectionListener}, without
	 * rebuilding the client state.
	 *
	 * <p>
	 * A selection the listener refuses by an exception - unsaved changes the selection would
	 * replace, say - restores the one before and propagates.
	 * </p>
	 *
	 * @param key
	 *        The newly selected business object, or <code>null</code> to clear.
	 * @return Whether the selection actually changed.
	 */
	private boolean applySelection(Object key) {
		if (equalKeys(_selectedKey, key)) {
			return false;
		}
		Object before = _selectedKey;
		_selectedKey = key;
		if (_selectionListener != null) {
			try {
				_selectionListener.selectionChanged(key);
			} catch (RuntimeException ex) {
				_selectedKey = before;
				throw ex;
			}
		}
		return true;
	}

	@ReactCommandHandler(CMD_MOVE_EVENT)
	void handleMoveEvent(Map<String, Object> args) {
		CalendarEvent event = _eventsById.get(args.get(ARG_EVENT_ID));
		LocalDateTime start = localTime(args, ARG_START);
		LocalDateTime end = localTime(args, ARG_END);
		if (_editable && event != null && event.isMovable() && start != null && end != null) {
			Date newStart = pointInTime(start, event.getStart());
			Duration duration = start.isBefore(end) ? Duration.between(start, end)
				: Duration.ofMillis(event.getEnd().getTime() - event.getStart().getTime());
			_model.moveEvent(event, newStart, endAfter(newStart, end, duration));
		}
		// Also for a move not carried out: the client shows the event at its new time until it
		// receives the events.
		rebuild();
	}

	@ReactCommandHandler(CMD_RESIZE_EVENT)
	void handleResizeEvent(Map<String, Object> args) {
		CalendarEvent event = _eventsById.get(args.get(ARG_EVENT_ID));
		LocalDateTime end = localTime(args, ARG_END);
		if (_editable && event != null && event.isResizable() && end != null) {
			Date start = event.getStart();
			_model.resizeEvent(event, endAfter(start, end, Duration.between(localTime(start), end).abs()));
		}
		// Also for a change not carried out: the client shows the event at its new end until it
		// receives the events.
		rebuild();
	}

	@ReactCommandHandler(CMD_CREATE_SLOT)
	void handleCreateSlot(Map<String, Object> args) {
		if (!_editable) {
			return;
		}
		LocalDateTime start = localTime(args, ARG_START);
		LocalDateTime end = localTime(args, ARG_END);
		boolean allDay = Boolean.TRUE.equals(args.get(ARG_ALL_DAY));
		String title = (String) args.get(ARG_TITLE);
		if (start != null && end != null) {
			Date newStart = pointInTime(start, startOf(start.toLocalDate()));
			CalendarEvent created =
				_model.createEvent(newStart, endAfter(newStart, end, Duration.between(start, end)), allDay, title);
			if (created != null && !isLocked(created.getBusinessObject())) {
				// Select the freshly created event so its detail view opens immediately.
				applySelection(created.getBusinessObject());
			}
			rebuild();
		}
	}

	private static LocalDateTime localTime(Map<String, Object> args, String name) {
		String text = (String) args.get(name);
		return text == null ? null : LocalDateTime.parse(text);
	}

	/**
	 * A calendar is addressed by its role alone: its title states the range it displays, which
	 * changes with every navigation. The range stays part of its state.
	 */
	@Override
	public String scriptingName() {
		return "";
	}

	/** The offsets only let the client draw the current time. */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), UTC_OFFSETS);
	}

	@Override
	protected void onCleanup() {
		_model.removeCalendarModelListener(_modelListener);
		super.onCleanup();
	}

}
