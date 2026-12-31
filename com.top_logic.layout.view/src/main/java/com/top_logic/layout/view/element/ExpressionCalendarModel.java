/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputValues;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.Days;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.format.ColorFormat;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.calendar.CalendarEvent;
import com.top_logic.layout.react.control.calendar.CalendarModel;
import com.top_logic.layout.react.control.calendar.CalendarModelListener;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * {@link CalendarModel} backed by a list of business objects and a set of TL-Script expressions that
 * derive each {@link CalendarEvent}'s fields from an object.
 *
 * <p>
 * This is the bridge from the declarative {@link CalendarElement} to the calendar control's plain
 * {@link CalendarModel} contract: every business object is wrapped in an {@link WrappedEvent} whose
 * getters evaluate the configured expressions. Edits run the configured write-back expressions inside
 * a transaction.
 * </p>
 *
 * <p>
 * The calendar displays and edits days in the time zone of the user, while a day is stored as
 * midnight in the system time zone, see {@link Days}. The start and the end of an all-day event that
 * are such days are therefore converted to midnight of the same day for the user, and back for the
 * write-back expressions.
 * </p>
 */
public class ExpressionCalendarModel implements CalendarModel {

	/**
	 * The per-field expressions deriving a {@link CalendarEvent} from a business object.
	 *
	 * <p>
	 * Each expression takes the values of the calendar's inputs followed by the business object.
	 * Only {@link #_start} is required; the others may be <code>null</code>.
	 * </p>
	 */
	public static final class EventExprs {

		final ItemFunction _start;

		final ItemFunction _end;

		final ItemFunction _allDay;

		final ItemFunction _title;

		final ItemFunction _tooltip;

		final ItemFunction _category;

		final ItemFunction _color;

		final ItemFunction _movable;

		final ItemFunction _resizable;

		/**
		 * Creates an {@link EventExprs} bundle.
		 *
		 * @param start
		 *        Function computing the {@link CalendarEvent#getStart() start}, required.
		 * @param end
		 *        Function computing the {@link CalendarEvent#getEnd() end}, or <code>null</code> for a
		 *        default one-hour duration.
		 * @param allDay
		 *        Function computing {@link CalendarEvent#isAllDay()}, or <code>null</code> for
		 *        <code>false</code>.
		 * @param title
		 *        Function computing the {@link CalendarEvent#getTitle() title}, or <code>null</code>.
		 * @param tooltip
		 *        Function computing the {@link CalendarEvent#getTooltip() tooltip}, or
		 *        <code>null</code>.
		 * @param category
		 *        Function computing the {@link CalendarEvent#getCategory() category}, or
		 *        <code>null</code>.
		 * @param color
		 *        Function computing the {@link CalendarEvent#getColor() color}, or <code>null</code>
		 *        to derive it from the category.
		 * @param movable
		 *        Function computing {@link CalendarEvent#isMovable()}, or <code>null</code> for
		 *        <code>true</code>.
		 * @param resizable
		 *        Function computing {@link CalendarEvent#isResizable()}, or <code>null</code> for
		 *        <code>true</code>.
		 */
		public EventExprs(ItemFunction start, ItemFunction end, ItemFunction allDay, ItemFunction title,
				ItemFunction tooltip, ItemFunction category, ItemFunction color, ItemFunction movable,
				ItemFunction resizable) {
			_start = start;
			_end = end;
			_allDay = allDay;
			_title = title;
			_tooltip = tooltip;
			_category = category;
			_color = color;
			_movable = movable;
			_resizable = resizable;
		}
	}

	private static final long DEFAULT_DURATION_MS = 3600000L;

	private final List<ViewChannel> _inputs;

	/** The names of the {@link #_inputs}, as the functions see them. */
	private final List<String> _inputNames;

	/** The current values of the {@link #_inputs}. */
	private final InputValues _inputValues;

	private final List<Object> _objects;

