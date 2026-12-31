/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.RecordedCommand;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.state.ClearableFieldState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.TextInputState;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * A form field control that renders via a React component.
 *
 * <p>
 * Extends {@link ReactControl} so it can be composed with other React controls (e.g. as a child of
 * {@link com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl}). Listens to
 * {@link FieldModel} property changes and delivers incremental patches via SSE.
 * </p>
 *
 * <p>
 * On initial render, the full field state (value, editable, disabled, mandatory, errors, label,
 * tooltip) is sent as JSON. Subsequent field changes are delivered as incremental patches via SSE.
 * </p>
 */
public class ReactFormFieldControl extends ReactControl implements InheritedValueDisplay {

	/**
	 * The state of an input command of a field that does not {@link #acceptsClientValue() accept
	 * input}.
	 */
	private static final ExecutableState NOT_EDITABLE =
		ExecutableState.createDisabledState(I18NConstants.ERROR_FIELD_NOT_EDITABLE);

	/** Command sent by the client when the field value changes. */
	public static final String CMD_VALUE_CHANGED = "valueChanged";

	/**
	 * Command sent by the client when the typing pauses in a field that holds the typed value back
	 * and {@link TypingFieldState#SEND_WHILE_TYPING__PROP sends while typing}: the value typed so far.
	 * The {@link #CMD_VALUE_CHANGED} of the finished edit follows.
	 */
	public static final String CMD_VALUE_TYPED = "valueTyped";

	/**
	 * Command sent by the client when the user has finished an edit of a field that
	 * {@link #commitsEdits() commits edits}.
	 */
	public static final String COMMIT_COMMAND = "commit";

	/** Command sent by the client when the user has finished entering a value. */
	public static final String SUBMIT_COMMAND = "submit";

	private final FieldModel _fieldModel;

	private FieldModelListener _modelListener;

	private ReactControl _editModeAdornment;

	private Consumer<Object> _submitListener;

	private Consumer<Object> _commitListener;

	private boolean _multiline;

	/**
	 * The text the empty input shows, see {@link #setPlaceholder(String)}.
	 */
	private String _placeholder;

	/**
	 * The inherited value as text, shown in place of {@link #_placeholder} while not {@code null},
	 * see {@link #setFallbackText(String)}.
	 */
	private String _fallbackText;

	/**
	 * While handling a client {@code valueChanged}, the value the client sent — so the model
	 * listener can recognize (and skip) the redundant echo of exactly that value back to the client
	 * that already holds it optimistically. {@code null} when not applying a client value.
	 */
	private Object _clientValue;

	private boolean _applyingClientValue;

	/**
	 * The value the {@link #getFieldModel() field model} held when the control last took over its
	 * value, see {@link #handleValueNotification(FieldModel, Object, Object)}.
	 */
	private Object _knownValue;

	/** The {@link #rejectedInput() rejected input} the control shows, {@code null} for none. */
	private Object _shownRejectedInput;

	/** Whether an input of the client is being {@link #applyInput(Object) applied}. */
	private boolean _applyingInput;

	/** Whether the client was told the value of the field while its input was being applied. */
	private boolean _valueSent;

	/** The last input, if it was refused and the client has not finished it, {@code null} otherwise. */
	private RefusedEdit _refusedEdit;

	/** See {@link #setScriptingName(String)}, {@code null} for none. */
	private String _scriptingName;

	/**
	 * Creates a new {@link ReactFormFieldControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 * @param reactModule
	 *        The React module identifier (e.g. "TLTextInput").
	 */
	protected ReactFormFieldControl(ReactContext context, FieldModel model, String reactModule) {
		super(context, model, reactModule);
		_fieldModel = model;
		initFieldState();
		registerModelListeners();
	}

	@Override
	protected void onCleanup() {
		if (_modelListener != null) {
			_fieldModel.removeListener(_modelListener);
			_modelListener = null;
		}
	}

	/**
	 * Populates the initial React state from the {@link FieldModel}.
	 *
	 * <p>
	 * Called from the constructor before the control is attached to any SSE queue, so all
	 * {@link #putState} calls simply store values in the pre-render state map.
	 * </p>
	 */
	private void initFieldState() {
		_knownValue = _fieldModel.getValue();
		// A subclass showing the input in another way is not constructed yet, it shows it itself.
		_shownRejectedInput = rejectedInput();
		putState(FieldState.VALUE__PROP, _shownRejectedInput == null ? _knownValue : _shownRejectedInput);
		setEditable(_fieldModel.isEditable());
		setDisabled(_fieldModel.isDisabled());
		setMandatory(_fieldModel.isMandatory());
		putState(FieldState.NULLABLE__PROP, _fieldModel.isNullable());
		setHasError(_fieldModel.hasError());
		setHasWarnings(_fieldModel.hasWarnings());
		if (_fieldModel.hasError()) {
			setErrorMessage(Resources.getInstance().getString(_fieldModel.getError()));
		}
	}

	/**
	 * Registers a {@link FieldModelListener} that pushes incremental state patches to the React
	 * client whenever the model changes.
	 */
	private void registerModelListeners() {
		_modelListener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				handleValueNotification(source, oldValue, newValue);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				setEditable(editable);
				// While the user edits, value patches are suppressed as redundant echoes (see
				// applyClientValue), so the client's state may lag behind the model. That is
				// harmless as long as the input keeps its own editing surface, but on the mode
				// switch the client re-renders the field from its state. Re-send the value
				// (through the subclass's transformation) so the re-render shows the model's
				// current value.
				_knownValue = source.getValue();
				showModelValue(source, _knownValue, _knownValue);
			}

