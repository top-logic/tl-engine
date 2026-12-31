/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.field;

import java.text.DateFormat;
import java.text.Format;
import java.text.NumberFormat;
import java.util.Comparator;
import java.util.Collection;
import java.util.List;

import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.ui.BooleanPresentation;

/**
 * What is being edited, independent of where the edited value is stored.
 *
 * <p>
 * A value is edited in two places that describe it differently: an attribute of a model type, and a
 * property of a configuration. Both produce a {@link FieldSpec} and a {@link FieldModel} holding the
 * value, so one set of {@link ReactFieldControlProvider}s serves both instead of one per side.
 * </p>
 *
 * <p>
 * The {@link #getValueType() value type} selects the provider, see {@link FieldControlRegistry}. The
 * remaining properties are the display hints a provider needs; each has a neutral default, so a
 * caller states only what applies.
 * </p>
 */
public final class FieldSpec {

	private final Class<?> _valueType;

	private final String _label;

	private String _tooltip;

	private String _placeholder;

	private String _icon;

	private boolean _clearable;

	private Long _debounce;

	private boolean _sendValueOnBlur;

	private boolean _mandatory;

	private boolean _editable = true;

	private boolean _multiple;

	private boolean _ordered;

	private int _multilineRows;

	private boolean _preformatted;

	private boolean _compact;

	private BooleanPresentation _booleanPresentation = BooleanPresentation.CHECKBOX;

	private boolean _triState;

	private SelectDisplay _selectDisplay = SelectDisplay.DROPDOWN;

	private Orientation _selectOrientation = Orientation.VERTICAL;

	private Comparator<?> _optionOrder;

	private Comparator<?> _valueOrder;

	private ReactDatePickerControl.Kind _dateKind = ReactDatePickerControl.Kind.DATE;

	private Format _numberFormat;

	private String _unit;

	private DateFormat _dateFormat;

	private List<?> _options;

	private LabelProvider _optionLabels;

	private String _acceptedTypes;

	private long _maxUploadSize;

	private int _maxCount;

	private String _width;

	private String _height;

	private AnnotationLookup _annotations;

	private Object _owner;

	private FieldSpec(Class<?> valueType, String label) {
		_valueType = valueType;
		_label = label;
	}

	/**
	 * Creates a {@link FieldSpec}.
	 *
	 * @param valueType
	 *        The type of the edited value, see {@link #getValueType()}.
	 * @param label
	 *        The label of the edited field.
	 * @return The new specification, to be further described through its setters.
	 */
	public static FieldSpec of(Class<?> valueType, String label) {
		return new FieldSpec(valueType, label);
	}

	/**
	 * The type of the edited value, deciding which control edits it.
	 */
	public Class<?> getValueType() {
		return _valueType;
	}

	/**
	 * The label of the edited field.
	 */
	public String getLabel() {
		return _label;
	}

	/**
	 * Explanatory text for the edited field, or {@code null} if there is none.
	 */
	public String getTooltip() {
		return _tooltip;
	}

	/**
	 * Sets the {@link #getTooltip() tooltip}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setTooltip(String tooltip) {
		_tooltip = tooltip;
		return this;
	}

	/**
	 * The text shown in the empty input, or {@code null} if it stays empty.
	 *
	 * <p>
	 * What the user is expected to enter, said inside the input itself: "Search" in a search box,
	 * "name@example.com" in a mail address. It is the place to state the purpose of an input whose
	 * {@link #getLabel() label} is hidden or stands elsewhere - in a toolbar, above a list - and it
	 * disappears as soon as a value is entered, so it never replaces a label the field can show.
	 * </p>
	 */
	public String getPlaceholder() {
		return _placeholder;
	}

	/**
	 * Sets the {@link #getPlaceholder() placeholder}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setPlaceholder(String placeholder) {
		_placeholder = placeholder;
		return this;
	}

	/**
	 * The icon shown inside the input, ahead of what is typed, or {@code null} for an input that
	 * stands on its own.
	 *
	 * <p>
	 * What kind of input this is, said as a picture: the magnifier of a search box, the envelope of
	 * a mail address. It is decoration rather than a control - nothing happens when it is clicked -
	 * so the input still needs a {@link #getLabel() label} or a {@link #getPlaceholder()
	 * placeholder} to be named.
	 * </p>
	 *
	 * <p>
	 * The encoded form of a {@link com.top_logic.layout.basic.ThemeImage}, an icon font class such
	 * as {@code css:fa-solid fa-magnifying-glass} or a path to an image. Only a single-line text
	 * input shows it; a text area, a number and a password input ignore it.
	 * </p>
	 */
	public String getIcon() {
		return _icon;
	}