	/** The {@link #_objects}, for {@link #hasObject(Object)}. */
	private final Set<Object> _objectSet;

	private final EventExprs _exprs;

	private final CalendarElement.Config.MoveHandler _onMove;

	private final CalendarElement.Config.ResizeHandler _onResize;

	private final CalendarElement.Config.CreateHandler _onCreate;

	private final List<CalendarModelListener> _listeners = new ArrayList<>();

	/**
	 * Creates an {@link ExpressionCalendarModel}.
	 *
	 * @param inputRefs
	 *        The inputs of the calendar, which name the values every function sees.
	 * @param inputs
	 *        The channels of the given inputs, whose current values every function is evaluated
	 *        with.
	 * @param objects
	 *        The initial business objects to render.
	 * @param exprs
	 *        The field-deriving expressions.
	 * @param onMove
	 *        Write-back function taking the input values, the business object, the new start and the
	 *        new end, for a drag-move, or <code>null</code> to disable moving. Receives days for an
	 *        all-day event given by days.
	 * @param onResize
	 *        Write-back function taking the input values, the business object and the new end, for a
	 *        resize, or <code>null</code> to disable resizing. Receives a day for an all-day event
	 *        given by days.
	 * @param onCreate
	 *        Write-back function taking the input values, the start, the end, whether the event
	 *        spans whole days and the title, returning the created object, for slot creation, or
	 *        <code>null</code> to disable creation. Receives days for a slot spanning whole days.
	 */
	public ExpressionCalendarModel(List<InputRef> inputRefs, List<ViewChannel> inputs, Collection<?> objects,
			EventExprs exprs, CalendarElement.Config.MoveHandler onMove, CalendarElement.Config.ResizeHandler onResize,
			CalendarElement.Config.CreateHandler onCreate) {
		_inputs = inputs;
		_inputNames = InputRef.names(inputRefs);
		_inputValues = ChannelInputs.values(inputRefs, inputs);
		_objects = new ArrayList<>(objects);
		_objectSet = new HashSet<>(objects);
		_exprs = exprs;
		_onMove = onMove;
		_onResize = onResize;
		_onCreate = onCreate;
	}

	/**
	 * Replaces the rendered business objects and notifies listeners.
	 *
	 * @param objects
	 *        The new business objects.
	 */
	public void setObjects(Collection<?> objects) {
		_objects.clear();
		_objects.addAll(objects);
		_objectSet.clear();
		_objectSet.addAll(objects);
		fireChanged();
	}

	/**
	 * Whether the given object is one of the rendered business objects, in whatever interval its
	 * event lies.
	 */
	public boolean hasObject(Object object) {
		return _objectSet.contains(object);
	}

	@Override
	public Collection<? extends CalendarEvent> getEvents(Date start, Date end) {
		List<CalendarEvent> result = new ArrayList<>();
		InputValues inputValues = snapshot();
		for (Object object : _objects) {
			// Skip objects deleted concurrently (e.g. the just-deleted selected appointment before the
			// object list is re-queried): evaluating the field expressions on a deleted object throws.
			if (object instanceof TLObject persistent && !persistent.tValid()) {
				continue;
			}
			WrappedEvent event = new WrappedEvent(inputValues, object, _exprs);
			if (event.getStart() != null && event.getStart().before(end) && event.getEnd().after(start)) {
				result.add(event);
			}
		}
		return result;
	}

	@Override
	public void moveEvent(CalendarEvent event, Date newStart, Date newEnd) {
		if (_onMove == null) {
			return;
		}
		Object entry = event.getBusinessObject();
		boolean byDays = isGivenByDays(event);
		Date storedStart = byDays ? Days.toDay(newStart, ThreadContext.getTimeZone()) : newStart;
		Date storedEnd = byDays ? Days.toEndDay(newEnd, ThreadContext.getTimeZone()) : newEnd;
		inTransaction(I18NConstants.MOVED_CALENDAR_ENTRY__ENTRY.fill(label(entry)),
			tx -> _onMove.move(_inputValues, entry, storedStart, storedEnd));
		fireChanged();
	}

