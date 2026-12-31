/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.calendar.CalendarViewControl;
import com.top_logic.layout.react.control.calendar.CalendarViewControl.Granularity;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.ExpressionCalendarModel.EventExprs;
import com.top_logic.layout.view.model.CalendarSelectionBinding;
import com.top_logic.layout.view.model.DisplayedInputs;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Declarative {@link UIElement} rendering a model-defined calendar (the {@code <calendar>} tag)
 * through a {@link CalendarViewControl}.
 *
 * <p>
 * The displayed business objects come from a TL-Script expression over the configured input
 * {@link ViewChannel}s; each object's event fields (start, end, title, …) are derived by the
 * per-field expressions of the {@code <event>} sub-element. Drag edits run the configured
 * {@code on-move} / {@code on-resize} / {@code on-create} write-back expressions inside a
 * transaction. The selected event's business object is written to the {@code selection} channel;
 * {@code selectable} excludes single events from the selection.
 * </p>
 */
public class CalendarElement implements UIElement {

	/**
	 * Configuration for {@link CalendarElement}.
	 */
	@TagName("calendar")
	@TypeIcon("css:bi bi-calendar3")
	public interface Config extends UIElement.Config, Inputs {

		@Override
		@ClassDefault(CalendarElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getObjects()}. */
		String OBJECTS = "objects";

		/** Configuration name for {@link #getEvent()}. */
		String EVENT = "event";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		/** Configuration name for {@link #getSelectable()}. */
		String SELECTABLE = "selectable";

		/** Configuration name for {@link #getRangeStart()}. */
		String RANGE_START = "range-start";

		/** Configuration name for {@link #getRangeEnd()}. */
		String RANGE_END = "range-end";

		/** Configuration name for {@link #getObservedTypes()}. */
		String OBSERVED_TYPES = "observed-types";

		/** Configuration name for {@link #getGranularity()}. */
		String GRANULARITY = "granularity";

		/** Configuration name for {@link #isEditable()}. */
		String EDITABLE = "editable";

		/** Configuration name for {@link #getDayStartHour()}. */
		String DAY_START_HOUR = "day-start-hour";

		/** Configuration name for {@link #getDayEndHour()}. */
		String DAY_END_HOUR = "day-end-hour";

		/** Configuration name for {@link #getOnMove()}. */
		String ON_MOVE = "on-move";

		/** Configuration name for {@link #getOnResize()}. */
		String ON_RESIZE = "on-resize";

		/** Configuration name for {@link #getOnCreate()}. */
		String ON_CREATE = "on-create";

		/** Configuration name for {@link #getEntryAs()}. */
		String ENTRY_AS = "entry-as";

		/** Name of the variable holding the business object of an event when no other name is given. */
		String DEFAULT_ENTRY_AS = "entry";

		/** Name of the variable holding the start of an event in an edit. */
		String START_VARIABLE = "start";

		/** Name of the variable holding the end of an event in an edit. */
		String END_VARIABLE = "end";

		/** Name of the variable holding whether a created event spans whole days. */
		String ALL_DAY_VARIABLE = "allDay";

		/** Name of the variable holding the title typed for a created event. */
		String TITLE_VARIABLE = "title";

		/**
		 * TL-Script expression computing the business objects shown as events (a
		 * {@link Collection}).
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names.
		 * </p>
		 */
		@Name(OBJECTS)
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends InputFunction> getObjects();

		/**
		 * The per-field expressions deriving a calendar event from a business object.
		 */
		@Name(EVENT)
		@Mandatory
		EventConfig getEvent();

		/**
		 * The name of the variable holding the business object of an event in the scripts evaluated
		 * for an event: the fields of the {@link #getEvent() event}, the condition
		 * {@link #getSelectable()} and the write-back expressions {@link #getOnMove()} and
		 * {@link #getOnResize()}.
		 *
		 * <p>
		 * Unset, the variable is named {@value #DEFAULT_ENTRY_AS}. With
		 * <code>entry-as="appointment"</code>, the start of an event is computed by
		 * <code>$appointment.get(`my:Appointment#start`)</code>. An input of the same name is a
		 * configuration error and is renamed with <code>as</code>.
		 * </p>
		 */
		@Name(ENTRY_AS)
		@Nullable
		String getEntryAs();