			@Override
			public void onDisabledChanged(FieldModel source, boolean disabled) {
				setDisabled(disabled);
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				setHasError(source.hasError());
				setHasWarnings(source.hasWarnings());
				if (source.hasError()) {
					setErrorMessage(Resources.getInstance().getString(source.getError()));
				} else {
					setErrorMessage(null);
				}
				setMandatory(source.isMandatory());
				followRejectedInput();
			}
		};
		_fieldModel.addListener(_modelListener);
	}

	/**
	 * Takes over the value of the field model when it reports a change.
	 *
	 * <p>
	 * A listener that is told about a change before this control may change the value again. The
	 * control then learns about that nested change first, and about the change it replaced
	 * afterwards. Such an outdated report is recognized by the model still holding the value the
	 * control took over last; the control then shows this value instead of the reported one.
	 * </p>
	 *
	 * <p>
	 * The values the model holds at the two times are compared, not the held value with the reported
	 * one: a model may report a value in another representation than the one it answers, e.g. a set
	 * of chosen objects it answers as a list.
	 * </p>
	 *
	 * <p>
	 * The held value is sent to the client even if the client has sent the reported one: the client
	 * displays what it sent, which is not what the field holds.
	 * </p>
	 *
	 * <p>
	 * As long as the field holds a {@link FieldModel#getRejectedInput() rejected input}, the control
	 * goes on showing this input.
	 * </p>
	 */
	private void handleValueNotification(FieldModel source, Object oldValue, Object newValue) {
		Object currentValue = source.getValue();
		boolean outdated = Objects.equals(currentValue, _knownValue);
		_knownValue = currentValue;
		if (outdated) {
			_valueSent = true;
			showModelValue(source, currentValue, currentValue);
			return;
		}
		if (_applyingClientValue && Objects.equals(newValue, _clientValue)) {
			// The client already holds exactly this value (it updated optimistically before
			// sending). Echoing it back races with continued typing and corrupts the input
			// (a late echo of an earlier keystroke overwrites newer characters). A server
			// coercion or a dependent change (newValue != the sent value) is still echoed.
			// The server-side state is still updated so later renders and agent
			// observations see the current value — only the patch event is skipped.
			updateStateSilently(() -> showModelValue(source, oldValue, newValue));
			return;
		}
		_valueSent = true;
		showModelValue(source, oldValue, newValue);
	}

	/**
	 * Shows the given value of the field, or the {@link #rejectedInput() rejected input} in its
	 * place.
	 */
	private void showModelValue(FieldModel source, Object oldValue, Object newValue) {
		Object tx = beginUpdate();
		handleModelValueChanged(source, oldValue, newValue);
		if (rejectedInput() != null) {
			showRejectedInput();
		} else if (_shownRejectedInput != null) {
			_shownRejectedInput = null;
			withdrawRejectedInput();
		}
		commitUpdate(tx);
	}

	/**
	 * Shows the input the field has rejected, if there is one, in place of the value.
	 *
	 * <p>
	 * A control that writes the value of the field into its state in a form of its own calls this
	 * method at the end of its constructor. Like that, a control created for a field whose input is
	 * rejected - because the table cell displaying the field is built again, for instance - shows what
	 * the user entered together with the error. After the construction, the control follows the field by
	 * itself.
	 * </p>
	 */
	protected final void showRejectedInput() {
		Object input = rejectedInput();
		_shownRejectedInput = input;
		if (input != null) {
			displayRejectedInput(input);
		}
	}

	/**
	 * Shows the given input, which the field has rejected.
	 *
	 * <p>
	 * By default, the input is shown as {@link FieldState#VALUE__PROP value}: the client displays what
	 * it has sent. When the field no longer holds the rejected input, the control is told the value
	 * of the field anew in {@link #handleModelValueChanged(FieldModel, Object, Object)}. A control
	 * whose value is not what the user enters overrides this method and
	 * {@link #withdrawRejectedInput()}.
	 * </p>
	 *
	 * @param input
	 *        The rejected input, see {@link FieldModel#getRejectedInput()}.
	 */
	protected void displayRejectedInput(Object input) {
		putState(FieldState.VALUE__PROP, input);
	}

	/**
	 * Shows the value of the field again, which no longer holds the
	 * {@link #displayRejectedInput(Object) displayed} rejected input.
	 */
	protected void withdrawRejectedInput() {
		Object value = _fieldModel.getValue();
		handleModelValueChanged(_fieldModel, value, value);
	}

	/**
	 * The rejected input to show: the one the {@link #getFieldModel() field model} holds, as long as
	 * the user can correct it.
	 *
	 * <p>
	 * An input that is none of a client's values is held by a control editing the field in another
	 * way, and not shown.
	 * </p>
	 */
	private Object rejectedInput() {
		if (!_fieldModel.isEditable()) {
			return null;
		}
		Object input = _fieldModel.getRejectedInput();
		boolean clientValue = input instanceof String || input instanceof Number || input instanceof Boolean
			|| input instanceof Collection<?> || input instanceof Map<?, ?>;
		return clientValue ? input : null;
	}

	/**
	 * Brings the display in line with the {@link #rejectedInput() rejected input}, unless the
	 * client's input is being applied: what the client has entered decides at the end, see
	 * {@link #applyInput(Object)}.
	 */
	private void followRejectedInput() {
		if (_applyingInput || Objects.equals(rejectedInput(), _shownRejectedInput)) {
			return;
		}
		if (rejectedInput() != null) {
			showRejectedInput();
		} else {
			_shownRejectedInput = null;
			withdrawRejectedInput();
		}
	}

	/**
	 * Called when the model value changes. Subclasses can override to customize value change
	 * handling (e.g., to send option descriptors instead of raw values).
	 *
	 * @param source
	 *        The field model whose value changed.
	 * @param oldValue
	 *        The previous value.
	 * @param newValue
	 *        The new value.
	 */
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		putState(FieldState.VALUE__PROP, newValue);
	}

	/**
	 * Returns the field model.
	 */
	public FieldModel getFieldModel() {
		return _fieldModel;
	}

	/**
	 * Updates the editable state.
	 */
	protected void setEditable(boolean editable) {
		putState(FieldState.EDITABLE__PROP, editable);
		if (_editModeAdornment != null) {
			_editModeAdornment.setHidden(!editable);
		}
	}

	/**
	 * Updates whether the non-editable field is presented as an inactive input.
	 *
	 * @see FieldModel#isDisabled()
	 */
	protected void setDisabled(boolean disabled) {
		putState(FieldState.DISABLED__PROP, disabled);
	}

	/**
	 * Registers an adornment control (e.g. the languages button of an internationalized field)
	 * that is shown only while the field is {@link FieldModel#isEditable() editable}.
	 */
	public void setEditModeAdornment(ReactControl adornment) {
		_editModeAdornment = adornment;
		adornment.setHidden(!_fieldModel.isEditable());
	}

	/**
	 * Sets the label of the field.
	 *
	 * <p>
	 * A field drawn without a label of its own beside it is named by it: a field showing only a
	 * button, such as a select in the shape
	 * {@link com.top_logic.layout.react.control.select.SelectDisplay#BUTTON}, uses it as the tooltip
	 * and accessible name of the button.
	 * </p>
	 *
	 * @param label
	 *        The label, {@code null} for none.
	 */
	public void setLabel(String label) {
		putState(FieldState.LABEL__PROP, label);
	}

	/**
	 * Sets the name the field is addressed by in recorded scripts and by agents, independent of the
	 * language its label is shown in.
	 *
	 * <p>
	 * A field inside a {@link com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl}
	 * is addressed through the chrome, which carries a name of its own. A field standing on its own,
	 * such as a select in the shape
	 * {@link com.top_logic.layout.react.control.select.SelectDisplay#BUTTON} among the actions of a
	 * group header, is otherwise addressed by its label, which changes with the language.
	 * </p>
	 *
	 * @param scriptingName
	 *        The name, {@code null} to address the field by its label.
	 */
	public void setScriptingName(String scriptingName) {
		_scriptingName = scriptingName;
	}

	@Override
	public String scriptingName() {
		return _scriptingName != null ? _scriptingName : super.scriptingName();
	}

	/**
	 * Updates the placeholder shown while the field is empty (edit mode).
	 *
	 * <p>
	 * Set from the {@link com.top_logic.layout.react.field.FieldSpec} describing the field, so that
	 * every side building a field control can state one, and by a control that computes a
	 * placeholder of its own from the value it displays.
	 * </p>
	 */
	public void setPlaceholder(String placeholder) {
		_placeholder = placeholder;
		updatePlaceholder();
	}

	/**
	 * Shows the value the field inherits while it holds none of its own.
	 *
	 * <p>
	 * By default the inherited value is shown in place of the {@link #setPlaceholder(String)
	 * placeholder}, written by {@link #formatValue(Object)}. A control whose input has no place for
	 * a text where it is empty shows the inherited value in a way of its own.
	 * </p>
	 *
	 * @param fallback
	 *        The inherited value, {@code null} for none: the input shows its
	 *        {@link #setPlaceholder(String) placeholder} again.
	 */
	@Override
	public void setFallbackValue(Object fallback) {
		setFallbackText(formatValue(fallback));
	}

	/**
	 * Shows the given text of an inherited value in place of the {@link #setPlaceholder(String)
	 * placeholder}.
	 *
	 * @param fallbackText
	 *        The text, {@code null} to show the placeholder again.
	 */
	protected void setFallbackText(String fallbackText) {
		_fallbackText = fallbackText;
		updatePlaceholder();
	}

	private void updatePlaceholder() {
		if (_fallbackText != null) {
			showFallbackText(_fallbackText);
		} else {
			showPlaceholder(_placeholder);
		}
	}

	/**
	 * Sends the {@link #setPlaceholder(String) placeholder} to the client.
	 *
	 * @param placeholder
	 *        The text the empty input shows, {@code null} for none.
	 */
	protected void showPlaceholder(String placeholder) {
		putState(FieldState.PLACEHOLDER__PROP, placeholder);
	}

	/**
	 * Sends the text of the inherited value to the client, see {@link #setFallbackText(String)}.
	 *
	 * <p>
	 * By default the text is shown as placeholder of the empty input.
	 * </p>
	 *
	 * @param fallbackText
	 *        The text of the inherited value, not {@code null}.
	 */
	protected void showFallbackText(String fallbackText) {
		putState(FieldState.PLACEHOLDER__PROP, fallbackText);
	}

	/**
	 * The text by which this control displays the given value.
	 *
	 * <p>
	 * Used to show a value that is not the field's own as text, e.g. as its
	 * {@link #setPlaceholder(String) placeholder}, the way the control would show it as its value:
	 * an option by its label, a number or a date in the field's format. Each element of a
	 * collection is formatted by {@link #formatElement(Object)}, the texts are separated by commas.
	 * </p>
	 *
	 * <p>
	 * An object the current user may not discover is written as the
	 * {@link MaskedValues#placeholder() placeholder} of a masked value, see
	 * {@link DiscoverRight#isMasked(Object)}.
	 * </p>
	 *
	 * @param value
	 *        The value to format, may be {@code null}.
	 * @return The text, {@code null} for an empty value.
	 */
	public String formatValue(Object value) {
		if (value instanceof Collection<?> values) {
			if (values.isEmpty()) {
				return null;
			}
			StringBuilder result = new StringBuilder();
			for (Object element : values) {
				String text = maskedElement(element);
				if (text == null || text.isEmpty()) {
					continue;
				}
				if (result.length() > 0) {
					result.append(", ");
				}
				result.append(text);
			}
			return result.length() == 0 ? null : result.toString();
		}
		return maskedElement(value);
	}

	private String maskedElement(Object value) {
		return DiscoverRight.isMasked(value) ? MaskedValues.placeholder() : formatElement(value);
	}

	/**
	 * The text by which this control displays a single value, see {@link #formatValue(Object)},
	 * which calls this method only for a value the current user may discover.
	 *
	 * <p>
	 * By default the label of the value, see {@link MetaLabelProvider}.
	 * </p>
	 *
	 * @param value
	 *        The value, may be {@code null}.
	 * @return The text, {@code null} for {@code null}.
	 */
	protected String formatElement(Object value) {
		if (value == null) {
			return null;
		}
		return MetaLabelProvider.INSTANCE.getLabel(value);
	}

	/**
	 * Sets whether the field is displayed in little room, a table cell for instance.
	 *
	 * <p>
	 * Set from the {@link com.top_logic.layout.react.field.FieldSpec#isCompact() compact} flag of
	 * the specification describing the field. A compact field keeps to the height of a single line
	 * of text where its value allows and reduces its spacing; a control drawing several parts - the
	 * chips of several files, for instance - lets them wrap within the room it has, and a list choosing
	 * several options shows them as one line of text and their chips where it opens. A control that
	 * needs more room than that is not created compact but opened from a preview, see
	 * {@link ReactCompactFieldControl}.
	 * </p>
	 */
	public void setCompact(boolean compact) {
		putState(FieldState.COMPACT__PROP, Boolean.valueOf(compact));
	}

	/**
	 * Whether the field is displayed in little room, see {@link #setCompact(boolean)}.
	 */
	public boolean isCompact() {
		return Boolean.TRUE.equals(getState(FieldState.COMPACT__PROP));
	}

	/**
	 * Shows the given icon inside the input, ahead of what is typed.
	 *
	 * <p>
	 * What kind of input this is, said as a picture: the magnifier of a search box, the envelope of
	 * a mail address. The icon is decoration - it answers no click and carries no accessible name -
	 * so the field is still named by its label or its {@link #setPlaceholder(String) placeholder}.
	 * </p>
	 *
	 * @param icon
	 *        The encoded form of a {@link com.top_logic.layout.basic.ThemeImage}, or {@code null}
	 *        for an input without one. Honoured by the single-line text input.
	 */
	public void setIcon(String icon) {
		putState(TextInputState.ICON__PROP, icon);
	}

	/**
	 * Offers a button that empties the input.
	 *
	 * <p>
	 * The button is shown only while the field holds a value and is
	 * {@link com.top_logic.layout.form.model.FieldModel#isEditable() editable}, and it writes the
	 * empty value at once rather than after the {@link #setDebounce(Long) delay}. For a value that
	 * is taken back as often as it is given - the term a list is searched by - where emptying the
	 * field is a step of its own. Honoured by the inputs the user empties by deleting what is
	 * typed: the text input in a single line or in a text area, the password input and the number
	 * input. A field whose value cannot be deleted
	 * that way - a date, a time of day, a selection - offers the button whenever it is not
	 * {@link #setMandatory(boolean) mandatory}.
	 * </p>
	 */
	public void setClearable(boolean clearable) {
		putState(ClearableFieldState.CLEARABLE__PROP, clearable);
	}

	/**
	 * Holds a typed value back for the given number of milliseconds before sending it, instead of
	 * for the span a typed field uses by default.
	 *
	 * <p>
	 * The time after the last keystroke before what is typed reaches the server. A shorter span
	 * makes an answer computed from the value - the rows a search narrows to - follow the typing
	 * more closely, at the price of more round-trips; a longer one waits for the user to stop.
	 * </p>
	 *
	 * <p>
	 * A field that {@link #setSendValueOnBlur(boolean) sends its value on blur} holds a typed value
	 * back until the field is left or Enter is pressed, whatever the span. A
	 * {@link ReactNumberInputControl number field} given a span in addition stores the number typed
	 * so far after each pause, without rewriting the text being typed.
	 * </p>
	 *
	 * @param debounce
	 *        The span in milliseconds, or {@code null} for the default of the field.
	 */
	public void setDebounce(Long debounce) {
		putState(TypingFieldState.DEBOUNCE_MS__PROP, debounce);
	}

	/**
	 * Renders the field as a multi-line text area with the given number of visible rows.
	 *
	 * @param rows
	 *        The number of visible text rows.
	 */
	public void setMultiline(int rows) {
		_multiline = true;
		putState(TextInputState.MULTILINE__PROP, Boolean.TRUE);
		putState(TextInputState.ROWS__PROP, Integer.valueOf(rows));
	}

	/**
	 * Shows the text of a {@link #setMultiline(int) multi-line} field as it is written: in a font of
	 * fixed width, without wrapping its lines.
	 *
	 * @see TextInputState#PREFORMATTED__PROP
	 */
	public void setPreformatted(boolean preformatted) {
		putState(TextInputState.PREFORMATTED__PROP, Boolean.valueOf(preformatted));
	}

	/**
	 * Names every invisible character of the text where it stands, as long as the field is not
	 * editable.
	 *
	 * @see TextInputState#MARK_INVISIBLE__PROP
	 */
	public void setMarkInvisible(boolean markInvisible) {
		putState(TextInputState.MARK_INVISIBLE__PROP, Boolean.valueOf(markInvisible));
	}

	/**
	 * Whether the field is rendered as a multi-line text area.
	 *
	 * @see #setMultiline(int)
	 */
	protected final boolean isMultiline() {
		return _multiline;
	}

	/**
	 * Whether this control takes a whole row of a form where the form leaves that to the field.
	 *
	 * <p>
	 * True for a control whose content is shown best as wide as the form, e.g. an image. A form
	 * that states for the field whether it takes a whole row decides instead.
	 * </p>
	 */
	public boolean prefersWholeLine() {
		return false;
	}

	/**
	 * Whether the user says when the value entered in this field is complete, instead of every
	 * change of the value being complete in itself.
	 *
	 * <p>
	 * True for a field the user types in: what is typed is complete when Enter is pressed, not
	 * while it is still being written. A field that is clicked or picked from - a checkbox, a
	 * dropdown, a date picker - has no such gesture, and there every value the user produces is
	 * already the finished one.
	 * </p>
	 */
	public boolean hasSubmitGesture() {
		return false;
	}

	/**
	 * Registers the listener reporting the value the user has finished entering.
	 *
	 * <p>
	 * The value has reached the {@link #getFieldModel() field model} before the listener runs, so
	 * everything bound to the field sees it. Only a field that
	 * {@link #hasSubmitGesture() has a submit gesture} reports here; for any other field the value
	 * itself is what to follow.
	 * </p>
	 *
	 * @param listener
	 *        Receives the submitted value and performs what the submit triggers; a failure it
	 *        throws is reported as the failure of the client's submit. {@code null} to stop
	 *        reporting submits.
	 */
	public void setSubmitListener(Consumer<Object> listener) {
		_submitListener = listener;
		putState(FieldState.SUBMIT_ON_ENTER__PROP, Boolean.valueOf(listener != null && hasSubmitGesture()));
	}

	/**
	 * Whether the user finishes an edit of this field with a gesture of its own, and the client
	 * reports each finished edit with the {@link #COMMIT_COMMAND}.
	 *
	 * <p>
	 * True for a field whose value is typed: an edit is finished when the field is left after a
	 * change, and by Enter in a single-line input. A field that is clicked or picked from has no such
	 * gesture; there every value the user produces is a finished edit of its own.
	 * </p>
	 */
	public boolean commitsEdits() {
		return false;
	}

	/**
	 * Registers the listener reporting each edit the user has finished.
	 *
	 * <p>
	 * Only a field that {@link #commitsEdits() commits edits} reports here: the client is asked to
	 * send the {@link #COMMIT_COMMAND} once a listener is set. The value of the edit has reached the
	 * {@link #getFieldModel() field model} before the listener runs.
	 * </p>
	 *
	 * @param listener
	 *        Receives the value of the field and performs what the finished edit triggers; a
	 *        failure it throws is reported as the failure of the client's commit. {@code null} to
	 *        stop reporting finished edits.
	 */
	public void setCommitListener(Consumer<Object> listener) {
		_commitListener = listener;
		updateCommitEdits();
	}

	/**
	 * Whether the field needs the {@link #COMMIT_COMMAND} for work of its own in
	 * {@link #onCommit()}, whether or not a {@link #setCommitListener(Consumer) commit listener} is
	 * set.
	 */
	protected boolean needsCommits() {
		return false;
	}

	/**
	 * Tells the client whether to send the {@link #COMMIT_COMMAND}: for a field that
	 * {@link #commitsEdits() commits edits}, as long as a {@link #setCommitListener(Consumer) commit
	 * listener} is set or the field {@link #needsCommits() needs commits} itself.
	 */
	protected final void updateCommitEdits() {
		putState(TypingFieldState.COMMIT_EDITS__PROP,
			Boolean.valueOf(commitsEdits() && (_commitListener != null || needsCommits())));
	}

	/**
	 * Holds a typed value back until the field loses focus or Enter is pressed in a single-line
	 * input, instead of sending it while the user is still typing.
	 *
	 * <p>
	 * For a field whose {@link com.top_logic.layout.form.model.FieldModel} rewrites the text it is
	 * given rather than storing it verbatim - a value parsed and re-formatted through a format, say.
	 * Such a field cannot be round-tripped mid-edit at all: the round-trip re-renders it from the
	 * normalized value, which throws away what was being typed. A comma separated list shows it
	 * plainly - pausing after {@code "red, "} would send that text, which parses to one element and
	 * formats back to {@code "red"}, taking the comma and the space out from under the cursor. The
	 * same holds for a field whose value is stored at once: a half-typed value must not be stored.
	 * </p>
	 *
	 * <p>
	 * Nothing typed is lost: the held value is sent when the field loses focus or with Enter, before
	 * any action command the user triggers meanwhile, and if the field is unmounted mid-edit. What it does cost
	 * is server-side feedback while typing - an error from the model shows up when the field is
	 * left, not during. That is the trade this is for; a field whose model keeps what it is given
	 * until the user saves should keep the default debounce instead. A control whose value is not
	 * typed ignores the setting.
	 * </p>
	 */
	public void setSendValueOnBlur(boolean sendOnBlur) {
		putState(TypingFieldState.SEND_VALUE_ON_BLUR__PROP, sendOnBlur);
	}

	/**
	 * The display of a field beyond the value it holds: the icon it carries, whether it offers a
	 * button that empties it, how long it waits before sending what is typed, and whether it is
	 * displayed in little room.
	 *
	 * <p>
	 * Each of these is how the input looks and how fast it reports, not what it says. The
	 * {@link FieldState#PLACEHOLDER__PROP placeholder} stays in the projection instead, being the text a
	 * label-less input names itself by, which is what an agent reads to tell one input from
	 * another.
	 * </p>
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), TextInputState.ICON__PROP,
			ClearableFieldState.CLEARABLE__PROP, TypingFieldState.DEBOUNCE_MS__PROP,
			TypingFieldState.SEND_WHILE_TYPING__PROP, FieldState.COMPACT__PROP);
	}

	/**
	 * Updates the mandatory state.
	 */
	protected void setMandatory(boolean mandatory) {
		putState(FieldState.MANDATORY__PROP, mandatory);
	}

	/**
	 * Updates the error flag.
	 */
	protected void setHasError(boolean hasError) {
		putState(FieldState.HAS_ERROR__PROP, hasError);
	}

	/**
	 * Updates the warnings flag.
	 */
	protected void setHasWarnings(boolean hasWarnings) {
		putState(FieldState.HAS_WARNINGS__PROP, hasWarnings);
	}

	/**
	 * Updates the error message.
	 */
	protected void setErrorMessage(String message) {
		putState(FieldState.ERROR_MESSAGE__PROP, message);
	}

	/**
	 * Handles value changes from the React client.
	 *
	 * <p>
	 * The value is typed as {@link String} here, which fits text-like fields. A field whose value is
	 * a different JSON type (e.g. a checkbox's {@code boolean}) declares its own handler with its
	 * own typed arguments — the field value is polymorphic and cannot be one shared type — and
	 * passes the raw value to {@link #clientValueChanged(Object)}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_VALUE_CHANGED)
	final void handleValueChanged(FieldValueArguments args) {
		clientValueChanged(args.getValue());
	}

	/**
	 * Handles the value typed so far, which the client reports while the user is still typing, see
	 * {@link #applyTypedValue(Object)}.
	 *
	 * <p>
	 * The command is technical: a script records the {@link #CMD_VALUE_CHANGED} that finishes the
	 * edit.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_VALUE_TYPED, technical = true)
	final void handleValueTyped(FieldValueArguments args) {
		if (!acceptsClientValue()) {
			refuseInput();
			return;
		}
		applyTypedValue(args.getValue());
	}

	/**
	 * Handles the commit the client sends when the user has finished an edit: runs
	 * {@link #onCommit()}, then reports the value to the {@link #setCommitListener(Consumer) commit
	 * listener}.
	 *
	 * <p>
	 * The value of the edit has already reached the {@link #getFieldModel() field model}: the client
	 * sends a value still held back before the commit. A failure of the listener is the failure of
	 * the commit, so that a refusal is shown to the user.
	 * </p>
	 *
	 * <p>
	 * Nothing is finished by the commit of an edit whose value was refused: the field holds its former
	 * value. If the refusal asks about unsaved changes, the edit is finished once the user has given
	 * them up and the value is stored.
	 * </p>
	 */
	@ReactCommandHandler(COMMIT_COMMAND)
	final void handleCommit() {
		if (!acceptsClientValue()) {
			refuseInput();
			return;
		}
		RefusedEdit refused = _refusedEdit;
		if (refused != null) {
			refused._finished = true;
			_refusedEdit = null;
			return;
		}
		finishEdit();
	}

	private void finishEdit() {
		onCommit();
		Consumer<Object> listener = _commitListener;
		if (listener == null) {
			return;
		}
		listener.accept(_fieldModel.getValue());
	}

	/**
	 * Handles the submit the client sends when the user has finished entering a value: stores the
	 * value like a {@link #CMD_VALUE_CHANGED}, then reports it to the
	 * {@link #setSubmitListener(Consumer) submit listener}, whose failure is the failure of the
	 * submit. If storing the value asks about unsaved changes, the value is reported once it is stored.
	 */
	@ReactCommandHandler(SUBMIT_COMMAND)
	final void handleSubmit(FieldSubmitArguments args) {
		if (!acceptsClientValue()) {
			refuseInput();
			return;
		}
		try {
			applyInput(args.getValue());
		} catch (ChannelVetoException ex) {
			throw ex.followedBy(this::reportSubmit);
		}
		reportSubmit();
	}

	private void reportSubmit() {
		Consumer<Object> listener = _submitListener;
		if (listener == null) {
			return;
		}
		listener.accept(_fieldModel.getValue());
	}

	/**
	 * The single entry for a value arriving from a client, applying it only if the field
	 * {@link #acceptsClientValue() accepts client values}.
	 *
	 * <p>
	 * A field whose value type needs its own command arguments funnels them through here rather
	 * than writing the model itself, so that the acceptance check cannot be forgotten by a new
	 * field variant. What happens with an accepted value is {@link #applyRawClientValue(Object)}.
	 * A value the field does not accept is refused, see {@link #refuseInput()}.
	 * </p>
	 *
	 * @param rawValue
	 *        The unparsed value as sent by the client.
	 */
	protected final void clientValueChanged(Object rawValue) {
		if (!acceptsClientValue()) {
			refuseInput();
			return;
		}
		applyInput(rawValue);
	}

	/**
	 * Applies an {@link #acceptsClientValue() accepted} input through
	 * {@link #applyRawClientValue(Object)}.
	 *
	 * <p>
	 * An input the control or the field model rejects is held by the model as the client has sent it,
	 * see {@link FieldModel#getRejectedInput()}, even where only the error was set.
	 * </p>
	 *
	 * <p>
	 * The client shows what it has sent, so the rejected input, or the value accepted after one, is
	 * recorded in the state without sending it back, see {@link #applyClientValue(Object)}. An
	 * exception is a text the field shows in another form, see {@link #sendRewrittenText(Object)}.
	 * </p>
	 */
	private void applyInput(Object rawValue) {
		applyInput(rawValue, () -> applyRawClientValue(rawValue));
		sendRewrittenText(rawValue);
	}

	/**
	 * Stores a value read from a text the user is still typing, for an implementation of
	 * {@link #applyTypedValue(Object)}.
	 *
	 * <p>
	 * The text the field shows for the value is recorded in the state, but not sent: the client goes
	 * on showing what is typed. A value the field model holds instead of the given one is sent as
	 * usual.
	 * </p>
	 *
	 * @param rawValue
	 *        The text as the client has sent it.
	 * @param value
	 *        The value it denotes.
	 */
	protected final void storeTypedValue(Object rawValue, Object value) {
		applyInput(rawValue, () -> {
			_fieldModel.discardRejectedInput();
			applyClientValue(value);
		});
	}

	/**
	 * Runs the given application of an input, and lets the field model hold the input if it is
	 * rejected.
	 */
	private void applyInput(Object rawValue, Runnable application) {
		boolean before = _applyingInput;
		_valueSent = false;
		ResKey formerError = _fieldModel.getRejectedInput() == null ? _fieldModel.getInputError() : null;
		_applyingInput = true;
		_refusedEdit = null;
		try {
			application.run();

			ResKey error = _fieldModel.getInputError();
			if (error != null && !error.equals(formerError) && _fieldModel.getRejectedInput() == null) {
				_fieldModel.rejectInput(error, rawValue);
			}
		} catch (ChannelVetoException ex) {
			throw refuseEdit(new RefusedEdit(), ex);
		} catch (RuntimeException ex) {
			_refusedEdit = new RefusedEdit();
			throw ex;
		} finally {
			_applyingInput = before;
			updateStateSilently(this::followRejectedInput);
		}
	}

	/**
	 * Holds back the end of the edit until the user has answered the given question about its value.
	 *
	 * @return The question to ask.
	 */
	private ChannelVetoException refuseEdit(RefusedEdit refused, ChannelVetoException ex) {
		_refusedEdit = refused;
		ChannelVetoException veto = ex.withContinuation(() -> {
			dropRefusedEdit(refused);
			try {
				ex.getContinuation().run();
			} catch (ChannelVetoException again) {
				throw refuseEdit(refused, again);
			}
			if (refused._finished) {
				finishEdit();
			}
		});
		veto.addRollback(() -> dropRefusedEdit(refused));
		return veto;
	}

	private void dropRefusedEdit(RefusedEdit refused) {
		if (_refusedEdit == refused) {
			_refusedEdit = null;
		}
	}

	/**
	 * Sends the text the field shows to the client that has entered the same value in another form,
	 * e.g. {@code 10} for {@code 10,00}.
	 *
	 * <p>
	 * The value of the field does not change by such an input, so the field model reports nothing.
	 * Only a field that {@link #setSendValueOnBlur(boolean) holds a typed value back} until the edit
	 * is finished is told: in any other one, the user may still be typing the text that would be replaced.
	 * </p>
	 *
	 * @param rawValue
	 *        The input as the client has sent it.
	 */
	private void sendRewrittenText(Object rawValue) {
		if (_valueSent || !Boolean.TRUE.equals(getState(TypingFieldState.SEND_VALUE_ON_BLUR__PROP))) {
			return;
		}
		Object shown = getState(FieldState.VALUE__PROP);
		if (isText(rawValue) && isText(shown)
			&& !StringServices.nonNull((String) rawValue).equals(StringServices.nonNull((String) shown))) {
			putState(FieldState.VALUE__PROP, shown);
		}
	}

	private static boolean isText(Object value) {
		return value == null || value instanceof String;
	}

	/**
	 * Refuses an input the field does not {@link #acceptsClientValue() accept}.
	 *
	 * <p>
	 * Sent by the client rendering the field, the input is dropped silently: that client lags
	 * behind the server, see {@link #acceptsClientValue()}. Sent by a headless consumer - an agent
	 * or a replayed script -, it is refused with the {@link #scriptingCommandState(String) state}
	 * the field is in, so that the consumer learns that its value was not taken.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         The refusal, unless the input comes from the client.
	 */
	protected final void refuseInput() {
		if (!isClientDispatch()) {
			throw CommandErrors.notExecutable(NOT_EDITABLE);
		}
	}

	/**
	 * The commands the field offers while it does not {@link #acceptsClientValue() accept input},
	 * e.g. following the link of a displayed value.
	 *
	 * <p>
	 * Every other command of a field enters or completes an input, so it is not executable while
	 * the field takes none, see {@link #scriptingCommandState(String)}.
	 * </p>
	 *
	 * @return The commands of the display; empty by default.
	 */
	protected Set<String> scriptingDisplayCommands() {
		return Set.of();
	}

	/**
	 * The input commands are executable only while the field {@link #acceptsClientValue() accepts
	 * input}: a read-only or disabled field offers no input, see
	 * {@link #scriptingDisplayCommands()}.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (!acceptsClientValue() && !scriptingDisplayCommands().contains(command)) {
			return NOT_EDITABLE;
		}
		return super.scriptingCommandState(command);
	}

	/**
	 * Applies a value the field {@link #acceptsClientValue() accepts}, parsing it through
	 * {@link #parseClientValue(Object)}.
	 *
	 * <p>
	 * The hook for a field that does more than parse and set. An input that is no value is
	 * {@link FieldModel#rejectInput(ResKey, Object) rejected}, an accepted one
	 * {@link FieldModel#discardRejectedInput() discards} a rejected input before its value is set. It
	 * runs below the acceptance check, so an override cannot write the model of a field that takes no
	 * client input.
	 * </p>
	 *
	 * @param rawValue
	 *        The unparsed value as sent by the client.
	 */
	protected void applyRawClientValue(Object rawValue) {
		applyClientValue(parseClientValue(rawValue));
	}

	/**
	 * Takes over what the user has typed so far, while the edit goes on.
	 *
	 * <p>
	 * The hook for a field that {@link TypingFieldState#SEND_WHILE_TYPING__PROP sends while typing}.
	 * An input that denotes a value is stored with {@link #storeTypedValue(Object, Object)}; one that
	 * does not is no error, since the user may be about to complete it. Runs below the acceptance
	 * check, like {@link #applyRawClientValue(Object)}. Does nothing unless a field overrides it.
	 * </p>
	 *
	 * @param rawValue
	 *        The unparsed value as sent by the client.
	 */
	protected void applyTypedValue(Object rawValue) {
		// The value of a plain field arrives when the edit is finished.
	}

	/**
	 * Reacts to the client committing the edited value, once per edit rather than per keystroke.
	 *
	 * <p>
	 * Runs below the acceptance check, like {@link #applyRawClientValue(Object)}. Does nothing
	 * unless a field overrides it.
	 * </p>
	 */
	protected void onCommit() {
		// Nothing to commit for a plain field.
	}

	/**
	 * Whether a value arriving from a client may be written to the {@link #getFieldModel() field
	 * model}.
	 *
	 * <p>
	 * A non-{@link FieldModel#isEditable() editable} field is not written: the value either comes
	 * from a client whose display lags behind the server (e.g. an editor flushing its content on
	 * blur while the same interaction already left edit mode), or from a client that sends a value
	 * the user interface does not offer at all. The model must not be modified outside an edit
	 * session, so the value is dropped.
	 * </p>
	 *
	 * <p>
	 * A field that edits a model of its own beyond {@link #getFieldModel()} narrows this.
	 * </p>
	 */
	protected boolean acceptsClientValue() {
		return _fieldModel.isEditable();
	}

	/**
	 * Applies a {@code valueChanged} value to the field model, suppressing the redundant echo of
	 * exactly this value back to the client that already holds it (see the model listener in
	 * {@link #registerModelListeners()}). Subclasses that handle {@code valueChanged} with their own
	 * typed arguments call this so they share the same anti-echo behavior.
	 *
	 * <p>
	 * The suppressed echo is recorded as a silent state change; when the command was dispatched
	 * programmatically (script replay, headless interface) rather than by the browser, the framework
	 * resends the control state after the command, so the value still reaches the client — see
	 * {@link #executeCommand(String, java.util.Map)}.
	 * </p>
	 *
	 * @param value
	 *        The parsed value to set.
	 */
	protected void applyClientValue(Object value) {
		if (!acceptsClientValue()) {
			return;
		}
		_clientValue = value;
		_applyingClientValue = true;
		try {
			_fieldModel.setValue(value);
		} finally {
			_applyingClientValue = false;
			_clientValue = null;
		}
	}

	/**
	 * Records consecutive {@link #CMD_VALUE_CHANGED} edits of this field as a single coalescing step
	 * (the latest value supersedes the prior ones), so an uninterrupted edit is one recorded value —
	 * the successor to the legacy {@code FormInput} — rather than one step per keystroke.
	 */
	@Override
	public RecordedCommand recordCommand(String command, Map<String, Object> arguments) {
		if (CMD_VALUE_CHANGED.equals(command)) {
			return new RecordedCommand(commandItem(command, arguments), true);
		}
		return super.recordCommand(command, arguments);
	}

	/**
	 * Parses the raw client value into the appropriate typed value.
	 *
	 * <p>
	 * Subclasses override for type-specific parsing. Default returns raw value.
	 * </p>
	 *
	 * @param rawValue
	 *        The value sent by the React client (typically a JSON-typed value).
	 * @return The parsed value suitable for the field model.
	 */
	protected Object parseClientValue(Object rawValue) {
		return rawValue;
	}

	/**
	 * An input of the client whose value was refused.
	 */
	private static final class RefusedEdit {

		/** Whether the client has {@link ReactFormFieldControl#COMMIT_COMMAND finished} the edit. */
		boolean _finished;
	}

}
