/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.util.Utils;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.ButtonSize;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.common.TextOverflow;
import com.top_logic.layout.react.control.common.TextTone;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * A field displayed in little room: a one-line preview of its value and a button opening the full
 * editor of the value in a dialog.
 *
 * <p>
 * For a field whose editor needs more room than a {@link FieldSpec#isCompact() compact} display
 * offers - a multi-line text in a table cell, the list of the values of a multi-valued field. The
 * preview is truncated with an ellipsis where it is wider than the available space. It follows
 * every change of the field's value and of what it shows of the objects in the value - their names,
 * and whether the user may see them -, see {@link #setModelDisplay(ModelDisplay)}.
 * </p>
 *
 * <p>
 * What the dialog edits and what its buttons do is an {@link EditorSession}, opened by an
 * {@link Editing} each time the dialog opens: OK {@link EditorSession#apply() applies} the edit and
 * keeps the dialog open as long as the edit is not valid, Cancel and the close button of the
 * window {@link EditorSession#revert() revert} it. A field that may not be edited is shown
 * read-only in the dialog, which then only offers to close it. The preview is updated when the
 * dialog closes.
 * </p>
 *
 * <p>
 * A field that may be edited is displayed like an input field, its opener inside the frame offering
 * to edit the value. A field that may not be edited is displayed as plain text with an opener
 * offering to show the value, which stays unobtrusive until the user points at the field or moves
 * the keyboard focus to it. A field that may not be edited offers no opener where the dialog would
 * show nothing more than the preview: while the field holds no value - what counts as none is
 * decided per kind of value, an HTML text without text and images for instance - and where the
 * {@link #setPreviewShowsAll(boolean) preview shows the whole value}. The opener appears as soon as
 * the field becomes editable.
 * </p>
 *
 * <p>
 * The {@link #ReactCompactFieldControl(ReactContext, FieldModel, String, Function, Predicate, EditorFactory)
 * editing of a value} works on a copy of the value. OK writes the copy to the field, Cancel
 * discards it, so the field changes once, when the user confirms. OK keeps the dialog open as long
 * as the copy is not valid: while the editor reports an error, or while a mandatory field is
 * empty and inherits no value.
 * </p>
 *
 * <p>
 * While the field holds no value of its own, the preview shows the value it
 * {@link #setFallbackValue(Object) inherits}, set apart from an own value by the
 * {@link TextTone#PLACEHOLDER color} of a placeholder, and so does the editor in the dialog.
 * </p>
 *
 * <p>
 * Composed from existing controls: a {@code TLStack} row of a {@code TLText} preview and an
 * icon-only {@code TLButton}, and a {@code TLWindow} dialog holding the editor.
 * </p>
 */
public class ReactCompactFieldControl extends ReactStackControl implements InheritedValueDisplay {

	/**
	 * Creates the editor displayed in the dialog of a {@link ReactCompactFieldControl}.
	 */
	@FunctionalInterface
	public interface EditorFactory {

		/**
		 * Creates the editor of the given value.
		 *
		 * @param context
		 *        The context to create the editor in.
		 * @param model
		 *        Holds the edited copy of the value.
		 * @return The editor control.
		 */
		ReactControl createEditor(ReactContext context, FieldModel model);

	}

	/**
	 * The edit taking place in the dialog of a {@link ReactCompactFieldControl}, from opening the
	 * dialog until it is closed.
	 */
	public interface EditorSession {

		/**
		 * Creates the editor displayed in the dialog.
		 *
		 * @param context
		 *        The context to create the editor in.
		 * @param closeDialog
		 *        Closes the dialog without applying or reverting anything, for an edit that ends
		 *        while the dialog is open.
		 * @return The editor control.
		 */
		ReactControl createEditor(ReactContext context, Runnable closeDialog);

		/**
		 * Applies the edit, when the user confirms the dialog.
		 *
		 * <p>
		 * An edit that is not valid is not applied, and the dialog stays open for the user to
		 * correct it: the session either returns {@code false} when the editor displays what is
		 * wrong, or throws a {@link TopLogicException} naming the problems.
		 * </p>
		 *
		 * @return Whether the edit was valid and is applied, so the dialog closes.
		 * @throws TopLogicException
		 *         If the edit is not valid and the exception names what is wrong, or if the editor
		 *         holds input it could not commit, see {@link PendingInput#commitPendingInput()}.
		 *         Nothing is applied, and the dialog stays open.
		 */
		boolean apply();

		/**
		 * Discards the edit, when the user cancels or closes the dialog.
		 */
		void revert();

		/**
		 * Tells the editor the value the field inherits while it holds none of its own, see
		 * {@link ReactCompactFieldControl#setFallbackValue(Object)}.
		 *
		 * <p>
		 * Called after the editor was created and whenever the inherited value changes. By default,
		 * the editor finds the inherited value itself.
		 * </p>
		 *
		 * @param fallback
		 *        The inherited value, {@code null} for none.
		 */
		default void setFallbackValue(Object fallback) {
			// The editor finds the inherited value itself.
		}

	}

	/**
	 * Opens the {@link EditorSession} of a dialog of a {@link ReactCompactFieldControl}.
	 */
	@FunctionalInterface
	public interface Editing {

		/**
		 * Opens the edit taking place in a dialog that is about to open.
		 *
		 * @param model
		 *        The field model holding the displayed value.
		 * @param editable
		 *        Whether the value may be edited; otherwise the editor displays the value only.
		 * @return The session of the dialog.
		 */
		EditorSession open(FieldModel model, boolean editable);

	}

	/** CSS class of the control: a compact field. */
	private static final String CSS_FIELD = "tl-compact-field";

	/**
	 * CSS class of a field that may be edited, displayed like an input field: the frame of an
	 * input, which in a table cell is the cell-filling input of the other cell editors.
	 */
	private static final String CSS_FIELD_EDIT = "tl-field";

	/** State word of a field that may be edited. */
	private static final String STATE_EDIT = "edit";

	/**
	 * State word of a field that may be edited and requires a value.
	 *
	 * <p>
	 * A state word instead of <code>aria-required</code>: the root has the role
	 * <code>group</code>, which does not allow it (ARIA 1.2).
	 * </p>
	 */
	private static final String STATE_REQUIRED = "required";

	/** CSS class of the preview of the value. */
	private static final String CSS_PREVIEW = "tl-compact-field__preview";

	/** CSS class of the button opening the dialog. */
	private static final String CSS_OPENER = "tl-compact-field__opener";

	/** CSS class of the button of a field that may not be edited: shown on pointing at the field. */
	private static final String CSS_OPENER_REVEALED = CSS_OPENER + " tl-reveal-on-hover";

	/** The width the dialog opens with. */
	private static final DisplayDimension DIALOG_WIDTH = DisplayDimension.px(640);

	private final FieldModel _model;

	private final String _label;

	private final Function<Object, String> _previewText;

	private final Predicate<Object> _isEmpty;

	private final Editing _editing;

	private final ReactTextControl _preview;

	private final ReactButtonControl _opener;

	/**
	 * Describes the value and displays the description.
	 *
	 * @see #setModelDisplay(ModelDisplay)
	 */
	private Runnable _previewUpdate;

	/** Whether the value has no content to display. */
	private boolean _empty;

	private FieldModelListener _modelListener;

	private boolean _previewShowsAll;

	/** See {@link #setFallbackValue(Object)}. */
	private Object _fallback;

	/** Whether the preview shows the inherited value. */
	private boolean _inheritedShown;

	/** The edit in the open dialog, {@code null} while the dialog is closed. */
	private EditorSession _session;

	private DisplayDimension _dialogWidth = DIALOG_WIDTH;

	private DisplayDimension _dialogHeight;

	/**
	 * Creates a {@link ReactCompactFieldControl}.
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param model
	 *        Holds the displayed value.
	 * @param label
	 *        The label of the field, naming the dialog, or {@code null} for a generic title.
	 * @param previewText
	 *        Produces the single line of text standing for a value of the field.
	 * @param isEmpty
	 *        Whether a value of the field has no content to display.
	 * @param editorFactory
	 *        Creates the editor of a copy of the value displayed in the dialog.
	 */
	public ReactCompactFieldControl(ReactContext context, FieldModel model, String label,
			Function<Object, String> previewText, Predicate<Object> isEmpty, EditorFactory editorFactory) {
		this(context, model, label, previewText, isEmpty, bufferedEditing(editorFactory, isEmpty));
	}

	/**
	 * Creates a {@link ReactCompactFieldControl} whose dialog edits what the given
	 * {@link Editing} opens.
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param model
	 *        Holds the displayed value.
	 * @param label
	 *        The label of the field, naming the dialog, or {@code null} for a generic title.
	 * @param previewText
	 *        Produces the single line of text standing for a value of the field.
	 * @param isEmpty
	 *        Whether a value of the field has no content to display. A field that may not be
	 *        edited offers no dialog for such a value.
	 * @param editing
	 *        Opens the edit taking place in the dialog.
	 */
	public ReactCompactFieldControl(ReactContext context, FieldModel model, String label,
			Function<Object, String> previewText, Predicate<Object> isEmpty, Editing editing) {
		super(context, StackDirection.ROW, StackGap.COMPACT, StackAlign.CENTER, false, List.of());
		_model = model;
		_label = label;
		_previewText = previewText;
		_isEmpty = isEmpty;
		_editing = editing;

		_preview = new ReactTextControl(context, "");
		// A preview cut off by the ellipsis offers its full text as tooltip.
		_preview.setOverflow(TextOverflow.ELLIPSIS);
		_preview.setCssClass(CSS_PREVIEW);

		_opener = new ReactButtonControl(context, null,
			ctx -> {
				if (!isOpenerShown()) {
					// A click from a client whose display lags behind: there is nothing to open.
					return;
				}
				openEditor(ctx);
			});
		_opener.setDisplayMode(ButtonDisplayMode.ICON_ONLY);
		_opener.setAppearance(ButtonAppearance.GHOST);
		_opener.setSize(ButtonSize.SMALL);
		updateDisplay();
		setModelDisplay(ModelDisplay.ofField(model));

		setChildren(List.of(_preview, _opener));
		setGrowFirst(true);

		_modelListener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				updatePreview();
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				updateDisplay();
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// A changed mandatory flag is reported as a change of the validation.
				updateDisplay();
			}
		};
		_model.addListener(_modelListener);
	}

	/**
	 * The field model holding the displayed value.
	 */
	public FieldModel getFieldModel() {
		return _model;
	}

	/**
	 * Whether the button opening the dialog is offered.
	 *
	 * <p>
	 * It is while the field may be edited. Otherwise only where the dialog shows more than the
	 * preview: the field holds a value, and the preview does not {@link #setPreviewShowsAll(boolean)
	 * show all} of it.
	 * </p>
	 */
	public boolean isOpenerShown() {
		return !_opener.isHidden();
	}

	/**
	 * Whether the preview shows the whole value.
	 *
	 * @see #setPreviewShowsAll(boolean)
	 */
	public boolean isPreviewShowsAll() {
		return _previewShowsAll;
	}

	/**
	 * Sets whether the preview shows the whole value, so that a field that may not be edited needs
	 * no dialog to show it.
	 *
	 * <p>
	 * So for the values of a multi-valued field that each fit a line of text, numbers or dates for
	 * instance: the preview lists them all, and where it is cut off, the full text is offered as its
	 * tooltip. While the field may be edited, the dialog is still offered, since it is where the
	 * values are edited.
	 * </p>
	 */
	public void setPreviewShowsAll(boolean previewShowsAll) {
		_previewShowsAll = previewShowsAll;
		updateDisplay();
	}

	/**
	 * Names every invisible character of the preview where it stands.
	 *
	 * @see ReactTextControl#setMarkInvisible(boolean)
	 */
	public void setMarkInvisible(boolean markInvisible) {
		_preview.setMarkInvisible(markInvisible);
	}

	/**
	 * Sets how the control reads what the preview shows of the value, and how it follows the changes
	 * of what it has read.
	 *
	 * <p>
	 * To be set once, when the control is created. By default, the field decides, see
	 * {@link ModelDisplay#ofField(FieldModel)}.
	 * </p>
	 */
	public void setModelDisplay(ModelDisplay modelDisplay) {
		_previewUpdate = modelDisplay.observe(this, this::describeValue, this::showValue);
		updatePreview();
	}

	/**
	 * Shows the preview of the inherited value while the field holds none of its own, in the
	 * {@link TextTone#PLACEHOLDER color} of a placeholder. An open dialog shows it in its editor.
	 */
	@Override
	public void setFallbackValue(Object fallback) {
		_fallback = fallback;
		if (_session != null) {
			_session.setFallbackValue(fallback);
		}
		updatePreview();
	}

	/**
	 * What the control shows of the value.
	 *
	 * @param preview
	 *        The text standing for the value, or for the inherited one.
	 * @param empty
	 *        Whether the value has no content to display.
	 * @param inherited
	 *        Whether the preview shows the inherited value.
	 */
	private record Description(String preview, boolean empty, boolean inherited) {
		// Pure value.
	}

	/** Describes the value, {@code null} while the value {@link ModelDisplay#isDeleted(Object) is deleted}. */
	private Description describeValue() {
		Object value = ModelDisplay.valueOf(_model);
		if (ModelDisplay.isDeleted(value)) {
			return null;
		}
		boolean empty = _isEmpty.test(value);
		boolean inherited = _fallback != null && (empty || Utils.isEmpty(value));
		return new Description(_previewText.apply(inherited ? _fallback : value), empty, inherited);
	}

	private void showValue(Description description) {
		if (description != null) {
			_preview.setText(description.preview());
			if (description.inherited() != _inheritedShown) {
				_inheritedShown = description.inherited();
				_preview.setTone(_inheritedShown ? TextTone.PLACEHOLDER : TextTone.PRIMARY);
			}
			_empty = description.empty();
			updateDisplay();
		}
	}

	/**
	 * Displays the field the way its editability asks for, and offers the opener where the dialog
	 * has something to show: the editor entering a value, or more of the value than the preview
	 * shows.
	 */
	private void updateDisplay() {
		boolean editable = _model.isEditable();
		boolean required = editable && _model.isMandatory();
		setCssClass(editable ? CSS_FIELD + ' ' + CSS_FIELD_EDIT : CSS_FIELD);
		setStateWords(editable ? (required ? STATE_EDIT + ' ' + STATE_REQUIRED : STATE_EDIT) : null);
		_opener.setCssClass(editable ? CSS_OPENER : CSS_OPENER_REVEALED);

		Resources resources = Resources.getInstance();
		_opener.setImage(editable ? Icons.COMPACT_FIELD_EDIT : Icons.COMPACT_FIELD_VIEW);
		// The root (a group) cannot carry aria-required, so the opener names the requirement.
		_opener.setLabel(resources.getString(required ? I18NConstants.COMPACT_FIELD_EDIT_REQUIRED_BUTTON
			: editable ? I18NConstants.COMPACT_FIELD_EDIT_BUTTON : I18NConstants.COMPACT_FIELD_VIEW_BUTTON));
		_opener.setHidden(!editable && (_previewShowsAll || _empty));
	}

	/**
	 * Sets the size the dialog opens with.
	 *
	 * @param width
	 *        The width of the dialog, {@code null} for the default width.
	 * @param height
	 *        The height of the dialog, {@code null} for a height following its content.
	 */
	public void setDialogSize(DisplayDimension width, DisplayDimension height) {
		_dialogWidth = width != null ? width : DIALOG_WIDTH;
		_dialogHeight = height;
	}

	/**
	 * The text currently standing for the value of the field.
	 */
	public String getPreviewText() {
		return _preview.getText();
	}

	@Override
	protected void onCleanup() {
		super.onCleanup();
		if (_modelListener != null) {
			_model.removeListener(_modelListener);
			_modelListener = null;
		}
	}

	/**
	 * Opens the dialog displaying the full editor of the field's value.
	 *
	 * <p>
	 * Does nothing without a {@link ReactContext#getDialogManager() dialog manager}.
	 * </p>
	 *
	 * @param context
	 *        The context to open the dialog in.
	 */
	public void openEditor(ReactContext context) {
		DialogManager dialogManager = context.getDialogManager();
		if (dialogManager == null) {
			return;
		}
		boolean editable = _model.isEditable();
		EditorSession session = _editing.open(_model, editable);

		Runnable close = () -> {
			dialogManager.closeTopDialog(DialogResult.cancelled());
			updatePreview();
		};
		Runnable cancel = () -> {
			session.revert();
			close.run();
		};
		ReactControl editor = session.createEditor(context, close);
		session.setFallbackValue(_fallback);
		_session = session;

		ReactWindowControl window = new ReactWindowControl(context, dialogTitle(), _dialogWidth, cancel);
		if (_dialogHeight != null) {
			window.setHeight(_dialogHeight);
		}
		window.setResizable(true);
		// The window body is flush; the editor keeps the page inset from its border. The inset is the
		// place of the value, as the input area of a form field: a read-only value takes its type.
		ReactInsetControl inset = new ReactInsetControl(context, editor);
		inset.setCssClass("tl-type-body");
		window.setChild(inset);

		List<ReactControl> actions = new ArrayList<>();
		if (editable) {
			actions.add(MessageButtons.cancel(context, ctx -> {
				cancel.run();
			}));
			// Not the Enter-default: the editors displayed here are multi-line, where Enter
			// inserts a line break.
			actions.add(MessageButtons.ok(context, ctx -> {
				if (!session.apply()) {
					// The editor displays the error; the dialog stays open for the user to correct
					// it.
					return;
				}
				dialogManager.closeTopDialog(DialogResult.ok(null));
				updatePreview();
			}));
		} else {
			actions.add(MessageButtons.close(context, ctx -> {
				cancel.run();
			}));
		}
		window.setActions(actions);

		dialogManager.openDialog(false, window, result -> {
			// The buttons applied or reverted the edit.
			_session = null;
		});
	}

	/**
	 * Shows the preview of the current value, which an edit in the dialog may have changed without
	 * a change of the field's value being announced.
	 */
	private void updatePreview() {
		_previewUpdate.run();
	}

	/**
	 * The {@link Editing} of a copy of the field's value, which OK writes to the field.
	 *
	 * @param editorFactory
	 *        Creates the editor of the copy.
	 * @param isEmpty
	 *        Whether a value of the field has no content, which a
	 *        {@link FieldModel#isMandatory() mandatory} field that inherits no value must not be
	 *        confirmed with.
	 */
	public static Editing bufferedEditing(EditorFactory editorFactory, Predicate<Object> isEmpty) {
		return (model, editable) -> new BufferedEditorSession(model, editable, editorFactory, isEmpty);
	}

	/**
	 * {@link EditorSession} editing a copy of the value of a field.
	 */
	private static final class BufferedEditorSession implements EditorSession {

		private final FieldModel _model;

		private final AbstractFieldModel _buffer;

		private final EditorFactory _editorFactory;

		private final Predicate<Object> _isEmpty;

		/** The editor displayed in the dialog, {@code null} before it is created. */
		private ReactControl _editor;

		/** Whether the field inherits a value while it is empty. */
		private boolean _inherits;

		BufferedEditorSession(FieldModel model, boolean editable, EditorFactory editorFactory,
				Predicate<Object> isEmpty) {
			_model = model;
			_editorFactory = editorFactory;
			_isEmpty = isEmpty;
			// A model of the kind of the field: a select control edits a buffer offering the options
			// of the field.
			_buffer = model.createBuffer(copyValue(model.getValue()));
			_buffer.setMandatory(model.isMandatory());
			_buffer.setNullable(model.isNullable());
			_buffer.setEditable(editable);
			_buffer.addListener(new FieldModelListener() {
				@Override
				public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
					if (_buffer.isRevealed()) {
						// Once reported, the missing value is reported as long as it is missing.
						validateMandatory();
					}
				}

				@Override
				public void onEditabilityChanged(FieldModel source, boolean isEditable) {
					// Ignored.
				}

				@Override
				public void onValidationChanged(FieldModel source) {
					// Ignored.
				}
			});
		}

		@Override
		public ReactControl createEditor(ReactContext context, Runnable closeDialog) {
			_editor = _editorFactory.createEditor(context, _buffer);
			return _editor;
		}

		/**
		 * Writes the edited copy to the field, when it is valid.
		 *
		 * <p>
		 * An editor holding input not yet in the copy - an entry filled in but not confirmed -
		 * commits it first, see {@link PendingInput}.
		 * </p>
		 *
		 * <p>
		 * Nothing is written to a field that may not be edited (any more), however the request to
		 * confirm the dialog arrived.
		 * </p>
		 */
		@Override
		public boolean apply() {
			if (_editor instanceof PendingInput input) {
				input.commitPendingInput();
			}
			if (!isValid()) {
				return false;
			}
			if (_model.isEditable()) {
				_model.setValue(_buffer.getValue());
			}
			return true;
		}

		@Override
		public void revert() {
			// The copy is dropped with the session.
		}

		@Override
		public void setFallbackValue(Object fallback) {
			_inherits = !_isEmpty.test(fallback);
			if (_editor instanceof InheritedValueDisplay display) {
				display.setFallbackValue(fallback);
			}
			if (_buffer.isRevealed()) {
				validateMandatory();
			}
		}

		/**
		 * Whether the edited copy may be written to the field.
		 *
		 * <p>
		 * Not while the editor reports an error, an input it cannot parse for instance, and not
		 * while the value of a {@link FieldModel#isMandatory() mandatory} field is missing.
		 * Revealing the errors of the copy makes the editor display them.
		 * </p>
		 */
		private boolean isValid() {
			validateMandatory();
			_buffer.setRevealed(true);
			return !_buffer.hasError();
		}

		/**
		 * Reports a missing value of a {@link FieldModel#isMandatory() mandatory} field as an error
		 * of the copy, and withdraws the report once a value is given. A value the field inherits is
		 * not missing.
		 */
		private void validateMandatory() {
			boolean missing = _buffer.isMandatory() && !_inherits && _isEmpty.test(_buffer.getValue());
			_buffer.setModelValidationError(missing ? I18NConstants.COMPACT_FIELD_ERROR_VALUE_REQUIRED : null);
		}

	}

	/** The dialog title, naming the field when its label is known. */
	private String dialogTitle() {
		if (_label == null || _label.isEmpty()) {
			return Resources.getInstance().getString(I18NConstants.COMPACT_FIELD_TITLE);
		}
		return _label;
	}

	/**
	 * A copy of the given value that the dialog may change without changing the field: a
	 * collection is copied, any other value is immutable or replaced as a whole when edited.
	 */
	private static Object copyValue(Object value) {
		if (value instanceof Set<?> set) {
			return new LinkedHashSet<>(set);
		}
		if (value instanceof Collection<?> collection) {
			return new ArrayList<>(collection);
		}
		return value;
	}

}