		/**
		 * Optional {@link ViewChannel} to write the selected event's business object to.
		 *
		 * <p>
		 * The object of an event that cannot be {@link #getSelectable() selected} is taken off it
		 * again.
		 * </p>
		 */
		@Name(SELECTION)
		@Format(ChannelRefFormat.class)
		ChannelRef getSelection();

		/**
		 * Whether an event can be selected: an expression over its business object.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, and the business object of the event as the
		 * variable {@value #DEFAULT_ENTRY_AS} (or by the name given with {@value #ENTRY_AS}). An event
		 * it does not yield <code>true</code> for is displayed, but a click on it leaves the selection
		 * as it is. Whether it can be moved and resized is decided by the fields of the
		 * {@link #getEvent() event} alone.
		 * </p>
		 *
		 * <p>
		 * Evaluated again whenever an input, a displayed object or an object of the
		 * {@link #getObservedTypes() observed types} changes. A selected event that cannot be selected
		 * any more is taken out of the selection and off the {@link #getSelection() selection}
		 * channel, as is one another element writes to the channel. No other event is selected in its
		 * place.
		 * </p>
		 *
		 * <p>
		 * Example: <code>$entry.get(`demo.tickets:Ticket#status`) !=
		 * `demo.tickets:TicketStatus#closed`</code> leaves the events of closed tickets out of the
		 * selection.
		 * </p>
		 *
		 * <p>
		 * Unset (the default), every event can be selected.
		 * </p>
		 */
		@Name(SELECTABLE)
		@Nullable
		@Supplies(value = DEFAULT_ENTRY_AS, renamedBy = ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getSelectable();

		/**
		 * Optional {@link ViewChannel} the control writes the displayed interval's inclusive start to,
		 * so a supplier can load only the visible window's events. Effective only together with
		 * {@link #getRangeEnd()}.
		 *
		 * <p>
		 * The interval starts and ends at midnight in the time zone of the user. An all-day event
		 * {@link EventConfig#getAllDay() given by days} may therefore start some hours before the
		 * interval in which it is displayed. A supplier comparing the end of the events with the start
		 * of the interval has to count an event without an end as lasting a day, otherwise it leaves
		 * out one on the first day.
		 * </p>
		 */
		@Name(RANGE_START)
		@Format(ChannelRefFormat.class)
		ChannelRef getRangeStart();

		/**
		 * Optional {@link ViewChannel} the control writes the displayed interval's exclusive end to.
		 * Effective only together with {@link #getRangeStart()}.
		 */
		@Name(RANGE_END)
		@Format(ChannelRefFormat.class)
		ChannelRef getRangeEnd();

		/**
		 * Types whose object changes (create / update / delete) trigger a re-evaluation of the
		 * {@link #getObjects() objects}, so the calendar refreshes automatically.
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * The initially displayed granularity.
		 */
		@Name(GRANULARITY)
		Granularity getGranularity();

		/**
		 * Whether the user may edit events by dragging.
		 */
		@Name(EDITABLE)
		@BooleanDefault(true)
		boolean isEditable();

		/**
		 * The first working hour highlighted in the time grid.
		 */
		@Name(DAY_START_HOUR)
		@IntDefault(8)
		int getDayStartHour();

		/**
		 * The hour after the last working hour highlighted in the time grid.
		 */
		@Name(DAY_END_HOUR)
		@IntDefault(18)
		int getDayEndHour();

		/**
		 * Write-back expression applied when the user drag-moves an event. Without it, moving is
		 * disabled.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, the business object of the event as the
		 * variable {@value #DEFAULT_ENTRY_AS} (or by the name given with {@value #ENTRY_AS}), and its
		 * new start and end as the variables {@value #START_VARIABLE} and {@value #END_VARIABLE}:
		 * </p>
		 *
		 * <pre>
		 * { $entry.set(`my:Appointment#start`, $start); $entry.set(`my:Appointment#end`, $end); }
		 * </pre>
		 *
		 * <p>
		 * For an all-day event given by days, i.e. whose start or end was midnight in the system time
		 * zone, the new start and end are days as well, see {@link EventConfig#getAllDay()}.
		 * </p>
		 */
		@Name(ON_MOVE)
		@Supplies(value = DEFAULT_ENTRY_AS, renamedBy = ENTRY_AS)
		@Supplies(START_VARIABLE)
		@Supplies(END_VARIABLE)
		PolymorphicConfiguration<? extends MoveHandler> getOnMove();

		/**
		 * Write-back expression applied when the user resizes an event. Without it, resizing is
		 * disabled.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, the business object of the event as the
		 * variable {@value #DEFAULT_ENTRY_AS} (or by the name given with {@value #ENTRY_AS}), and its
		 * new end as the variable {@value #END_VARIABLE}.
		 * </p>
		 *
		 * <p>
		 * For an all-day event given by days, i.e. whose start or end was midnight in the system time
		 * zone, the new end is a day as well, see {@link EventConfig#getAllDay()}.
		 * </p>
		 */
		@Name(ON_RESIZE)
		@Supplies(value = DEFAULT_ENTRY_AS, renamedBy = ENTRY_AS)
		@Supplies(END_VARIABLE)
		PolymorphicConfiguration<? extends ResizeHandler> getOnResize();

		/**
		 * Write-back expression applied when the user selects an empty slot and confirms the title
		 * typed into the calendar, returning the created business object. Without it, creation is
		 * disabled.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by their {@code as} names, the start and end of the selected slot as the
		 * variables {@value #START_VARIABLE} and {@value #END_VARIABLE}, whether the slot spans whole
		 * days as {@value #ALL_DAY_VARIABLE}, and the typed title as {@value #TITLE_VARIABLE}.
		 * </p>
		 *
		 * <p>
		 * The start and the end of a slot spanning whole days are days, i.e. midnight in the system
		 * time zone: the values an attribute of type <code>tl.core:Date</code> stores. The end is the
		 * day after the last one of the slot.
		 * </p>
		 */
		@Name(ON_CREATE)
		@Supplies(START_VARIABLE)
		@Supplies(END_VARIABLE)
		@Supplies(ALL_DAY_VARIABLE)
		@Supplies(TITLE_VARIABLE)
		PolymorphicConfiguration<? extends CreateHandler> getOnCreate();

		/**
		 * The function writing back a calendar entry the user moved.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the entry, its new start
		 * and end and the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface MoveHandler {

			/**
			 * Stores the new time of the given entry.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param entry
			 *        The business object of the moved event.
			 * @param start
			 *        The new start of the event.
			 * @param end
			 *        The new end of the event.
			 * @return The result of the function, which the calendar does not use.
			 */
			Object move(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object entry, Date start,
					Date end);

		}