	/**
	 * Sets the {@link #getIcon() icon}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setIcon(String icon) {
		_icon = icon;
		return this;
	}

	/**
	 * Whether the input offers a button that empties it.
	 *
	 * <p>
	 * For an input whose value is taken back as often as it is given - the term a list is searched
	 * by, the text a filter is narrowed to - where emptying it is a step of its own rather than the
	 * accident of deleting every character. The button appears only while the input holds something
	 * and while it is {@link #isEditable() editable}, and pressing it writes the empty value at once
	 * instead of after the {@link #getDebounce() delay}.
	 * </p>
	 *
	 * <p>
	 * The button is asked for by an input the user empties by deleting what is typed: a text in a
	 * single line or in a text area, a password and a number. A field whose value cannot be deleted that way - a date, a time of day, a
	 * selection - offers the button on its own whenever it is not mandatory.
	 * </p>
	 */
	public boolean isClearable() {
		return _clearable;
	}

	/**
	 * Sets whether the input is {@link #isClearable() clearable}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setClearable(boolean clearable) {
		_clearable = clearable;
		return this;
	}

	/**
	 * How long a typed value is held back before it is sent, in milliseconds, or {@code null} for
	 * the delay a typed field uses by default.
	 *
	 * <p>
	 * The time after the last keystroke before what is typed reaches the server: long enough that a
	 * burst of keystrokes costs one round-trip, short enough that an answer computed from the value
	 * - the rows a search narrows to - follows the typing. A shorter delay makes the answer more
	 * immediate at the price of more round-trips; a longer one waits for the user to stop.
	 * </p>
	 *
	 * <p>
	 * A field that
	 * {@link com.top_logic.layout.react.control.form.ReactFormFieldControl#setSendValueOnBlur(boolean)
	 * sends its value on blur} holds a typed value back until the field is left or Enter is pressed.
	 * Only a number input stores the number typed so far after a delay stated here, see
	 * {@link com.top_logic.layout.react.control.form.ReactNumberInputControl#setDebounce(Long)}.
	 * </p>
	 */
	public Long getDebounce() {
		return _debounce;
	}

	/**
	 * Sets the {@link #getDebounce() delay} before a typed value is sent.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setDebounce(Long debounce) {
		_debounce = debounce;
		return this;
	}

	/**
	 * Whether a typed value is held back until the field is left or Enter is pressed.
	 *
	 * <p>
	 * For a field whose model rewrites what it is given - a text it trims, a rule it prints in its
	 * canonical notation. Sending the value while the user types would bring back the rewritten
	 * value and replace what is being typed, so the input sends its value when the edit is finished,
	 * see {@link com.top_logic.layout.react.control.form.ReactFormFieldControl#setSendValueOnBlur(boolean)}.
	 * The text, number and password inputs honour it.
	 * </p>
	 */
	public boolean isSendValueOnBlur() {
		return _sendValueOnBlur;
	}

	/**
	 * Sets whether the field {@link #isSendValueOnBlur() sends its value on blur}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setSendValueOnBlur(boolean sendValueOnBlur) {
		_sendValueOnBlur = sendValueOnBlur;
		return this;
	}

	/**
	 * Whether a value must be entered.
	 */
	public boolean isMandatory() {
		return _mandatory;
	}

	/**
	 * Sets whether the field is {@link #isMandatory() mandatory}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setMandatory(boolean mandatory) {
		_mandatory = mandatory;
		return this;
	}

	/**
	 * Whether the value can be changed.
	 *
	 * <p>
	 * A computed value is displayed but not editable.
	 * </p>
	 */
	public boolean isEditable() {
		return _editable;
	}

	/**
	 * Sets whether the value is {@link #isEditable() editable}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setEditable(boolean editable) {
		_editable = editable;
		return this;
	}

	/**
	 * Whether the field holds several values rather than one.
	 *
	 * <p>
	 * A control that edits a collection of values - a list of configurations, say - needs to know
	 * this even where the field is currently empty, since an empty collection and no value look
	 * alike in the {@link FieldModel}.
	 * </p>
	 */
	public boolean isMultiple() {
		return _multiple;
	}