	@Override
	public void resizeEvent(CalendarEvent event, Date newEnd) {
		if (_onResize == null) {
			return;
		}
		Object entry = event.getBusinessObject();
		Date storedEnd = isGivenByDays(event) ? Days.toEndDay(newEnd, ThreadContext.getTimeZone()) : newEnd;
		inTransaction(I18NConstants.RESIZED_CALENDAR_ENTRY__ENTRY.fill(label(entry)),
			tx -> _onResize.resize(_inputValues, entry, storedEnd));
		fireChanged();
	}

	@Override
	public CalendarEvent createEvent(Date start, Date end, boolean allDay, String title) {
		if (_onCreate == null) {
			return null;
		}
		Date storedStart = allDay ? Days.toDay(start, ThreadContext.getTimeZone()) : start;
		Date storedEnd = allDay ? Days.toEndDay(end, ThreadContext.getTimeZone()) : end;
		Object[] created = {null};
		inTransaction(com.top_logic.layout.form.component.I18NConstants.CREATED__MODEL.fill(title), tx -> {
			created[0] = _onCreate.create(_inputValues, storedStart, storedEnd, allDay, title);
			if (created[0] != null && tx.getState() == Transaction.STATE_OPEN) {
				// Name the created object as it is, rather than by the title it was requested with.
				tx.setCommitMessage(
					com.top_logic.layout.form.component.I18NConstants.CREATED__MODEL.fill(label(created[0])));
			}
		});
		if (created[0] != null) {
			_objects.add(created[0]);
			_objectSet.add(created[0]);
		}
		fireChanged();
		return created[0] != null ? new WrappedEvent(snapshot(), created[0], _exprs) : null;
	}

	/**
	 * Whether the given event is stored by days, so that its new times are days as well.
	 */
	private static boolean isGivenByDays(CalendarEvent event) {
		return event instanceof WrappedEvent wrapped && wrapped.isGivenByDays();
	}

	/**
	 * The values the inputs hold now.
	 */
	private InputValues snapshot() {
		return InputValues.of(_inputNames, ChannelInputs.arguments(_inputs));
	}