		/**
		 * The function writing back a calendar entry the user resized.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the entry, its new end and
		 * the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface ResizeHandler {

			/**
			 * Stores the new end of the given entry.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param entry
			 *        The business object of the resized event.
			 * @param end
			 *        The new end of the event.
			 * @return The result of the function, which the calendar does not use.
			 */
			Object resize(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object entry, Date end);

		}

		/**
		 * The function creating the business object of a calendar entry for a slot the user
		 * selected.
		 *
		 * <p>
		 * Implemented by a TL-Script, the function is an expression using the slot, the typed title
		 * and the inputs as variables, see {@link InputEnvironment}.
		 * </p>
		 */
		@FunctionalInterface
		interface CreateHandler {

			/**
			 * Creates the business object of an event in the given slot.
			 *
			 * @param inputs
			 *        The current values of the inputs.
			 * @param start
			 *        The start of the selected slot.
			 * @param end
			 *        The end of the selected slot.
			 * @param allDay
			 *        Whether the slot spans whole days.
			 * @param title
			 *        The title the user typed.
			 * @return The created business object, {@code null} if none was created.
			 */
			Object create(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Date start, Date end,
					boolean allDay, String title);

		}
	}

	/**
	 * The per-field expressions deriving a calendar event from a business object.
	 *
	 * <p>
	 * Each expression sees the values of the calendar's {@link Config#getInputs() inputs} as
	 * variables named after their channels, or by their {@code as} names, and the business object
	 * as the variable {@value Config#DEFAULT_ENTRY_AS}, or by the name the calendar gives it with
	 * {@value Config#ENTRY_AS}:
	 * </p>
	 *
	 * <pre>
	 * &lt;start&gt;$entry.get(`my:Appointment#start`)&lt;/start&gt;
	 * </pre>
	 */
	public interface EventConfig extends ConfigPart {

		/** Configuration name for {@link #getStart()}. */
		String START = "start";

		/** Configuration name for {@link #getEnd()}. */
		String END = "end";

		/** Configuration name for {@link #getAllDay()}. */
		String ALL_DAY = "all-day";

		/** Configuration name for {@link #getTitle()}. */
		String TITLE = "title";

		/** Configuration name for {@link #getTooltip()}. */
		String TOOLTIP = "tooltip";

		/** Configuration name for {@link #getCategory()}. */
		String CATEGORY = "category";

		/** Configuration name for {@link #getColor()}. */
		String COLOR = "color";

		/** Configuration name for {@link #getMovable()}. */
		String MOVABLE = "movable";

		/** Configuration name for {@link #getResizable()}. */
		String RESIZABLE = "resizable";

		/**
		 * Expression computing the event's start time (a date), required. For the start of an all-day
		 * event, see {@link #getAllDay()}.
		 */
		@Name(START)
		@Mandatory
		@NonNullable
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getStart();

		/**
		 * Expression computing the event's end time (a date). Without it, events last one hour. For the
		 * end of an all-day event, see {@link #getAllDay()}.
		 */
		@Name(END)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getEnd();

		/**
		 * Expression computing whether the event spans whole days. Without it, events are timed.
		 *
		 * <p>
		 * A start or an end of an all-day event that is a day, i.e. midnight in the system time zone as
		 * stored by an attribute of type <code>tl.core:Date</code>, is this day for every user,
		 * whatever the time zone of the user is. Any other start or end is a point in time and is shown
		 * on the day it falls on in the time zone of the user. The event ends before the day that its
		 * end names.
		 * </p>
		 */
		@Name(ALL_DAY)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getAllDay();

		/**
		 * Expression computing the event's title.
		 */
		@Name(TITLE)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getTitle();

		/**
		 * Expression computing the event's hover tooltip.
		 */
		@Name(TOOLTIP)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getTooltip();

		/**
		 * Expression computing the event's category key, which selects its color.
		 */
		@Name(CATEGORY)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getCategory();

		/**
		 * Expression computing the event's CSS color, taking precedence over the color that the
		 * category key selects. A value of the model type <code>tl.util:Color</code> is accepted
		 * directly.
		 */
		@Name(COLOR)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getColor();

		/**
		 * Expression computing whether the event may be moved. Without it, events are movable.
		 */
		@Name(MOVABLE)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getMovable();

		/**
		 * Expression computing whether the event may be resized. Without it, events are resizable.
		 */
		@Name(RESIZABLE)
		@Supplies(value = Config.DEFAULT_ENTRY_AS, renamedBy = Config.ENTRY_AS)
		PolymorphicConfiguration<? extends ItemFunction> getResizable();
	}

	private final Config _config;

	private final Function<Object[], Object> _objectsExecutor;

	private final EventExprs _eventExprs;

	private final RowFunction<Boolean> _selectable;

	private final Config.MoveHandler _onMove;

	private final Config.ResizeHandler _onResize;

	private final Config.CreateHandler _onCreate;

	/**
	 * Creates a {@link CalendarElement} from configuration.
	 */
	@CalledByReflection
	public CalendarElement(InstantiationContext context, Config config) {
		_config = config;
		_objectsExecutor = ChannelInputs.evaluator(config.getInputs(), context.getInstance(config.getObjects()));

		EventConfig event = config.getEvent();
		_eventExprs = new EventExprs(
			context.getInstance(event.getStart()),
			context.getInstance(event.getEnd()),
			context.getInstance(event.getAllDay()),
			context.getInstance(event.getTitle()),
			context.getInstance(event.getTooltip()),
			context.getInstance(event.getCategory()),
			context.getInstance(event.getColor()),
			context.getInstance(event.getMovable()),
			context.getInstance(event.getResizable()));

		_selectable = RowFunction.selectable(context, config, Config.SELECTABLE);
		_onMove = context.getInstance(config.getOnMove());
		_onResize = context.getInstance(config.getOnResize());
		_onCreate = context.getInstance(config.getOnCreate());
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		List<ViewChannel> inputChannels = ChannelInputs.resolve(context, _config.getInputs());
		DisplayedInputs displayedInputs = DisplayedInputs.of(inputChannels);
		Collection<?> objects = executeObjectsQuery(_objectsExecutor, ChannelInputs.arguments(inputChannels));

		ExpressionCalendarModel model =
			new ExpressionCalendarModel(_config.getInputs(), inputChannels, objects, _eventExprs, _onMove, _onResize,
				_onCreate);

		CalendarViewControl control = new CalendarViewControl(context, model);
		Granularity granularity = _config.getGranularity();
		control.setGranularity(granularity != null ? granularity : Granularity.WEEK);
		control.setEditable(_config.isEditable());
		control.setWorkingHours(_config.getDayStartHour(), _config.getDayEndHour());
		control.setCssClass(_config.getCssClass());

		Predicate<Object> selectable = RowFunction.selectable(_selectable.bind(inputChannels));
		if (selectable != null) {
			// An object of another display is not the calendar's to refuse, and the condition is not
			// made for it.
			control.setSelectable(object -> !model.hasObject(object) || selectable.test(object));
		}

		CalendarSelectionBinding selectionBinding;
		ChannelRef selectionRef = _config.getSelection();
		if (selectionRef != null) {
			selectionBinding = new CalendarSelectionBinding(control, context.resolveChannel(selectionRef));
			control.addCleanupAction(selectionBinding::dispose);
		} else {
			selectionBinding = null;
		}

		// Refresh the objects when observed objects change or an input channel changes.
		Function<Object[], Object> objectsExecutor = _objectsExecutor;
		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			new ArrayList<Object>(objects),
			args -> new ArrayList<>(executeObjectsQuery(objectsExecutor, args)),
			ObservedTypes.resolve(_config.getObservedTypes()),
			inputChannels,
			elements -> {
				model.setObjects(elements);
				if (selectionBinding != null) {
					selectionBinding.refreshed();
				} else if (control.isLocked(control.getSelectedBusinessObject())) {
					control.setSelectedBusinessObject(null);
				}
			})
				.withDisplayedInputs(displayedInputs);
		// Observe the model only while the calendar is displayed: a calendar that is not attached - the
		// inactive child of a tab bar, a page nobody looks at - must not react to model changes.
		control.addAttachListener(() -> observer.attach(context.getModelScope()));
		control.addDetachListener(observer::detach);

		// Publish the displayed interval to the range channels. Registered after the observer's attach
		// listener (both fire on attach, in registration order) so that seeding the channels triggers the
		// already-attached observer to load the displayed window's events.
		ChannelRef rangeStartRef = _config.getRangeStart();
		ChannelRef rangeEndRef = _config.getRangeEnd();
		if (rangeStartRef != null && rangeEndRef != null) {
			ViewChannel rangeStartChannel = context.resolveChannel(rangeStartRef);
			ViewChannel rangeEndChannel = context.resolveChannel(rangeEndRef);
			control.addAttachListener(() -> control.setRangeListener((from, to) -> {
				rangeStartChannel.set(from);
				rangeEndChannel.set(to);
			}));
			control.addDetachListener(() -> control.setRangeListener(null));
		}

		return control;
	}

	private static Collection<?> executeObjectsQuery(Function<Object[], Object> objectsExecutor,
			Object[] channelValues) {
		// A denied read shows no objects, see InputScript.valueOrNone(...).
		Object result = InputScript.valueOrNone(() -> objectsExecutor.apply(channelValues));
		if (result instanceof Collection<?> collection) {
			return collection;
		}
		return result == null ? Collections.emptyList() : Collections.singletonList(result);
	}

}