	/**
	 * Sets whether the field holds {@link #isMultiple() several values}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setMultiple(boolean multiple) {
		_multiple = multiple;
		return this;
	}

	/**
	 * Whether the order of the values of a {@link #isMultiple() multi-valued} field is part of the
	 * value, so that the user may arrange them.
	 *
	 * <p>
	 * A field whose values form a set has no such order: its values are displayed in some order,
	 * but moving one of them would change nothing. Only where the order is stored with the values
	 * is arranging them offered.
	 * </p>
	 */
	public boolean isOrdered() {
		return _ordered;
	}

	/**
	 * Sets whether the values of the field are {@link #isOrdered() ordered}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setOrdered(boolean ordered) {
		_ordered = ordered;
		return this;
	}

	/**
	 * The number of text rows to display, or {@code 0} for a single-line input.
	 */
	public int getMultilineRows() {
		return _multilineRows;
	}

	/**
	 * Sets the number of {@link #getMultilineRows() text rows}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setMultilineRows(int multilineRows) {
		_multilineRows = multilineRows;
		return this;
	}

	/**
	 * Whether a {@link #getMultilineRows() multi-line} text is shown as it is written: in a font of
	 * fixed width, without wrapping its lines.
	 */
	public boolean isPreformatted() {
		return _preformatted;
	}

	/**
	 * Sets whether the text is {@link #isPreformatted() preformatted}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setPreformatted(boolean preformatted) {
		_preformatted = preformatted;
		return this;
	}

	/**
	 * Whether the field is displayed in little room, a table cell for instance.
	 *
	 * <p>
	 * A compact field has the height of a single line of text. A field whose control needs more
	 * room than that - a multi-line text, a code editor, the list of the values of a
	 * {@link #isMultiple() multi-valued} field - is displayed as a one-line preview of its value
	 * together with a button opening the full control in a dialog, see
	 * {@link FieldControlRegistry#createControl(ReactContext, FieldSpec, FieldModel, ReactFieldControlProvider)}.
	 * </p>
	 */
	public boolean isCompact() {
		return _compact;
	}

	/**
	 * Sets whether the field is displayed {@link #isCompact() compact}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setCompact(boolean compact) {
		_compact = compact;
		return this;
	}

	/**
	 * How a boolean value asks to be displayed.
	 */
	public BooleanPresentation getBooleanPresentation() {
		return _booleanPresentation;
	}

	/**
	 * Sets the {@link #getBooleanPresentation() presentation} of a boolean value.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setBooleanPresentation(BooleanPresentation booleanPresentation) {
		_booleanPresentation = booleanPresentation;
		return this;
	}

	/**
	 * The shape the options of a value chosen from options are offered in.
	 */
	public SelectDisplay getSelectDisplay() {
		return _selectDisplay;
	}

	/**
	 * Sets the {@link #getSelectDisplay() shape} the options are offered in.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setSelectDisplay(SelectDisplay selectDisplay) {
		_selectDisplay = selectDisplay;
		return this;
	}

	/**
	 * The direction the options of a value chosen from options are laid out in, where its
	 * {@link #getSelectDisplay() shape} lays them out in a direction to choose.
	 */
	public Orientation getSelectOrientation() {
		return _selectOrientation;
	}

	/**
	 * Sets the {@link #getSelectOrientation() direction} the options are laid out in.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setSelectOrientation(Orientation selectOrientation) {
		_selectOrientation = selectOrientation;
		return this;
	}

	/**
	 * The order the options of a value chosen from options are offered in, or {@code null} to offer
	 * them as given.
	 *
	 * <p>
	 * The source of the options decides: options with an order of their own - the classifiers of an
	 * enumeration, the result of an options expression keeping the order it computes - are offered
	 * as given, the instances of a class sorted by their labels, the classifiers an options expression
	 * computes in their {@link ValueOrder}.
	 * </p>
	 */
	public Comparator<?> getOptionOrder() {
		return _optionOrder;
	}

