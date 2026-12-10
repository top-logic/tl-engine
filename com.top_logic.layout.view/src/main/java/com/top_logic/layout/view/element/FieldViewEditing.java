/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.DialogCellSession;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.TLFieldView;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationLookup;

/**
 * The edit of an attribute with a {@link TLFieldView} in a table cell: a
 * {@link ReactCompactFieldControl} shows a preview of the value and opens the view of the
 * attribute in a dialog.
 *
 * <p>
 * The dialog shows the view without frame, titled with the label of the attribute, in the size the
 * {@link TLFieldView} asks for. The content of the view edits the row: it is built in a
 * {@link FormControl} over the buffer of the row that edits on a level of its own on top of the
 * level of the row, see {@link FormControl#setParentLevel(EditLevel)}. Fields and tables of the
 * view - of the attribute and of other attributes of the row, a composition table of the parts of
 * the row included - therefore edit the row as a form edits its object, whether the row is new or
 * stored. OK validates the form and confirms its level into the buffer of the row; the errors
 * that refuse it are listed. Cancel drops the level, so the row is left as it was, see
 * {@link DialogCellSession}.
 * </p>
 *
 * <p>
 * Where the attribute cannot be changed on the row, and in a cell that only displays the value
 * (see
 * {@link #createDisplayControl(ReactContext, TLStructuredTypePart, TLFieldView, TLObject, Object)}),
 * the dialog shows the view in a form in view mode, which displays the row only.
 * </p>
 *
 * <p>
 * The preview shows the labels of the parts of a composition (see
 * {@link CompositionEditing#previewText(Object)}), the label of any other value as a read-only cell
 * shows it.
 * </p>
 */
public class FieldViewEditing implements ReactCompactFieldControl.Editing {

	/** Segment of the personalization key the view of the dialog is built under. */
	private static final String DIALOG_SEGMENT = "fieldViewDialog";

	/** The columns of the form of the dialog, as many as a form has by default. */
	private static final int FORM_COLUMNS = 3;

	private final DialogCellModel _model;

	private final TLFieldView _fieldView;

	/**
	 * Creates a {@link FieldViewEditing}.
	 *
	 * @param model
	 *        The field of the cell.
	 * @param fieldView
	 *        The annotation naming the view of the attribute.
	 */
	public FieldViewEditing(DialogCellModel model, TLFieldView fieldView) {
		_model = model;
		_fieldView = fieldView;
	}

	/**
	 * The {@link TLFieldView} among the given annotations - of an attribute, or the ones a table
	 * column states over those of its attribute -, {@code null} if there is none.
	 */
	public static TLFieldView fieldView(AnnotationLookup annotations) {
		return annotations == null ? null : annotations.getAnnotation(TLFieldView.class);
	}

	/**
	 * Creates the control of a cell of an attribute with a {@link TLFieldView} in a row edited in a
	 * table: a preview of the value and a button opening the view in a dialog, editing the row when
	 * the field of the cell is editable, displaying it otherwise.
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param model
	 *        The field of the cell.
	 * @param fieldView
	 *        The annotation naming the view: the one of the column of the cell, or the one of the
	 *        attribute.
	 */
	public static ReactControl createControl(ReactContext context, DialogCellModel model, TLFieldView fieldView) {
		TLStructuredTypePart part = model.getPart();
		return compactControl(context, model, part, fieldView, new FieldViewEditing(model, fieldView));
	}

	/**
	 * Creates the read-only control of a cell of an attribute with a {@link TLFieldView}: a
	 * preview of the value and a button opening the view in a dialog, which displays the object
	 * without editing it.
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param part
	 *        The attribute.
	 * @param fieldView
	 *        The annotation naming the view: the one of the column of the cell, or the one of the
	 *        attribute.
	 * @param object
	 *        The object holding the value.
	 * @param value
	 *        The value of the attribute on the object.
	 */
	public static ReactControl createDisplayControl(ReactContext context, TLStructuredTypePart part,
			TLFieldView fieldView, TLObject object, Object value) {
		AbstractFieldModel model = new AbstractFieldModel(value);
		model.setEditable(false);
		return compactControl(context, model, part, fieldView,
			(field, editable) -> new DisplaySession(object, part, fieldView));
	}