	private static void inTransaction(ResKey message, Consumer<Transaction> action) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(message)) {
			action.accept(tx);
			tx.commit();
		}
	}

	private static String label(Object object) {
		return MetaLabelProvider.INSTANCE.getLabel(object);
	}

	@Override
	public void addCalendarModelListener(CalendarModelListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeCalendarModelListener(CalendarModelListener listener) {
		_listeners.remove(listener);
	}

	private void fireChanged() {
		for (CalendarModelListener listener : new ArrayList<>(_listeners)) {
			listener.handleCalendarModelChanged(this);
		}
	}

	/**
	 * {@link CalendarEvent} that reads its fields from a business object through the configured
	 * {@link EventExprs}.
	 */
	private static final class WrappedEvent implements CalendarEvent {

		private final Object _object;

		private final Date _start;

		private final Date _end;

		private final boolean _allDay;

		private final boolean _givenByDays;

		private final String _title;

		private final String _tooltip;

		private final String _category;

		private final String _color;

		private final boolean _movable;

		private final boolean _resizable;

		/**
		 * Creates a {@link WrappedEvent}.
		 *
		 * <p>
		 * The start and the end of an all-day event that are {@link Days#isDay(Date) days} become
		 * midnight of the same day in the time zone of the user. Every other value is a point in time
		 * and stays as it is.
		 * </p>
		 *
		 * <p>
		 * Where an expression reads a value the user must not read ({@link ReadDenied}), its field
		 * takes the value for a denied read: the title and the tooltip show the
		 * {@link MaskedValues#placeholder()}, a date, the category and the color are missing (an
		 * event without a start is not shown), the event is not all-day and is neither moved nor
		 * resized.
		 * </p>
		 *
		 * @param inputValues
		 *        The values of the calendar's inputs the expressions are evaluated with.
		 * @param object
		 *        The business object of the event.
		 * @param exprs
		 *        The expressions computing the fields of the event.
		 */
		WrappedEvent(InputValues inputValues, Object object, EventExprs exprs) {
			_object = object;
			_allDay = toBoolean(exprs._allDay, inputValues, object, false, false);
			Date storedStart = toDate(eval(exprs._start, inputValues, object, () -> null));
			Date storedEnd = toDate(eval(exprs._end, inputValues, object, () -> null));
			_givenByDays = _allDay && (isDay(storedStart) || isDay(storedEnd));
			_start = displayed(storedStart);
			Date end = displayed(storedEnd);
			_end = end != null ? end : (_start != null ? new Date(_start.getTime() + DEFAULT_DURATION_MS) : null);
			_title = toStringOrNull(eval(exprs._title, inputValues, object, MaskedValues::placeholder));
			_tooltip = toStringOrNull(eval(exprs._tooltip, inputValues, object, MaskedValues::placeholder));
			_category = toStringOrNull(eval(exprs._category, inputValues, object, () -> null));
			_color = toCssColor(eval(exprs._color, inputValues, object, () -> null));
			_movable = toBoolean(exprs._movable, inputValues, object, true, false);
			_resizable = toBoolean(exprs._resizable, inputValues, object, true, false);
		}

		/**
		 * The result of the given expression, {@code null} for no expression, the given fallback
		 * where the expression reads a value the user must not read ({@link ReadDenied}).
		 */
		private static Object eval(ItemFunction expr, InputValues inputValues, Object object, Supplier<?> denied) {
			if (expr == null) {
				return null;
			}
			return ReadDenied.orElseGet(() -> expr.apply(inputValues, object), denied);
		}

		private static boolean isDay(Date date) {
			return date != null && Days.isDay(date);
		}

		/** The point in time at which the calendar of the user shows the given start or end. */
		private Date displayed(Date stored) {
			return _allDay && isDay(stored) ? Days.fromDay(stored, ThreadContext.getTimeZone()) : stored;
		}

		private static Date toDate(Object value) {
			if (value instanceof Date date) {
				return date;
			}
			if (value instanceof Calendar calendar) {
				return calendar.getTime();
			}
			return null;
		}

		private static boolean toBoolean(ItemFunction expr, InputValues inputValues, Object object,
				boolean defaultValue, boolean denied) {
			Object value = eval(expr, inputValues, object, () -> Boolean.valueOf(denied));
			if (value == null) {
				return defaultValue;
			}
			return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(String.valueOf(value));
		}

		private static String toStringOrNull(Object value) {
			return value == null ? null : value.toString();
		}

		/**
		 * Renders a color value as a CSS color, so that a model attribute of type
		 * <code>tl.util:Color</code> can be used as the color function's result directly.
		 */
		private static String toCssColor(Object value) {
			if (value instanceof Color color) {
				return ColorFormat.formatColor(color);
			}
			return toStringOrNull(value);
		}

		@Override
		public String getColor() {
			return _color;
		}

		@Override
		public Date getStart() {
			return _start;
		}

		@Override
		public Date getEnd() {
			return _end;
		}

		@Override
		public boolean isAllDay() {
			return _allDay;
		}

		/**
		 * Whether this is an all-day event whose start or end is a {@link Days#isDay(Date) day}, in
		 * contrast to a point in time.
		 */
		boolean isGivenByDays() {
			return _givenByDays;
		}

		@Override
		public String getTitle() {
			return _title;
		}

		@Override
		public String getTooltip() {
			return _tooltip;
		}

		@Override
		public String getCategory() {
			return _category;
		}

		@Override
		public boolean isMovable() {
			return _movable;
		}

		@Override
		public boolean isResizable() {
			return _resizable;
		}

		@Override
		public Object getBusinessObject() {
			return _object;
		}
	}

}