	/**
	 * Sets the {@link #getOptionOrder() order} the options are offered in.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setOptionOrder(Comparator<?> optionOrder) {
		_optionOrder = optionOrder;
		return this;
	}

	/**
	 * The order the chosen values of a {@link #isMultiple() multi-valued} field are displayed in,
	 * or {@code null} to display them in the {@link #getOptionOrder() order of the options}.
	 *
	 * <p>
	 * Options offered as given have no order the values could be sorted by, so the order of the
	 * values is stated separately, typically as {@link ValueOrder}. The values of an
	 * {@link #isOrdered() ordered} field are displayed in the order the user gives them, whatever
	 * is stated here. Only the display is sorted, the edited value keeps its order.
	 * </p>
	 */
	public Comparator<?> getValueOrder() {
		return _valueOrder;
	}

	/**
	 * Sets the {@link #getValueOrder() order} the chosen values are displayed in.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setValueOrder(Comparator<?> valueOrder) {
		_valueOrder = valueOrder;
		return this;
	}

	/**
	 * The given values of this field in the order they are displayed in: the
	 * {@link #getValueOrder() order of the values}, or as given where the field is
	 * {@link #isOrdered() ordered} or states no such order.
	 *
	 * @param values
	 *        The values, which are left as they are.
	 * @return A new list of the values.
	 *
	 * @see ValueOrder#sorted(Collection, Comparator)
	 */
	public List<Object> inDisplayOrder(Collection<?> values) {
		return ValueOrder.sorted(values, isOrdered() ? null : getValueOrder());
	}

	/**
	 * Whether a boolean value keeps a state of its own for "no value".
	 */
	public boolean isTriState() {
		return _triState;
	}

	/**
	 * Sets whether a boolean value is {@link #isTriState() tri-state}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setTriState(boolean triState) {
		_triState = triState;
		return this;
	}

	/**
	 * Which part of a point in time the value holds: a date, a time of day, or both.
	 */
	public ReactDatePickerControl.Kind getDateKind() {
		return _dateKind;
	}

	/**
	 * Sets which {@link #getDateKind() part of a point in time} the value holds.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setDateKind(ReactDatePickerControl.Kind dateKind) {
		_dateKind = dateKind;
		return this;
	}

	/**
	 * The format a numeric value is displayed in and entered in, or {@code null} to use the default
	 * format for the value type.
	 *
	 * <p>
	 * One format serves every place the value appears - a form field, a table cell, and the bounds
	 * of that column's filter - so that the same number is always written the same way. A
	 * {@link NumberFormat} carries the user's locale and the number of digits the value asks for;
	 * a format of another kind writes its own text, a duration in milliseconds as {@code 1h 30min}
	 * for instance.
	 * </p>
	 */
	public Format getNumberFormat() {
		return _numberFormat;
	}

	/**
	 * Sets the {@link #getNumberFormat() number format}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setNumberFormat(Format numberFormat) {
		_numberFormat = numberFormat;
		return this;
	}

	/**
	 * The unit a numeric value is measured in, shown after the value (e.g. {@code min} for
	 * {@code 120 min}), or {@code null} for none.
	 *
	 * <p>
	 * The unit is display only: it is not part of the {@link #getNumberFormat() number format}, the
	 * user does not type it, and it does not change the value.
	 * </p>
	 */
	public String getUnit() {
		return _unit;
	}

	/**
	 * Sets the {@link #getUnit() unit}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setUnit(String unit) {
		_unit = unit;
		return this;
	}

	/**
	 * The format a point in time is displayed in when the field is read-only, or {@code null} to
	 * use the default format of its {@link #getDateKind() kind}.
	 *
	 * <p>
	 * The attribute's annotated format where it has one: an application chooses whether a point in
	 * time reads as {@code 17.09.26, 10:23} or {@code 17.09.2026, 10:23:45}, and the same format
	 * writes the value in a form field, in a table cell, and in the bounds of that column's filter.
	 * </p>
	 */
	public DateFormat getDateFormat() {
		return _dateFormat;
	}

	/**
	 * Sets the {@link #getDateFormat() date format}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setDateFormat(DateFormat dateFormat) {
		_dateFormat = dateFormat;
		return this;
	}

	/**
	 * The values to choose from, or {@code null} if the value is entered freely.
	 */
	public List<?> getOptions() {
		return _options;
	}