	private static ReactControl compactControl(ReactContext context, FieldModel model, TLStructuredTypePart part,
			TLFieldView fieldView, ReactCompactFieldControl.Editing editing) {
		Function<Object, String> preview =
			AttributeOptions.isComposition(part) ? CompositionEditing::previewText : ColumnProviderService::label;
		// The view may show more than the value, so it is offered also for an empty value.
		ReactCompactFieldControl result = new ReactCompactFieldControl(context, model,
			MetaLabelProvider.INSTANCE.getLabel(part), preview, value -> false, editing);
		result.setDialogSize(dimension(fieldView.getWidth()), dimension(fieldView.getHeight()));
		return result;
	}

	private static DisplayDimension dimension(int pixels) {
		return pixels > 0 ? DisplayDimension.px(pixels) : null;
	}

	@Override
	public EditorSession open(FieldModel model, boolean editable) {
		return new EditSession(_model, editable, _fieldView);
	}

	/**
	 * Creates the form of a dialog showing the view of the given attribute of the given object.
	 *
	 * @param context
	 *        The context to create the form in.
	 * @param object
	 *        The object of the form: the buffer of a row, or an object displayed only.
	 * @param part
	 *        The attribute whose view is shown.
	 * @param fieldView
	 *        The annotation of the attribute.
	 * @param setup
	 *        Prepares the form before its content is built.
	 */
	static FormControl createForm(ReactContext context, TLObject object, TLStructuredTypePart part,
			TLFieldView fieldView, Consumer<FormControl> setup) {
		ViewContext dialogContext = new DefaultViewContext(context);
		// The edit of the dialog is held by the level it edits on, it locks nothing itself.
		FormControl form = new FormControl(dialogContext, object, null, NoTokenHandling.INSTANCE);
		form.setLayout(FORM_COLUMNS, LabelPosition.AUTO);
		setup.accept(form);

		ViewContext formContext =
			FieldViewControl.markInsideFieldView(dialogContext.childContext(DIALOG_SEGMENT), form, part.getName());
		formContext.setFormModel(form);
		form.setChildren(List.of(FieldViewControl.createView(formContext, fieldView.getView(), true)));
		return form;
	}

	/**
	 * The edit of the row in the dialog.
	 */
	private static final class EditSession extends DialogCellSession {

		private final TLFieldView _fieldView;

		private FormControl _form;

		EditSession(DialogCellModel model, boolean editable, TLFieldView fieldView) {
			super(model, editable);
			_fieldView = fieldView;
		}

		@Override
		protected ReactControl createContent(ReactContext context) {
			DialogCellModel model = model();
			_form = createForm(context, (TLObject) model.getObject(), model.getPart(), _fieldView, form -> {
				if (isEditable()) {
					form.setParentLevel(model.getLevel());
				}
			});
			if (isEditable()) {
				_form.enterEditMode();
			}
			return _form;
		}

		@Override
		protected void confirm() {
			_form.executeSave();
		}

		@Override
		protected void discard() {
			if (_form != null) {
				_form.executeCancel();
			}
		}

	}

	/**
	 * The display of an object in a read-only dialog.
	 */
	private static final class DisplaySession implements EditorSession {

		private final TLObject _object;

		private final TLStructuredTypePart _part;

		private final TLFieldView _fieldView;

		DisplaySession(TLObject object, TLStructuredTypePart part, TLFieldView fieldView) {
			_object = object;
			_part = part;
			_fieldView = fieldView;
		}

		@Override
		public ReactControl createEditor(ReactContext context, Runnable closeDialog) {
			return createForm(context, _object, _part, _fieldView, form -> {
				// Displayed only.
			});
		}

		@Override
		public boolean apply() {
			return true;
		}

		@Override
		public void revert() {
			// Nothing was changed.
		}

	}

}
