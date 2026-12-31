/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.calendar;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.Predicate;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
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

	static final String RANGE_START = "rangeStart";

	static final String RANGE_END = "rangeEnd";

	static final String ANCHOR = "anchor";

	private static final String NOW = "now";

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

	private static final String EVENT_START = "start";

	private static final String EVENT_END = "end";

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

	private static final String CMD_MOVE_EVENT = "moveEvent";

	private static final String CMD_RESIZE_EVENT = "resizeEvent";

	/** The command creating an event from {@link #ARG_START} to {@link #ARG_END}. */
	public static final String CMD_CREATE_SLOT = "createSlot";

	// Command argument keys.
	/** Argument of {@link #CMD_NAVIGATE}: where to. */
	public static final String ARG_DIRECTION = "direction";

	static final String ARG_DATE = "date";

	static final String ARG_GRANULARITY = "granularity";

	/** Argument of a command on an event: its {@link #EVENT_ID}. */
	public static final String ARG_EVENT_ID = "eventId";

	/** Argument of a command placing an event: its start in milliseconds. */
	public static final String ARG_START = "start";

	/** Argument of a command placing an event: its end in milliseconds. */
	public static final String ARG_END = "end";

	private static final String ARG_ALL_DAY = "allDay";

	private static final String ARG_TITLE = "title";

	private final CalendarModel _model;

	private final CalendarModelListener _modelListener = source -> rebuild();

	private final TimeZone _timeZone;

	private final Locale _locale;

	private Granularity _granularity = Granularity.WEEK;

	private Date _anchor = new Date();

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

	private long _rangeFrom;

	private long _rangeTo;

	private long _publishedFrom = Long.MIN_VALUE;

	private long _publishedTo = Long.MIN_VALUE;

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
		_anchor = anchor;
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
		if (!force && _publishedFrom == _rangeFrom && _publishedTo == _rangeTo) {
			return;
		}
		_publishedFrom = _rangeFrom;
		_publishedTo = _rangeTo;
		_rangeListener.rangeChanged(new Date(_rangeFrom), new Date(_rangeTo));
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
		Calendar cal = calendar(_anchor);
		long rangeStart = displayStart(cal);
		long rangeEnd = displayEnd(cal);
		_rangeFrom = rangeStart;
		_rangeTo = rangeEnd;
		publishRange(false);

		// One patch: separate patches let the client render granularity and range out of step.
		Object update = beginUpdate();
		try {
			putState(GRANULARITY, _granularity.name());
			putState(TITLE, title(rangeStart, rangeEnd));
			putState(RANGE_START, Long.valueOf(rangeStart));
			putState(RANGE_END, Long.valueOf(rangeEnd));
			putState(ANCHOR, Long.valueOf(_anchor.getTime()));
			putState(NOW, Long.valueOf(System.currentTimeMillis()));
			putState(FIRST_DAY_OF_WEEK, Integer.valueOf(cal.getFirstDayOfWeek() - 1));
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

	private List<Map<String, Object>> buildEvents(long rangeStart, long rangeEnd) {
		_eventsById.clear();
		List<Map<String, Object>> result = new ArrayList<>();
		int index = 0;
		for (CalendarEvent event : _model.getEvents(new Date(rangeStart), new Date(rangeEnd))) {
			String id = "evt_" + index++;
			_eventsById.put(id, event);

			Map<String, Object> state = new LinkedHashMap<>();
			state.put(EVENT_ID, id);
			state.put(EVENT_START, Long.valueOf(event.getStart().getTime()));
			state.put(EVENT_END, Long.valueOf(event.getEnd().getTime()));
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

	private Calendar calendar(Date date) {
		return CalendarUtil.createCalendar(date, _timeZone, _locale);
	}

	private static void toMidnight(Calendar cal) {
		cal.set(Calendar.HOUR_OF_DAY, 0);
		cal.set(Calendar.MINUTE, 0);
		cal.set(Calendar.SECOND, 0);
		cal.set(Calendar.MILLISECOND, 0);
	}

	private static long startOfWeek(Calendar cal) {
		toMidnight(cal);
		int firstDayOfWeek = cal.getFirstDayOfWeek();
		while (cal.get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) {
			cal.add(Calendar.DAY_OF_MONTH, -1);
		}
		return cal.getTimeInMillis();
	}

	private long displayStart(Calendar cal) {
		Calendar work = (Calendar) cal.clone();
		switch (_granularity) {
			case DAY:
				toMidnight(work);
				return work.getTimeInMillis();
			case WORK_WEEK:
			case WEEK:
				return startOfWeek(work);
			case MONTH:
				work.set(Calendar.DAY_OF_MONTH, 1);
				return startOfWeek(work);
			case YEAR:
				work.set(Calendar.DAY_OF_YEAR, 1);
				toMidnight(work);
				return work.getTimeInMillis();
		}
		throw new IllegalStateException("Unhandled granularity: " + _granularity);
	}

	private long displayEnd(Calendar cal) {
		Calendar work = calendar(new Date(displayStart(cal)));
		switch (_granularity) {
			case DAY:
				work.add(Calendar.DAY_OF_MONTH, 1);
				break;
			case WORK_WEEK:
			case WEEK:
				work.add(Calendar.DAY_OF_MONTH, 7);
				break;
			case MONTH:
				work.add(Calendar.DAY_OF_MONTH, 42);
				break;
			case YEAR:
				work.add(Calendar.YEAR, 1);
				break;
		}
		return work.getTimeInMillis();
	}

	private String title(long rangeStart, long rangeEnd) {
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
				return format("yMMMM", _anchor.getTime());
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
	private List<Integer> workWeekOffsets(long weekStart) {
		Calendar cal = calendar(new Date(weekStart));
		List<Integer> result = new ArrayList<>(7);
		for (int offset = 0; offset < 7; offset++) {
			if (!_nonWorkingDays.contains(Integer.valueOf(cal.get(Calendar.DAY_OF_WEEK) - 1))) {
				result.add(Integer.valueOf(offset));
			}
			cal.add(Calendar.DAY_OF_MONTH, 1);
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
	private String weekTitle(long weekStart, int firstOffset, int lastOffset) {
		Calendar cal = calendar(new Date(weekStart));
		cal.add(Calendar.DAY_OF_MONTH, firstOffset);
		long first = cal.getTimeInMillis();
		cal.add(Calendar.DAY_OF_MONTH, lastOffset - firstOffset);
		return format("MMMd", first) + " – " + format("yMMMd", cal.getTimeInMillis());
	}

	/**
	 * Formats a point in time in the form the locale of the calendar writes the given fields in.
	 *
	 * @param skeleton
	 *        The fields to write, as for {@link DateTimeFormatter#ofLocalizedPattern(String)}, e.g.
	 *        {@code yMMMd}: the order, the separators and the punctuation (e.g. the period after the
	 *        day in German) come from the locale.
	 * @param millis
	 *        The point in time.
	 */
	private String format(String skeleton, long millis) {
		return format(DateTimeFormatter.ofLocalizedPattern(skeleton), millis);
	}

	private String format(DateTimeFormatter format, long millis) {
		return format.withLocale(_locale).format(Instant.ofEpochMilli(millis).atZone(_timeZone.toZoneId()));
	}

	// Command handlers.

	@ReactCommandHandler(CMD_NAVIGATE)
	void handleNavigate(Map<String, Object> args) {
		String direction = (String) args.get(ARG_DIRECTION);
		if (DIR_TODAY.equals(direction)) {
			show(new Date(), _granularity);
		} else {
			int step = DIR_PREV.equals(direction) ? -1 : 1;
			Calendar cal = calendar(_anchor);
			switch (_granularity) {
				case DAY:
					cal.add(Calendar.DAY_OF_MONTH, step);
					break;
				case WORK_WEEK:
				case WEEK:
					cal.add(Calendar.DAY_OF_MONTH, 7 * step);
					break;
				case MONTH:
					cal.add(Calendar.MONTH, step);
					break;
				case YEAR:
					cal.add(Calendar.YEAR, step);
					break;
			}
			show(cal.getTime(), _granularity);
		}
	}

	@ReactCommandHandler(CMD_GOTO)
	void handleGoto(Map<String, Object> args) {
		Long date = asLong(args.get(ARG_DATE));
		String granularity = (String) args.get(ARG_GRANULARITY);
		show(date == null ? _anchor : new Date(date.longValue()),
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
	 * Displays the period of the given granularity around the given date.
	 *
	 * <p>
	 * The {@link RangeListener} may refuse the change with an exception, e.g. because unsaved input
	 * elsewhere depends on the displayed range. The calendar then displays the former period again. If
	 * the refusal asks about unsaved changes, the period is changed once the user has given them up.
	 * </p>
	 */
	private void show(Date anchor, Granularity granularity) {
		Date formerAnchor = _anchor;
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
		Long start = asLong(args.get(ARG_START));
		Long end = asLong(args.get(ARG_END));
		if (_editable && event != null && event.isMovable() && start != null && end != null) {
			_model.moveEvent(event, new Date(start.longValue()), new Date(end.longValue()));
		}
		// Also for a move not carried out: the client shows the event at its new time until it
		// receives the events.
		rebuild();
	}

	@ReactCommandHandler(CMD_RESIZE_EVENT)
	void handleResizeEvent(Map<String, Object> args) {
		CalendarEvent event = _eventsById.get(args.get(ARG_EVENT_ID));
		Long end = asLong(args.get(ARG_END));
		if (_editable && event != null && event.isResizable() && end != null) {
			_model.resizeEvent(event, new Date(end.longValue()));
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
		Long start = asLong(args.get(ARG_START));
		Long end = asLong(args.get(ARG_END));
		boolean allDay = Boolean.TRUE.equals(args.get(ARG_ALL_DAY));
		String title = (String) args.get(ARG_TITLE);
		if (start != null && end != null) {
			CalendarEvent created =
				_model.createEvent(new Date(start.longValue()), new Date(end.longValue()), allDay, title);
			if (created != null && !isLocked(created.getBusinessObject())) {
				// Select the freshly created event so its detail view opens immediately.
				applySelection(created.getBusinessObject());
			}
			rebuild();
		}
	}

	private static Long asLong(Object value) {
		if (value instanceof Number number) {
			return Long.valueOf(number.longValue());
		}
		if (value instanceof String text && !text.isEmpty()) {
			return Long.valueOf(Long.parseLong(text));
		}
		return null;
	}

	/**
	 * A calendar is addressed by its role alone: its title states the range it displays, which
	 * changes with every navigation. The range stays part of its state.
	 */
	@Override
	public String scriptingName() {
		return "";
	}

	@Override
	protected void onCleanup() {
		_model.removeCalendarModelListener(_modelListener);
		super.onCleanup();
	}

}