	/**
	 * Labels for the options of a value chosen from options and for the values chosen, or
	 * {@code null} to label them generically.
	 *
	 * <p>
	 * The source of the options decides: options that are keys - a text naming an entry of a
	 * registry, say - are displayed by labels of their own, while the value stays the key.
	 * </p>
	 */
	public LabelProvider getOptionLabels() {
		return _optionLabels;
	}

	/**
	 * Sets the {@link #getOptionLabels() labels} of the options.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setOptionLabels(LabelProvider optionLabels) {
		_optionLabels = optionLabels;
		return this;
	}

	/**
	 * Sets the values to choose from.
	 *
	 * @param options
	 *        See {@link #getOptions()}.
	 * @param optionLabels
	 *        See {@link #getOptionLabels()}.
	 * @return This specification for call chaining.
	 */
	public FieldSpec setOptions(List<?> options, LabelProvider optionLabels) {
		_options = options;
		_optionLabels = optionLabels;
		return this;
	}

	/**
	 * The types of files a binary value may be uploaded from, or {@code null} for every file.
	 *
	 * <p>
	 * A comma separated list of MIME types like <code>image/*</code> or <code>image/jpeg</code> and
	 * file patterns like <code>*.xml</code>, the form of the accepted types annotation of a binary
	 * attribute ({@link com.top_logic.model.annotate.ui.TLAcceptedTypes}). The file picker of the
	 * control offers only files of these types.
	 * </p>
	 */
	public String getAcceptedTypes() {
		return _acceptedTypes;
	}

	/**
	 * Sets the {@link #getAcceptedTypes() accepted file types}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setAcceptedTypes(String acceptedTypes) {
		_acceptedTypes = acceptedTypes;
		return this;
	}

	/**
	 * The maximum size in bytes of one file a binary value may be uploaded from, or {@code 0} if the
	 * field sets no limit of its own.
	 *
	 * <p>
	 * The limit of the maximum upload size annotation of a binary attribute
	 * ({@link com.top_logic.model.annotate.TLMaxUploadSize}). It applies to each file on its own, and
	 * the application-wide limit of the upload configuration still caps it: the control accepts
	 * files up to the {@link com.top_logic.layout.react.control.upload.UploadSupport#effectiveMaxUploadSize(long)
	 * smaller} of both.
	 * </p>
	 */
	public long getMaxUploadSize() {
		return _maxUploadSize;
	}

	/**
	 * Sets the {@link #getMaxUploadSize() maximum upload size}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setMaxUploadSize(long maxUploadSize) {
		_maxUploadSize = maxUploadSize;
		return this;
	}

	/**
	 * The maximum number of values a {@link #isMultiple() multi-valued} field may hold, or
	 * {@code 0} if the number is not limited.
	 *
	 * <p>
	 * The maximum of the value count annotation of a multi-valued attribute
	 * ({@link com.top_logic.model.annotate.TLValueCount}). A control adding values offers no further
	 * value once the field holds this many, and refuses an upload of more files than there is room
	 * for.
	 * </p>
	 */
	public int getMaxCount() {
		return _maxCount;
	}

	/**
	 * Sets the {@link #getMaxCount() maximum number of values}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setMaxCount(int maxCount) {
		_maxCount = maxCount;
		return this;
	}

	/**
	 * The CSS width the content of the field is displayed at most, or {@code null} for the width the
	 * field has.
	 *
	 * <p>
	 * The width of the dimensions annotation of an attribute
	 * ({@link com.top_logic.model.annotate.ui.TLDimensions}). It limits content that has a size of its
	 * own, such as the image an image field shows.
	 * </p>
	 */
	public String getWidth() {
		return _width;
	}

	/**
	 * Sets the {@link #getWidth() width}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setWidth(String width) {
		_width = width;
		return this;
	}

	/**
	 * The CSS height the content of the field is displayed at most, or {@code null} for the height
	 * the theme sets.
	 *
	 * <p>
	 * The height of the dimensions annotation of an attribute
	 * ({@link com.top_logic.model.annotate.ui.TLDimensions}). It limits content that has a size of its
	 * own, such as the image an image field shows.
	 * </p>
	 */
	public String getHeight() {
		return _height;
	}

