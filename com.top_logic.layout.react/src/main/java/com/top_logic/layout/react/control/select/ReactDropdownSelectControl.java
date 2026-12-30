/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.select;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SelectFieldModel.SelectOptionsListener;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.ReactImages;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.TooltipProvider;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.ReactValueColor;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.form.ModelDisplay;
import com.top_logic.layout.react.control.form.OwnerDependentDisplay;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.identity.ObjectIdIndex;
import com.top_logic.layout.react.control.identity.ObjectIdentities;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.navigation.ObjectNavigator;
import com.top_logic.layout.react.scripting.ReactOptionScope;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.scripting.recorder.ref.ContextDependent;
import com.top_logic.layout.scripting.recorder.ref.ModelName;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.model.listen.ObservedObjects;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * A {@link ReactFormFieldControl} editing a value that is picked from a set of options.
 *
 * <p>
 * One control serves every {@link SelectDisplay shape} the options are offered in - a list that
 * opens on demand and filters as the user types, a button opening such a list, a cloud of toggles, a
 * bar of segments, or a group of radio buttons or checkboxes. All of them hold the same option index, exchange the same value,
 * and present an option by the same descriptor; they differ in the React component drawing them and in when they are handed the
 * option list: a list that opens on demand fetches it on first open through the
 * {@link #CMD_LOAD_OPTIONS} command, while a shape {@link SelectDisplay#showsAllOptions() showing
 * every option} is handed it right away.
 * </p>
 *
 * <p>
 * Supports single and multi-selection, chip/tag display for selected values, and image-rich option
 * rendering.
 * </p>
 *
 * <p>
 * Extends {@link ReactFormFieldControl} to automatically observe model changes (value, editability,
 * mandatory, visibility, errors) and push incremental patches to the client via SSE.
 * </p>
 *
 * <p>
 * A list that opens on demand can {@link #setFreeEntry(Function) accept free entry}: besides
 * choosing an option, the user enters a text with the {@link EnterTextArguments#COMMAND} command,
 * which becomes the value of the field or a value created from it.
 * </p>
 *
 * <p>
 * The options can be {@link #setGroupBy(Function) shown in groups} under a common heading, in
 * every shape.
 * </p>
 *
 * <p>
 * A field that only displays its value offers each selected object as a link to the place the
 * application displays it at, so a reference read in a form or a table cell leads to what it refers
 * to.
 * </p>
 *
 * <p>
 * Every option explains itself in a tooltip the client fetches on demand, under the key
 * {@link #OPTION_TOOLTIP_PREFIX} followed by the option's id, see
 * {@link #getTooltipContent(String)}.
 * </p>
 */
public class ReactDropdownSelectControl extends ReactFormFieldControl
		implements TooltipProvider, OwnerDependentDisplay {

	/**
	 * The React component drawing a list that opens on demand, opened from the field or, in the
	 * shape {@link SelectDisplay#BUTTON}, from a button.
	 */
	private static final String MODULE_DROPDOWN = "TLDropdownSelect";

	/** The React component drawing every option as a toggle of its own. */
	private static final String MODULE_CHIPS = "TLOptionChips";

	/** The React component drawing the options as the segments of one bar. */
	private static final String MODULE_SEGMENTED = "TLSegmentedChoice";

	/** The React component drawing every option as a radio button or a checkbox. */
	private static final String MODULE_RADIO = "TLChoiceGroup";

	// Command names.

	/** The command the client sends to fetch the options when the dropdown opens. */
	public static final String CMD_LOAD_OPTIONS = "loadOptions";

	/** Command sent when the user follows the link of a displayed option. */
	private static final String CMD_GOTO = "goto";

	/**
	 * Prefix of the {@link #getTooltipContent(String) tooltip key} of an option, followed by the
	 * {@link com.top_logic.layout.react.state.DropdownSelectState.Option#VALUE__PROP id} of the
	 * option.
	 */
	public static final String OPTION_TOOLTIP_PREFIX = "option:";

	/**
	 * Argument of {@link #CMD_GOTO}: the
	 * {@link com.top_logic.layout.react.state.DropdownSelectState.Option#VALUE__PROP} of the option
	 * to display.
	 */
	private static final String ARG_OPTION = "option";

	private final SelectFieldModel _selectModel;

	private final LabelProvider _labelProvider;

	private final Comparator<?> _optionComparator;

	private final Comparator<?> _valueComparator;

	private final boolean _customOrder;

	private final SelectDisplay _display;

	private final Orientation _orientation;

	private boolean _filter = true;

	/**
	 * Computes the group value of an option, {@code null} while the options are not grouped.
	 *
	 * @see #setGroupBy(Function)
	 */
	private Function<Object, ?> _groupOf;

	/**
	 * Converts a text the user entered into the value it stands for, {@code null} while the field
	 * accepts no free entry.
	 *
	 * @see #setFreeEntry(Function)
	 */
	private Function<String, ?> _textToValue;

	/**
	 * The values {@link #_textToValue} created from the texts the user entered into this field, in
	 * the order they were created.
	 *
	 * <p>
	 * They are offered like options while the field holds them, so a text entered once more chooses
	 * the value created the first time instead of creating another one. A value taken out of the
	 * selection again is offered no longer: it was never stored, and the options show the values
	 * the field can be set to, not the typing that led to the current value.
	 * </p>
	 */
	private final List<Object> _enteredValues = new ArrayList<>();

	/**
	 * The ids the options and the elements of the value are displayed under.
	 *
	 * <p>
	 * An option keeps its id while it is an option or an element of the value, across every
	 * {@link #publishOptions() load} of the option list. An option gets its id when it is first
	 * described to the client or addressed by its key, so an option list that is never opened
	 * allocates ids for the value only.
	 * </p>
	 *
	 * <p>
	 * Options are looked up by {@link Object#equals(Object)}, as the field's value is compared with
	 * its options everywhere else: a value that is equal to an option, but not the same instance (a
	 * string read from a channel, a number parsed from a configuration), is the selection of that
	 * option.
	 * </p>
	 */
	private final ObjectIdIndex _optionIds;

	/**
	 * The {@link #objectIdentities() identities} of the options, over {@link #_optionIds}.
	 */
	private final ObjectIdentities _identities = new OptionIdentities();

	/**
	 * Guard flag to suppress the value changed listener when the change originates from the client
	 * via {@link #handleValueChanged(SelectValueArguments)}.
	 */
	private boolean _updatingFromClient;

	/**
	 * The objects the field displays as its value, observed while the field is displayed.
	 *
	 * <p>
	 * A selected object is displayed by its label, so editing that object elsewhere must reach the
	 * field: the observation follows the value and refreshes the descriptors the client shows.
	 * </p>
	 */
	private final ObservedObjects _displayedObjects = new ObservedObjects(event -> refreshDisplay());

	/**
	 * Reads what is displayed of the options and the value.
	 *
	 * @see #setModelDisplay(ModelDisplay)
	 */
	private ModelDisplay _modelDisplay;

	/** Describes the value and sends the description to the client. */
	private Runnable _valueUpdate;

	/**
	 * Builds the option list and sends it to the client while {@link #_optionsRequested}, tells the
	 * client otherwise that the list it holds is outdated.
	 */
	private Runnable _optionsUpdate;

	/** Formats the {@link #_fallbackValue} and sends its text to the client. */
	private Runnable _fallbackUpdate;

	/**
	 * Whether the {@link #_optionsUpdate} builds the option list. A list that opens on demand is
	 * built only on request, so that a change of an option merely outdates it.
	 */
	private boolean _optionsRequested;

	/** Whether the client holds the current option list. */
	private boolean _optionsLoaded;

	/**
	 * The options last sent to the client in the order they are sent in, {@code null} before an
	 * option list is sent.
	 *
	 * <p>
	 * The {@link DropdownSelectState#GROUPS__PROP groups} cover these options and the chosen
	 * values, see {@link #groupsOf(List, List)}.
	 * </p>
	 */
	private List<?> _sentOptions;

	/**
	 * The descriptors of the {@link #_sentOptions}, in the same order.
	 */
	private List<Map<String, Object>> _sentOptionDescriptors;

	/**
	 * The groups last sent to the client, {@code null} where the options are not grouped.
	 */
	private List<OptionGroups.Group> _sentGroups;

	/** The inherited value shown while the field holds none, {@code null} for none. */
	private Object _fallbackValue;

	/** Whether a text for the {@link #_fallbackValue} is shown. */
	private boolean _fallbackShown;

	/**
	 * Creates a new {@link ReactDropdownSelectControl}.
	 *
	 * @param context
	 *        The {@link ReactContext} for ID allocation and SSE registration.
	 * @param model
	 *        The {@link SelectFieldModel} providing value, options, editability, and validation.
	 * @param labelProvider
	 *        Provider for option labels. If the provider also implements
	 *        {@link ResourceProvider}, option images are included.
	 * @param optionComparator
	 *        Comparator for sorting options in the dropdown. Pass {@code null} for natural order.
	 * @param customOrder
	 *        Whether the user can reorder selected values (drag chips to reorder).
	 * @see #ReactDropdownSelectControl(ReactContext, SelectFieldModel, LabelProvider, Comparator,
	 *      boolean, SelectDisplay)
	 */
	public ReactDropdownSelectControl(ReactContext context, SelectFieldModel model,
			LabelProvider labelProvider, Comparator<?> optionComparator, boolean customOrder) {
		this(context, model, labelProvider, optionComparator, customOrder, SelectDisplay.DROPDOWN);
	}

	/**
	 * Creates a {@link ReactDropdownSelectControl} offering its options in the given shape, laid
	 * out one below the other where the shape is {@link SelectDisplay#RADIO}.
	 *
	 * @param display
	 *        The shape the options are offered in, see {@link #getDisplay()}.
	 * @see #ReactDropdownSelectControl(ReactContext, SelectFieldModel, LabelProvider, Comparator,
	 *      boolean, SelectDisplay, Orientation)
	 */
	public ReactDropdownSelectControl(ReactContext context, SelectFieldModel model,
			LabelProvider labelProvider, Comparator<?> optionComparator, boolean customOrder,
			SelectDisplay display) {
		this(context, model, labelProvider, optionComparator, customOrder, display, Orientation.VERTICAL);
	}

	/**
	 * Creates a {@link ReactDropdownSelectControl} offering its options in the given shape and
	 * direction, showing the selected values in the order of the options.
	 *
	 * @param optionComparator
	 *        Comparator for sorting the options and the selected values.
	 * @see #ReactDropdownSelectControl(ReactContext, SelectFieldModel, LabelProvider, Comparator,
	 *      Comparator, boolean, SelectDisplay, Orientation)
	 */
	public ReactDropdownSelectControl(ReactContext context, SelectFieldModel model,
			LabelProvider labelProvider, Comparator<?> optionComparator, boolean customOrder,
			SelectDisplay display, Orientation orientation) {
		this(context, model, labelProvider, optionComparator, optionComparator, customOrder, display, orientation);
	}

	/**
	 * Creates a {@link ReactDropdownSelectControl} offering its options in the given shape and
	 * direction.
	 *
	 * @param context
	 *        The {@link ReactContext} for ID allocation and SSE registration.
	 * @param model
	 *        The {@link SelectFieldModel} providing value, options, editability, and validation.
	 * @param labelProvider
	 *        Provider for option labels. If the provider also implements
	 *        {@link ResourceProvider}, option images are included.
	 * @param optionComparator
	 *        Comparator for sorting options. Pass {@code null} for natural order.
	 * @param valueComparator
	 *        Comparator for sorting the selected values for display, unless the user arranges them.
	 *        The value of the field keeps its order. Pass {@code null} to show the values as the
	 *        field holds them.
	 * @param customOrder
	 *        Whether the user can reorder selected values (drag chips to reorder).
	 * @param display
	 *        The shape the options are offered in, see {@link #getDisplay()}.
	 * @param orientation
	 *        The direction the options are laid out in, see {@link #getOrientation()}.
	 */
	public ReactDropdownSelectControl(ReactContext context, SelectFieldModel model,
			LabelProvider labelProvider, Comparator<?> optionComparator, Comparator<?> valueComparator,
			boolean customOrder, SelectDisplay display, Orientation orientation) {
		super(context, model, module(display.controlShape()));
		_optionIds = new ObjectIdIndex(context::allocateId);
		_selectModel = model;
		_labelProvider = labelProvider;
		_optionComparator = optionComparator;
		_valueComparator = valueComparator;
		_customOrder = customOrder;
		_display = display.controlShape();
		_orientation = orientation;
		_optionsRequested = display.showsAllOptions();
		bindDisplay(ModelDisplay.ofField(model));
		initSelectState();
		_displayedObjects.observeValue(model.getValue());
		addAttachListener(() -> _displayedObjects.attach(modelScope()));
		addDetachListener(_displayedObjects::detach);

		// The options may be computed from other values the user edits alongside this field.
		SelectOptionsListener optionsListener = (source, newOptions) -> invalidateOptions();
		addAttachListener(() -> _selectModel.addOptionsListener(optionsListener));
		addDetachListener(() -> _selectModel.removeOptionsListener(optionsListener));
	}

	/**
	 * Sets how the control reads what it displays of its options and its value - their labels, their
	 * images and their order by label -, and how it follows the changes of what it has read.
	 *
	 * <p>
	 * To be set once, when the control is created. By default, the field decides, see
	 * {@link ModelDisplay#ofField(FieldModel)}. In any case, the display follows the commits changing
	 * the objects of the value.
	 * </p>
	 */
	public void setModelDisplay(ModelDisplay modelDisplay) {
		bindDisplay(modelDisplay);
		updateValueState();
		invalidateOptions();
	}

	private void bindDisplay(ModelDisplay modelDisplay) {
		_modelDisplay = modelDisplay;
		_valueUpdate = modelDisplay.observe(this, this::describeValue, this::showValue);
		_optionsUpdate = modelDisplay.observe(this, this::describeOptions, this::showOptions);
		_fallbackUpdate = modelDisplay.observe(this, this::describeFallback, this::showFallback);
	}

	/**
	 * The React component drawing the given shape.
	 */
	private static String module(SelectDisplay display) {
		switch (display) {
			case CHIPS:
				return MODULE_CHIPS;
			case SEGMENTED:
				return MODULE_SEGMENTED;
			case RADIO:
				return MODULE_RADIO;
			case DROPDOWN:
			case BUTTON:
			default:
				return MODULE_DROPDOWN;
		}
	}

	/**
	 * The shape the options are offered in, the {@link SelectDisplay#controlShape() shape of a
	 * select control} for the one given.
	 */
	public SelectDisplay getDisplay() {
		return _display;
	}

	/**
	 * The direction the options are laid out in: one below the other, or side by side and wrapping
	 * onto further lines.
	 *
	 * <p>
	 * The shape {@link SelectDisplay#RADIO} lays its options out in this direction. Where the
	 * options are {@link #setGroupBy(Function) grouped}, the shapes {@link SelectDisplay#RADIO},
	 * {@link SelectDisplay#CHIPS} and {@link SelectDisplay#SEGMENTED} lay the blocks of the groups
	 * out in it. The list opening on demand ignores it.
	 * </p>
	 */
	public Orientation getOrientation() {
		return _orientation;
	}

	/**
	 * Whether the list that opens on demand offers an input to filter its options by.
	 *
	 * <p>
	 * Without the input, the open list is operated by the keyboard alone: the arrow keys move
	 * through the options, and typing the beginning of a label jumps to the option it starts. That
	 * suits a short list whose labels the user knows, such as yes and no. Only the shapes that
	 * {@link SelectDisplay#opensList() open a list} offer the input; the other shapes ignore it.
	 * </p>
	 *
	 * @see #setFilter(boolean)
	 */
	public boolean hasFilter() {
		return _filter;
	}

	/**
	 * Sets whether the list that opens on demand offers an input to filter its options by.
	 *
	 * @see #hasFilter()
	 */
	public void setFilter(boolean filter) {
		_filter = filter;
		putState(DropdownSelectState.NO_FILTER__PROP, Boolean.valueOf(!filter));
	}

	/**
	 * Whether the options are shown in groups.
	 *
	 * @see #setGroupBy(Function)
	 */
	public boolean hasGroups() {
		return _groupOf != null;
	}

	/**
	 * Sets how the options are divided into groups shown under a common heading.
	 *
	 * <p>
	 * The given function computes for an option the value of its group, see {@link OptionGroups}:
	 * the heading of a group is the label of its value, the options without group value form the
	 * last group, which has no heading. Within a group, the options keep their order. The groups
	 * are sorted by their headings where the options are sorted by their labels, and follow the
	 * order of their first option otherwise. The groups are computed anew with every build of the
	 * option list, so they follow the options.
	 * </p>
	 *
	 * <p>
	 * The client receives the options of a group next to each other, each naming its group by
	 * {@link com.top_logic.layout.react.state.DropdownSelectState.Option#GROUP__PROP}, an index into
	 * the {@link DropdownSelectState#GROUPS__PROP groups}. The chosen values name their group the
	 * same way, in the same list: it covers the options the client holds and the chosen values
	 * together, see {@link #groupsOf(List, List)}. So a field shows its value group by group, also
	 * where it only displays it, and an option the client copies into the value keeps its group.
	 * </p>
	 *
	 * @param groupOf
	 *        Computes the group value of an option. {@code null} to show the options without
	 *        groups.
	 */
	public void setGroupBy(Function<Object, ?> groupOf) {
		_groupOf = groupOf;
		updateValueState();
		invalidateOptions();
	}

	/**
	 * Sets the icon of the button the shape {@link SelectDisplay#BUTTON} shows.
	 *
	 * <p>
	 * The icon says what picking an option does, e.g. a plus for adding an entry of the picked
	 * type; the field's label is the tooltip and accessible name of the button. The other shapes
	 * show no button and ignore the icon.
	 * </p>
	 *
	 * @param image
	 *        The icon, {@code null} for the icon for adding an entry.
	 */
	public void setButtonImage(ThemeImage image) {
		putState(DropdownSelectState.BUTTON_IMAGE__PROP, ReactImages.encode(getReactContext(), image));
	}

	/**
	 * Sets whether the button the shape {@link SelectDisplay#BUTTON} shows carries the label of the
	 * field (see {@link #setLabel(String)}) beside its icon.
	 *
	 * <p>
	 * A button standing among the command buttons of a toolbar - the one adding rows to a table, say -
	 * is drawn like the buttons beside it. By default, the button shows its icon only. The other
	 * shapes show no button and ignore the setting.
	 * </p>
	 */
	public void setButtonLabelShown(boolean shown) {
		putState(DropdownSelectState.BUTTON_LABEL_SHOWN__PROP, Boolean.valueOf(shown));
	}

	/**
	 * Whether the user may enter a text that is no option, which then becomes the value of the
	 * field.
	 *
	 * @see #setFreeEntry(Function)
	 */
	public boolean hasFreeEntry() {
		return _textToValue != null;
	}

	/**
	 * Sets whether and how the user may enter a text that is no option.
	 *
	 * <p>
	 * With free entry, the user either chooses an option or enters a text, which the client sends
	 * with the {@link EnterTextArguments#COMMAND} command. The entered text is trimmed; an empty
	 * text leaves the value alone. A text that matches the label of an option, of a value of the field,
	 * or of a value created before from an entered text, ignoring case, chooses that value. Any
	 * other text is converted by the given function, and its result is chosen: it replaces the
	 * value of a field holding one value and is added to the values of a field holding several.
	 * </p>
	 *
	 * <p>
	 * The function may refuse a text by throwing a {@link TopLogicException}. The text is then
	 * {@link FieldModel#rejectInput(ResKey, Object) rejected} like a text that is no number in a number
	 * field: the value of the field stays as it is, the field has the message as its error and
	 * shows the text until the user enters another one - an empty text is enough -, chooses an option,
	 * or empties the field. A {@code null} result leaves the value unchanged without an error.
	 * </p>
	 *
	 * <p>
	 * Only the shapes that {@link SelectDisplay#opensList() open a list} offer an input to enter a
	 * text into; the other shapes ignore the setting.
	 * </p>
	 *
	 * @param textToValue
	 *        Converts an entered text into the value it stands for, e.g. the text itself for a
	 *        field holding texts, or a new object named by the text. {@code null} to accept only a
	 *        choice among the options.
	 */
	public void setFreeEntry(Function<String, ?> textToValue) {
		_textToValue = textToValue;
		putState(DropdownSelectState.FREE_ENTRY__PROP, Boolean.valueOf(textToValue != null));
	}

	/**
	 * The label of the choice of no value in the given shape.
	 *
	 * <p>
	 * A group of radio buttons offers it as an option of its own, labelled by what it means. The
	 * other shapes show it where the field holds no value, inviting the user to choose one.
	 * </p>
	 */
	private static ResKey emptyOptionLabel(SelectDisplay display) {
		return display == SelectDisplay.RADIO
			? com.top_logic.layout.form.I18NConstants.VALUE_NONE
			: I18NConstants.JS_DROPDOWN_SELECT_EMPTY;
	}

	/**
	 * Re-describes the displayed value after one of the objects it consists of, or the object
	 * holding it, has changed.
	 *
	 * <p>
	 * The option list carries the labels of those objects as well, so it goes stale with them, see
	 * {@link #invalidateOptions()}.
	 * </p>
	 *
	 * <p>
	 * While one of the displayed objects is deleted, the display of the value is left alone, see
	 * {@link #describeValue()}.
	 * </p>
	 */
	private void refreshDisplay() {
		if (ModelDisplay.isDeleted(_displayedObjects.observedObjects())) {
			return;
		}
		Object tx = beginUpdate();
		updateValueState();
		invalidateOptions();
		commitUpdate(tx);
	}

	/**
	 * Describes the value, the options and the inherited value again: the owner may be edited in
	 * another state than before, and so may be the objects displayed.
	 */
	@Override
	public void ownerChanged(Object owner) {
		refreshDisplay();
		if (_fallbackValue != null) {
			_fallbackUpdate.run();
		}
	}

	/**
	 * Whether the given value must be shown masked: a business object the current user may not
	 * discover.
	 *
	 * <p>
	 * A field holds the unfiltered value of a reference, so it may contain such objects. Their
	 * identity - label, image, color, link - is not sent to the client: the field shows the
	 * placeholder {@link com.top_logic.model.security.I18NConstants#MASKED_VALUE} instead, keeps the
	 * object at its place in the value, and writes it back unchanged unless the user removes it.
	 * </p>
	 *
	 * @param option
	 *        The value to check, may be {@code null}.
	 * @see DiscoverRight#isMasked(Object)
	 */
	public static boolean isMasked(Object option) {
		return DiscoverRight.isMasked(option);
	}

	/**
	 * Initializes select-specific state that is not covered by
	 * {@link ReactFormFieldControl#ReactFormFieldControl(ReactContext, FieldModel, String)}.
	 */
	private void initSelectState() {
		Resources resources = Resources.getInstance();

		updateValueState();
		putState(DropdownSelectState.MULTI_SELECT__PROP, _selectModel.isMultiple());
		putState(DropdownSelectState.CUSTOM_ORDER__PROP, _customOrder);
		putState(DropdownSelectState.EMPTY_OPTION_LABEL__PROP, resources.getString(emptyOptionLabel(_display)));
		if (_display != SelectDisplay.DROPDOWN) {
			putState(DropdownSelectState.DISPLAY__PROP, _display.getExternalName());
		}
		if (_display != SelectDisplay.DROPDOWN && _orientation == Orientation.HORIZONTAL) {
			putState(DropdownSelectState.ORIENTATION__PROP,
				DropdownSelectState.Orientation.HORIZONTAL.protocolName());
		}
		invalidateOptions();
		showRejectedInput();
	}

	/**
	 * Brings the option list the client holds up to date.
	 *
	 * <p>
	 * A display {@link SelectDisplay#showsAllOptions() showing every option} is handed the current
	 * list, having nothing to open at which it could ask for it. A list that opens on demand is
	 * told that what it holds is outdated and asks for the list again the next time it is opened,
	 * so an option list that is expensive to build is built only where it is read.
	 * </p>
	 */
	private void invalidateOptions() {
		if (_display.showsAllOptions()) {
			publishOptions();
		} else {
			_optionsUpdate.run();
		}
	}

	/**
	 * Sends the current option list to the client, reporting a failure to build it rather than
	 * throwing.
	 *
	 * @return Whether the list could be built.
	 */
	private boolean publishOptions() {
		_optionsRequested = true;
		try {
			_optionsUpdate.run();
		} finally {
			_optionsRequested = _display.showsAllOptions();
		}
		return _optionsLoaded;
	}

	/**
	 * Builds the option list and indexes it.
	 *
	 * <p>
	 * An option or value element indexed before keeps its id; one that is neither an option nor
	 * an element of the value any more loses it.
	 * </p>
	 *
	 * @return The descriptors of the options, {@code null} if the list is not
	 *         {@link #_optionsRequested requested} or cannot be built.
	 */
	private OptionList describeOptions() {
		if (!_optionsRequested) {
			return null;
		}
		try {
			List<?> options = sortedOptions();
			List<?> values = selection();
			List<OptionGroups.Group> groups = groupsOf(options, values);
			if (groups != null) {
				options = groupedOptions(options, groups);
			}
			List<Object> indexed = new ArrayList<>(options);
			indexed.addAll(values);
			_optionIds.setObjects(indexed);
			return buildOptionList(options, groups);
		} catch (Exception ex) {
			Logger.error("Failed to load the options of a select field.", ex, this);
			return null;
		}
	}

	/**
	 * The given options, ordered group by group.
	 */
	private static List<Object> groupedOptions(List<?> options, List<OptionGroups.Group> groups) {
		Set<Object> offered = new HashSet<>(options);
		List<Object> result = new ArrayList<>(options.size());
		for (Object member : OptionGroups.options(groups)) {
			if (offered.remove(member)) {
				result.add(member);
			}
		}
		return result;
	}

	/**
	 * The groups the given options and values are shown in, as they are sent in
	 * {@link DropdownSelectState#GROUPS__PROP}.
	 *
	 * <p>
	 * One list covers both, so an option and a chosen value of the same group name the same
	 * group: the options, followed by the values that are no options, are divided by
	 * {@link OptionGroups#group(java.util.Collection, Function, LabelProvider, boolean)}.
	 * </p>
	 *
	 * @param options
	 *        The options the client holds, empty while it holds none.
	 * @param values
	 *        The chosen values.
	 * @return The groups, {@code null} where the options are not grouped.
	 */
	private List<OptionGroups.Group> groupsOf(List<?> options, List<?> values) {
		if (_groupOf == null) {
			return null;
		}
		Set<Object> members = new LinkedHashSet<>(options);
		members.addAll(values);
		return OptionGroups.group(members, _groupOf, OptionGroups.headings(),
			OptionGroups.sortsByLabel(_optionComparator));
	}

	/**
	 * The index of the group of every option and value of the given groups.
	 */
	private static Map<Object, Integer> groupIndex(List<OptionGroups.Group> groups) {
		Map<Object, Integer> result = new HashMap<>();
		for (int n = 0, cnt = groups.size(); n < cnt; n++) {
			Integer index = Integer.valueOf(n);
			for (Object member : groups.get(n).options()) {
				result.put(member, index);
			}
		}
		return result;
	}

	/**
	 * The descriptors of the given groups, see {@link DropdownSelectState#GROUPS__PROP}.
	 */
	private static List<Map<String, Object>> describeGroups(List<OptionGroups.Group> groups) {
		List<Map<String, Object>> result = new ArrayList<>(groups.size());
		for (OptionGroups.Group group : groups) {
			Map<String, Object> descriptor = new HashMap<>();
			if (group.heading() != null) {
				descriptor.put(DropdownSelectState.OptionGroup.LABEL__PROP, group.heading());
			}
			result.add(descriptor);
		}
		return result;
	}

	/**
	 * Whether the given groups are shown alike: the same group values with the same headings in
	 * the same order.
	 */
	private static boolean sameGroups(List<OptionGroups.Group> left, List<OptionGroups.Group> right) {
		if (left == null || right == null) {
			return left == right;
		}
		if (left.size() != right.size()) {
			return false;
		}
		for (int n = 0, cnt = left.size(); n < cnt; n++) {
			OptionGroups.Group l = left.get(n);
			OptionGroups.Group r = right.get(n);
			if (!Objects.equals(l.value(), r.value()) || !Objects.equals(l.heading(), r.heading())) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Sends the given option list to the client together with the value, or tells the client without
	 * a list that the one it holds is outdated.
	 */
	private void showOptions(OptionList optionList) {
		if (optionList == null) {
			setOptionsLoaded(false);
			return;
		}
		Object tx = beginUpdate();
		_sentOptions = optionList.objects();
		_sentOptionDescriptors = optionList.options();
		_sentGroups = optionList.groups();
		putState(DropdownSelectState.OPTIONS__PROP, optionList.options());
		setOptionsLoaded(true);
		// Sends the groups, which cover the options and the value.
		updateValueState();
		commitUpdate(tx);
	}

	/**
	 * Without free entry, the command entering a text is refused anyway, so it is not offered.
	 */
	@Override
	protected Set<String> scriptingHiddenCommands() {
		if (hasFreeEntry()) {
			return super.scriptingHiddenCommands();
		}
		Set<String> result = new LinkedHashSet<>(super.scriptingHiddenCommands());
		result.add(EnterTextArguments.COMMAND);
		return result;
	}

	/**
	 * Shows a text that was refused as free entry beside the value, whose state names options.
	 */
	@Override
	protected void displayRejectedInput(Object input) {
		putState(DropdownSelectState.REJECTED_TEXT__PROP, input);
	}

	@Override
	protected void withdrawRejectedInput() {
		putState(DropdownSelectState.REJECTED_TEXT__PROP, null);
	}

	private void updateValueState() {
		_valueUpdate.run();
	}

	/**
	 * The descriptors of the value.
	 *
	 * <p>
	 * A deleted object has no type any more, so neither its label nor the color of its value can be
	 * resolved from it. A deletion is delivered before the value of the field is replaced, so the
	 * field keeps what it shows until it receives its next value or is removed from the display.
	 * </p>
	 *
	 * @return {@code null} to leave the display as it is, while an object of the value is deleted.
	 */
	private OptionList describeValue() {
		if (ModelDisplay.isDeleted(selection())) {
			return null;
		}
		List<?> values = getSelectionSorted();
		List<Map<String, Object>> descriptors = toOptionDescriptors(values);
		List<OptionGroups.Group> groups = groupsOf(_sentOptions == null ? List.of() : _sentOptions, values);
		if (groups != null) {
			Map<Object, Integer> groupIndex = groupIndex(groups);
			for (int n = 0, cnt = values.size(); n < cnt; n++) {
				descriptors.get(n).put(DropdownSelectState.Option.GROUP__PROP, groupIndex.get(values.get(n)));
			}
		}
		return new OptionList(values, descriptors, groups);
	}

	/**
	 * Sends the descriptors of the value together with the groups, which cover the options and the
	 * value.
	 *
	 * <p>
	 * A value that is no option may add a group or move the group without heading, so the options
	 * the client holds are sent anew with the indexes of their groups when the groups change.
	 * </p>
	 */
	private void showValue(OptionList value) {
		if (value == null) {
			return;
		}
		Object tx = beginUpdate();
		putState(FieldState.VALUE__PROP, value.options());
		List<OptionGroups.Group> groups = value.groups();
		if (groups != null || getState(DropdownSelectState.GROUPS__PROP) != null) {
			putState(DropdownSelectState.GROUPS__PROP, groups == null ? null : describeGroups(groups));
		}
		if (!sameGroups(groups, _sentGroups) && _sentOptionDescriptors != null) {
			_sentOptionDescriptors = withGroups(_sentOptions, _sentOptionDescriptors, groups);
			putState(DropdownSelectState.OPTIONS__PROP, _sentOptionDescriptors);
		}
		_sentGroups = groups;
		commitUpdate(tx);
	}

	/**
	 * Copies of the given option descriptors naming the groups of their options in the given
	 * groups.
	 */
	private static List<Map<String, Object>> withGroups(List<?> options, List<Map<String, Object>> descriptors,
			List<OptionGroups.Group> groups) {
		Map<Object, Integer> groupIndex = groups == null ? Map.of() : groupIndex(groups);
		List<Map<String, Object>> result = new ArrayList<>(descriptors.size());
		for (int n = 0, cnt = descriptors.size(); n < cnt; n++) {
			Map<String, Object> descriptor = new HashMap<>(descriptors.get(n));
			Integer index = groupIndex.get(options.get(n));
			if (index == null) {
				descriptor.remove(DropdownSelectState.Option.GROUP__PROP);
			} else {
				descriptor.put(DropdownSelectState.Option.GROUP__PROP, index);
			}
			result.add(descriptor);
		}
		return result;
	}

	/**
	 * Projects the options and the value by the identities of the option objects.
	 *
	 * <p>
	 * In the {@link ProjectionMode#AGENT agent projection}, an option is identified by its id under
	 * {@link ScriptingModelKey#ID} and its label, as the client shows it: the id is what
	 * {@link #CMD_VALUE_CHANGED} takes. In the
	 * {@link ProjectionMode#KEY key projection}, an option whose object has a
	 * {@link ScriptingModelKey business identity} - built relative to the option scope of this
	 * control - carries that identity as {@code key} instead of its id, in the loaded
	 * {@link DropdownSelectState#OPTIONS__PROP options} as in the {@link FieldState#VALUE__PROP
	 * value}, so an assertion on the value holds in every session; an option without an identity
	 * keeps its id.
	 * </p>
	 *
	 * <p>
	 * A {@link #isMasked(Object) masked} value is projected with its placeholder label and
	 * {@link ScriptingModelKey#MASKED}: it discloses no identity. The agent projection keeps its id,
	 * which says nothing about the object but lets an agent keep the value in the field when it sets
	 * the value; the key projection names nothing but the placeholder, so an assertion on it holds
	 * in every session.
	 * </p>
	 */
	@Override
	public Map<String, Object> scriptingScalarState(ProjectionMode mode) {
		Map<String, Object> result = super.scriptingScalarState(mode);
		Object scope = null;
		for (String property : List.of(DropdownSelectState.OPTIONS__PROP, FieldState.VALUE__PROP)) {
			if (result.get(property) instanceof List<?> list && !list.isEmpty()) {
				if (scope == null) {
					scope = _identities.keyContext();
				}
				result.put(property, identifiedOptions(list, mode, scope));
			}
		}
		return result;
	}

	/**
	 * The given option descriptors, each identifying its option as the given mode requires, see
	 * {@link #scriptingScalarState(ProjectionMode)}.
	 */
	@SuppressWarnings("unchecked")
	private List<Object> identifiedOptions(List<?> descriptors, ProjectionMode mode, Object scope) {
		List<Object> result = new ArrayList<>(descriptors.size());
		for (Object entry : descriptors) {
			if (entry instanceof Map<?, ?> descriptor) {
				Map<String, Object> projected = new LinkedHashMap<>((Map<String, Object>) descriptor);
				Object id = projected.remove(DropdownSelectState.Option.VALUE__PROP);
				Object option = id instanceof String optionId ? _optionIds.objectOf(optionId) : null;
				if (option != null) {
					ScriptingModelKey.putIdentity(projected, mode, _identities, scope, option,
						DropdownSelectState.Option.VALUE__PROP, id);
				} else if (id != null) {
					projected.put(ScriptingModelKey.ID, id);
				}
				result.add(projected);
			} else {
				result.add(entry);
			}
		}
		return result;
	}

	/**
	 * The shape the options are offered in is how the field looks, not what it says: every shape
	 * reports the same options and the same value.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DropdownSelectState.DISPLAY__PROP,
			DropdownSelectState.ORIENTATION__PROP, DropdownSelectState.NO_FILTER__PROP,
			DropdownSelectState.BUTTON_IMAGE__PROP, DropdownSelectState.BUTTON_LABEL_SHOWN__PROP);
	}

	private void setOptionsLoaded(boolean loaded) {
		_optionsLoaded = loaded;
		putState(DropdownSelectState.OPTIONS_LOADED__PROP, loaded);
	}

	/**
	 * Overrides the default value change handling from {@link ReactFormFieldControl} to send full
	 * option descriptors (with label and image) instead of raw field values.
	 *
	 * <p>
	 * A value set from elsewhere - the form being reset, stored, or switched to another object -
	 * ends what the user entered: the values created from the entered texts belong to the edit
	 * that is over and are no longer offered.
	 * </p>
	 */
	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		// The objects displayed are the ones the value now names, whoever set it.
		_displayedObjects.observeValue(newValue);
		if (!_updatingFromClient) {
			_enteredValues.clear();
			updateValueState();
			// The option list carries the labels of the value as well, so it goes stale with it.
			invalidateOptions();
		}
	}

	/**
	 * Several values are written in the order the control displays them in as its value.
	 */
	@Override
	public String formatValue(Object value) {
		return super.formatValue(value instanceof Collection<?> values ? displayOrder(values) : value);
	}

	@Override
	protected String formatElement(Object value) {
		return value == null ? null : _labelProvider.getLabel(value);
	}

	/**
	 * Shows the given inherited value by the labels its objects have where the field is displayed.
	 */
	@Override
	public void setFallbackValue(Object fallback) {
		_fallbackValue = fallback;
		_fallbackUpdate.run();
	}

	private String describeFallback() {
		if (ModelDisplay.isDeleted(_fallbackValue)) {
			return null;
		}
		return formatValue(_fallbackValue);
	}

	private void showFallback(String text) {
		if (_fallbackShown || text != null) {
			_fallbackShown = text != null;
			setFallbackText(text);
		}
	}

	/**
	 * Shows the given placeholder where the field holds no value, in place of the label inviting
	 * the user to choose one.
	 *
	 * <p>
	 * A group of radio buttons shows no placeholder: its option for no value keeps its label.
	 * </p>
	 */
	@Override
	protected void showPlaceholder(String placeholder) {
		super.showPlaceholder(placeholder);
		putState(DropdownSelectState.EMPTY_OPTION_LABEL__PROP,
			placeholder == null || _display == SelectDisplay.RADIO ? defaultEmptyLabel() : placeholder);
	}

	/**
	 * Shows the inherited value where the field holds no value, in place of the label inviting the
	 * user to choose one.
	 *
	 * <p>
	 * A group of radio buttons offers the choice of no value as an option of its own; while a value
	 * is inherited, that option is labelled with the inherited value it stands for.
	 * </p>
	 */
	@Override
	protected void showFallbackText(String fallbackText) {
		super.showFallbackText(fallbackText);
		putState(DropdownSelectState.EMPTY_OPTION_LABEL__PROP, _display == SelectDisplay.RADIO
			? Resources.getInstance()
				.getString(com.top_logic.layout.form.I18NConstants.VALUE_INHERITED__VALUE.fill(fallbackText))
			: fallbackText);
	}

	private String defaultEmptyLabel() {
		return Resources.getInstance().getString(emptyOptionLabel(_display));
	}

	/**
	 * Handles the {@link #CMD_LOAD_OPTIONS} command from the React client.
	 *
	 * <p>
	 * Sends the full option list as a state patch via SSE. Builds an internal index mapping
	 * allocated IDs to model objects for later resolution.
	 * </p>
	 */
	@ReactCommandHandler(CMD_LOAD_OPTIONS)
	void handleLoadOptions() {
		if (!publishOptions()) {
			throw new TopLogicException(I18NConstants.JS_DROPDOWN_SELECT_ERROR);
		}
	}

	/**
	 * Handles the {@link #CMD_VALUE_CHANGED} command: sets the value to the options with the given
	 * ids.
	 *
	 * <p>
	 * Like every value arriving from a client, the selection is dropped unless the field
	 * {@link #acceptsClientValue() accepts client values}. An id the control displays no option
	 * under is ignored.
	 * </p>
	 *
	 * <p>
	 * The client names the values in the order it displays them in. Unless the user arranges the
	 * values, that order is not part of the value: the values the field keeps stay in the order it
	 * holds them in, followed by the added ones.
	 * </p>
	 *
	 * <p>
	 * The ids are {@link com.top_logic.layout.react.control.identity.DisplayedObjectId object ids}:
	 * a recorded step carries the keys of the options and replays in a later session, through the
	 * {@link #objectIdentities() identities} of the options.
	 * </p>
	 */
	@ReactCommandHandler(CMD_VALUE_CHANGED)
	void handleValueChanged(SelectValueArguments arguments) {
		if (!acceptsClientValue()) {
			return;
		}
		List<Object> newSelection = resolveOptions(arguments.getValue());
		if (!_customOrder) {
			newSelection = inHeldOrder(newSelection);
		}
		_updatingFromClient = true;
		try {
			// Choosing an option or emptying the field replaces a text that was refused.
			_selectModel.discardRejectedInput();
			_selectModel.setValue(newSelection);
		} finally {
			_updatingFromClient = false;

			// Update value state with full descriptors for chip display. Also after a refused value: the
			// client shows what the user chose, not what the field holds.
			updateValueState();
		}
	}

	/**
	 * The given values, those the field holds already first, in the order it holds them in.
	 */
	private List<Object> inHeldOrder(List<Object> values) {
		List<Object> result = new ArrayList<>(selection());
		result.retainAll(new HashSet<>(values));
		Set<Object> kept = new HashSet<>(result);
		for (Object value : values) {
			if (!kept.contains(value)) {
				result.add(value);
			}
		}
		return result;
	}

	private List<Object> resolveOptions(List<String> ids) {
		List<Object> resolved = new ArrayList<>(ids.size());
		for (String id : ids) {
			Object option = _optionIds.objectOf(id);
			if (option != null) {
				resolved.add(option);
			}
		}
		return resolved;
	}

	/**
	 * Handles the {@link EnterTextArguments#COMMAND} command: chooses the value the text the user
	 * entered stands for, see {@link #setFreeEntry(Function)}.
	 *
	 * <p>
	 * Like every value arriving from a client, the text is dropped unless the field
	 * {@link #acceptsClientValue() accepts client values}. A field without free entry refuses it.
	 * </p>
	 *
	 * <p>
	 * A text that stands for no value becomes the {@link FieldModel#getRejectedInput() rejected input}
	 * of the field, with the reason as its error.
	 * </p>
	 *
	 * <p>
	 * The text names the value itself, so the command is recorded as it was dispatched and replays
	 * in a later session: there, the text chooses the value of that label, or creates it again.
	 * </p>
	 */
	@ReactCommandHandler(EnterTextArguments.COMMAND)
	void handleEnterText(EnterTextArguments arguments) {
		if (!acceptsClientValue()) {
			return;
		}
		if (!hasFreeEntry()) {
			throw new TopLogicException(I18NConstants.ERROR_NO_FREE_ENTRY);
		}
		String text = arguments.getText() == null ? "" : arguments.getText().trim();
		if (text.isEmpty()) {
			_selectModel.discardRejectedInput();
			return;
		}

		Object value = findByLabel(text);
		boolean entered = value == null;
		if (entered) {
			try {
				value = _textToValue.apply(text);
			} catch (TopLogicException ex) {
				_selectModel.rejectInput(ex.getErrorKey(), text);
				if (_selectModel.getInputError() == null) {
					// The field cannot hold the text, so the user is told by the failure.
					throw ex;
				}
				return;
			}
		}
		if (entered) {
			if (value == null) {
				_selectModel.discardRejectedInput();
				return;
			}
			_enteredValues.add(value);
		}

		List<Object> newSelection;
		if (_selectModel.isMultiple()) {
			newSelection = new ArrayList<>(selection());
			if (!newSelection.contains(value)) {
				newSelection.add(value);
			}
		} else {
			newSelection = Collections.singletonList(value);
		}
		_updatingFromClient = true;
		try {
			_selectModel.discardRejectedInput();
			_selectModel.setValue(newSelection);
		} finally {
			_updatingFromClient = false;
			updateValueState();
			// A value created from the text is offered from now on, which the list held by the client
			// does not know yet.
			invalidateOptions();
		}
	}

	/**
	 * The value whose label is the given text, ignoring case: an option, a value of the field, or
	 * a value created before from an entered text. {@code null}, if there is none.
	 *
	 * <p>
	 * A {@link #isMasked(Object) masked} value is no match: its label is not disclosed, neither by
	 * displaying nor by matching it.
	 * </p>
	 */
	private Object findByLabel(String text) {
		for (Object candidate : optionsAndValue()) {
			if (candidate == null || isMasked(candidate)) {
				continue;
			}
			String label = displayedLabel(candidate);
			if (label != null && label.trim().equalsIgnoreCase(text)) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * The label the given option is displayed with.
	 */
	private String displayedLabel(Object option) {
		return _modelDisplay.read(() -> _labelProvider.getLabel(option));
	}

	/**
	 * The options and the elements of the value, by the ids the control displays them under.
	 *
	 * <p>
	 * The keys of the options are built relative to the {@link ReactOptionScope option scope} of
	 * the control: its {@link #offeredOptions() options} and the elements of its value, named by
	 * the labels the control shows. A key resolves among all of them - not only among the options
	 * the client has loaded -, so a recorded value change replays without the option list being
	 * opened first. A {@link #isMasked(Object) masked} element of the value belongs to the scope as
	 * well, so a replayed value keeps it.
	 * </p>
	 */
	@Override
	public ObjectIdentities objectIdentities() {
		return _identities;
	}

	/**
	 * {@link ObjectIdentities} of the options over {@link ReactDropdownSelectControl#_optionIds}.
	 */
	private final class OptionIdentities implements ObjectIdentities {

		@Override
		public Object objectOf(String id) {
			return _optionIds.objectOf(id);
		}

		/**
		 * The id of the given option, allocated when the option is first addressed.
		 */
		@Override
		public String idOf(Object object) {
			String id = _optionIds.idOf(object);
			if (id == null && object != null && optionsAndValue().contains(object)) {
				id = _optionIds.add(object);
			}
			return id;
		}

		@Override
		public ReactOptionScope keyContext() {
			return new ReactOptionScope(optionsAndValue(), ReactDropdownSelectControl.this::displayedLabel);
		}

		/**
		 * Resolves a {@link ContextDependent context-relative} key within the option scope and any
		 * other key globally, and accepts only an object of the option scope.
		 */
		@Override
		public String idOfKey(ModelName key) {
			ReactOptionScope scope = keyContext();
			Object option = ScriptingModelKey.locate(key instanceof ContextDependent ? scope : null, key);
			if (option == null || !scope.options().contains(option)) {
				return null;
			}
			return _optionIds.add(option);
		}
	}

	/**
	 * The {@link #offeredOptions() offered options} followed by the elements of the value of the
	 * field that are none of them (e.g. {@link #isMasked(Object) masked} values, which no option
	 * list contains).
	 */
	private List<Object> optionsAndValue() {
		List<Object> result = offeredOptions();
		Set<Object> contained = new HashSet<>(result);
		for (Object element : getSelectionSorted()) {
			if (contained.add(element)) {
				result.add(element);
			}
		}
		return result;
	}

	/**
	 * The options of the field followed by the {@link #_enteredValues values created from entered
	 * texts} that are no options and are still selected.
	 */
	private List<Object> offeredOptions() {
		List<Object> result = new ArrayList<>(_selectModel.getOptions());
		if (!_enteredValues.isEmpty()) {
			_enteredValues.retainAll(selection());
			Set<Object> contained = new HashSet<>(result);
			for (Object entered : _enteredValues) {
				if (contained.add(entered)) {
					result.add(entered);
				}
			}
		}
		return result;
	}

	/**
	 * A list of options, or of chosen values, as it is sent to the client.
	 *
	 * @param objects
	 *        The options or values, in the order they are sent in.
	 * @param options
	 *        Their descriptors, see {@link DropdownSelectState#OPTIONS__PROP}.
	 * @param groups
	 *        The groups covering the options and the values, see
	 *        {@link DropdownSelectState#GROUPS__PROP}; {@code null} where the options are not
	 *        grouped.
	 */
	private record OptionList(List<?> objects, List<Map<String, Object>> options, List<OptionGroups.Group> groups) {
		// Pure data.
	}

	/**
	 * Builds the descriptors of the given options, each under its id in {@link #_optionIds} and
	 * naming its group.
	 *
	 * @param options
	 *        The options in the order they are sent in, the options of a group next to each other.
	 * @param groups
	 *        The groups covering the given options, {@code null} where the options are not grouped.
	 */
	private OptionList buildOptionList(List<?> options, List<OptionGroups.Group> groups) {
		List<Map<String, Object>> descriptors = new ArrayList<>(options.size());
		ResourceProvider resourceProvider = toResourceProvider(_labelProvider);
		Map<Object, Integer> groupIndex = groups == null ? null : groupIndex(groups);
		for (Object option : options) {
			Map<String, Object> descriptor = describe(_optionIds.add(option), option, resourceProvider);
			if (groupIndex != null) {
				descriptor.put(DropdownSelectState.Option.GROUP__PROP, groupIndex.get(option));
			}
			descriptors.add(descriptor);
		}
		return new OptionList(options, descriptors, groups);
	}

	/**
	 * Converts a list of selected options to descriptors, each under its id in
	 * {@link #_optionIds}, indexing an option that has none yet.
	 *
	 * <p>
	 * These are the options the field displays as its value, so they are the ones that carry
	 * {@link com.top_logic.layout.react.state.DropdownSelectState.Option#LINK__PROP}.
	 * </p>
	 */
	private List<Map<String, Object>> toOptionDescriptors(List<?> options) {
		List<Map<String, Object>> descriptors = new ArrayList<>(options.size());
		ResourceProvider resourceProvider = toResourceProvider(_labelProvider);
		ObjectNavigator navigator = _selectModel.isEditable() ? null : navigator();

		for (Object option : options) {
			Map<String, Object> descriptor = describe(_optionIds.add(option), option, resourceProvider);
			if (navigator != null && !isMasked(option) && navigator.canShow(option)) {
				descriptor.put(DropdownSelectState.Option.LINK__PROP, Boolean.TRUE);
			}
			descriptors.add(descriptor);
		}
		return descriptors;
	}

	/**
	 * The descriptor telling the client what one option looks like: its id, its label, the image it
	 * is presented with, and the color it is displayed in.
	 *
	 * <p>
	 * Every option and every selected value reaches the client through here - the option list, the
	 * chips of the selection while editing, and the read-only display - so the presentation of an
	 * option is decided in one place.
	 * </p>
	 *
	 * <p>
	 * A {@link #isMasked(Object) masked} option is described by its id and the placeholder label
	 * only.
	 * </p>
	 *
	 * @param id
	 *        The id the option is addressed by, from {@link #_optionIds}.
	 * @param option
	 *        The option to describe.
	 * @param resourceProvider
	 *        The provider answering the option's image, or <code>null</code> if the label provider
	 *        answers no images.
	 * @return The descriptor sent to the client.
	 */
	private Map<String, Object> describe(String id, Object option, ResourceProvider resourceProvider) {
		Map<String, Object> descriptor = new HashMap<>();
		descriptor.put(DropdownSelectState.Option.VALUE__PROP, id);
		if (isMasked(option)) {
			// Only the opaque id, so the masked value is written back unchanged.
			descriptor.put(DropdownSelectState.Option.LABEL__PROP,
				MaskedValues.placeholder());
			return descriptor;
		}
		descriptor.put(DropdownSelectState.Option.LABEL__PROP, _labelProvider.getLabel(option));

		if (resourceProvider != null) {
			putImage(descriptor, resourceProvider.getImage(option, Flavor.DEFAULT));
		}
		ReactValueColor.putRole(descriptor, option);

		return descriptor;
	}

	/**
	 * The explanation of an option, for a key made of {@link #OPTION_TOOLTIP_PREFIX} and the id of
	 * the option: the tooltip the label provider of the options answers for it, e.g. the
	 * description of a classifier of an enumeration.
	 *
	 * <p>
	 * There is none for an unknown key or id, for a {@link #isMasked(Object) masked} option, and
	 * where the label provider is no {@link ResourceProvider} or answers no tooltip.
	 * </p>
	 */
	@Override
	public TooltipContent getTooltipContent(String key) {
		if (key == null || !key.startsWith(OPTION_TOOLTIP_PREFIX)) {
			return null;
		}
		Object option = _optionIds.objectOf(key.substring(OPTION_TOOLTIP_PREFIX.length()));
		if (option == null || isMasked(option)) {
			return null;
		}
		ResourceProvider resourceProvider = toResourceProvider(_labelProvider);
		if (resourceProvider == null) {
			return null;
		}
		String tooltip = _modelDisplay.read(() -> resourceProvider.getTooltip(option));
		if (tooltip == null || tooltip.isEmpty()) {
			return null;
		}
		return new TooltipContent(tooltip, null);
	}

	private ObjectNavigator navigator() {
		ReactContext context = getReactContext();
		return context == null ? null : context.getObjectNavigator();
	}

	/**
	 * Following the link of a displayed value is offered also while the field takes no input: a
	 * read-only field displays its value with links, see {@link #toOptionDescriptors(List)}.
	 */
	@Override
	protected Set<String> scriptingDisplayCommands() {
		return Set.of(CMD_GOTO);
	}

	/**
	 * The {@link #CMD_GOTO} is executable while a displayed value carries a link.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (CMD_GOTO.equals(command) && !displaysLink()) {
			return ExecutableState.NOT_EXEC_DISABLED;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Whether a displayed value carries a link, see {@link #toOptionDescriptors(List)}.
	 */
	private boolean displaysLink() {
		if (_selectModel.isEditable()) {
			return false;
		}
		ObjectNavigator navigator = navigator();
		if (navigator == null) {
			return false;
		}
		for (Object option : selection()) {
			if (!isMasked(option) && navigator.canShow(option)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Displays the option the user followed the link of, where the application displays objects of
	 * its type.
	 */
	@ReactCommandHandler(value = CMD_GOTO, params = @ReactParam(name = ARG_OPTION, required = true,
		description = "Id of the displayed option to lead to (from the value descriptors)."))
	void handleGoto(ReactContext context, Map<String, Object> arguments) {
		Object option = arguments.get(ARG_OPTION) instanceof String id ? _optionIds.objectOf(id) : null;
		ObjectNavigator navigator = navigator();
		if (option != null && navigator != null && !isMasked(option) && navigator.canShow(option)) {
			navigator.show(context, option);
		}
	}

	/**
	 * The current selection in the order it is displayed in, see {@link #displayOrder(Collection)}.
	 */
	private List<?> getSelectionSorted() {
		return displayOrder(selection());
	}

	/**
	 * The given values in the order the control displays them in: as given if the user arranges
	 * them, sorted by {@link #_valueComparator} otherwise, see
	 * {@link ValueOrder#sorted(Collection, Comparator)}.
	 */
	private List<Object> displayOrder(Collection<?> values) {
		return ValueOrder.sorted(values, _customOrder ? null : _valueComparator);
	}

	/**
	 * The current selection in the order the model holds it.
	 *
	 * @see ModelDisplay#valueOf(FieldModel)
	 */
	private List<?> selection() {
		Object value = ModelDisplay.valueOf(_selectModel);
		if (!(value instanceof List)) {
			return value != null ? Collections.singletonList(value) : Collections.emptyList();
		}
		return (List<?>) value;
	}

	/**
	 * Returns the {@link #offeredOptions() offered options} sorted by the comparator. Custom order
	 * only affects selection order, not option display order.
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private List<?> sortedOptions() {
		List<?> options = offeredOptions();
		// A deleted object has no label any more, and it can no longer be chosen.
		options.removeIf(ModelDisplay::isDeleted);
		if (options.size() <= 1 || _optionComparator == null) {
			return options;
		}
		Object[] array = options.toArray();
		Arrays.sort(array, (Comparator) ValueOrder.withCurrentLabels(_optionComparator));
		return Arrays.asList(array);
	}

	/**
	 * Names the image of an option in its descriptor, unless the option has none.
	 *
	 * <p>
	 * The image is resolved first, so a reference - the icon a theme configures for a type, say -
	 * reaches the client as the image it stands for rather than as the reference, which the client
	 * has no theme to look up, and an image file as the URL it is served at, see
	 * {@link ReactImages}. An invisible image is left out altogether: an option with no icon is
	 * one whose descriptor names none, not one naming an icon that draws nothing but still takes
	 * the width of one.
	 * </p>
	 */
	private void putImage(Map<String, Object> descriptor, ThemeImage image) {
		if (image == null || image == ThemeImage.none()) {
			return;
		}
		descriptor.put(DropdownSelectState.Option.IMAGE__PROP, ReactImages.encode(getReactContext(), image));
	}

	private ResourceProvider toResourceProvider(LabelProvider labelProvider) {
		if (labelProvider instanceof ResourceProvider) {
			return (ResourceProvider) labelProvider;
		}
		return null;
	}
}