	/**
	 * Sets the {@link #getHeight() height}.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setHeight(String height) {
		_height = height;
		return this;
	}

	/**
	 * The annotations of the edited value, or {@code null} if it carries none.
	 *
	 * <p>
	 * The annotations of the attribute holding the value - or of the declaration of a value no
	 * attribute holds - where a {@link ReactFieldControlProvider} reads what the display hints of
	 * this specification do not cover: an annotation that only the provider it is meant for
	 * understands, such as the language a code editor highlights.
	 * </p>
	 */
	public AnnotationLookup getAnnotations() {
		return _annotations;
	}

	/**
	 * Sets the {@link #getAnnotations() annotations} of the edited value.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setAnnotations(AnnotationLookup annotations) {
		_annotations = annotations;
		return this;
	}

	/**
	 * The object owning the edited value, {@code null} where it is not known.
	 *
	 * <p>
	 * The same object wherever the value is shown: in a form field, in a table cell, and in the
	 * dialog a {@link #isCompact() compact} field opens over a copy of the value, whose field model
	 * knows nothing of the object. A {@link ReactFieldControlProvider} whose control needs the
	 * surroundings of the value, the way an option function inside a configuration value looks at
	 * the object it configures, or the way a value computed for its object is computed, reads the
	 * object here.
	 * </p>
	 *
	 * <p>
	 * The owner is the object when the control is created. A form field keeps its control when it
	 * is bound to another object, and when its object changes: a control whose display depends on
	 * the object learns about these through
	 * {@link com.top_logic.layout.react.control.form.OwnerDependentDisplay}, never by holding on to
	 * this object. A preview or an empty check computed from the description is computed for the
	 * owner the description is given with at that call.
	 * </p>
	 */
	public Object getOwner() {
		return _owner;
	}

	/**
	 * Sets the {@link #getOwner() object owning} the edited value.
	 *
	 * @return This specification for call chaining.
	 */
	public FieldSpec setOwner(Object owner) {
		_owner = owner;
		return this;
	}

	/**
	 * This specification describing a single one of the values of a
	 * {@link #isMultiple() multi-valued} field.
	 *
	 * <p>
	 * The element is described like the field itself - same value type, same label, same display
	 * hints - except that it holds one value. That is what a control editing a single value is
	 * created with, while the collection around it is built from one such control per element.
	 * </p>
	 *
	 * @return A specification of one element, independent of this one.
	 */
	public FieldSpec elementSpec() {
		FieldSpec result = copy();
		// The element is one value: it is not several, a single value has no order to arrange, and
		// the number of values does not concern it.
		result._multiple = false;
		result._ordered = false;
		result._maxCount = 0;
		return result;
	}

	/**
	 * A specification describing the same field as this one, independent of it.
	 *
	 * <p>
	 * The way to derive a specification that deviates from this one in some property without
	 * changing this one, which may be shared by several controls.
	 * </p>
	 *
	 * @return A copy of this specification.
	 */
	public FieldSpec copy() {
		FieldSpec result = new FieldSpec(_valueType, _label);
		result._tooltip = _tooltip;
		result._placeholder = _placeholder;
		result._icon = _icon;
		result._clearable = _clearable;
		result._debounce = _debounce;
		result._sendValueOnBlur = _sendValueOnBlur;
		result._mandatory = _mandatory;
		result._editable = _editable;
		result._multiple = _multiple;
		result._ordered = _ordered;
		result._multilineRows = _multilineRows;
		result._preformatted = _preformatted;
		result._compact = _compact;
		result._booleanPresentation = _booleanPresentation;
		result._triState = _triState;
		result._selectDisplay = _selectDisplay;
		result._selectOrientation = _selectOrientation;
		result._optionOrder = _optionOrder;
		result._valueOrder = _valueOrder;
		result._dateKind = _dateKind;
		result._numberFormat = _numberFormat;
		result._unit = _unit;
		result._dateFormat = _dateFormat;
		result._options = _options;
		result._optionLabels = _optionLabels;
		result._acceptedTypes = _acceptedTypes;
		result._maxUploadSize = _maxUploadSize;
		result._maxCount = _maxCount;
		result._width = _width;
		result._height = _height;
		result._annotations = _annotations;
		result._owner = _owner;
		return result;
	}

	@Override
	public String toString() {
		return FieldSpec.class.getSimpleName() + "(" + _label + ": " + _valueType.getName() + ")";
	}
}
