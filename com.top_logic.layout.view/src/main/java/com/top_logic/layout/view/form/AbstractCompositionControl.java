/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.table.CellEditing;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Base class for form controls that display and edit a set of row objects inline, being the
 * presentation of the rows themselves.
 *
 * <p>
 * The editing of the rows - when an edit session runs, following the form, the display mode of the
 * bound attribute, adding and removing rows - is a {@link RowSetEditor}, which this control creates
 * for itself and whose {@link RowSetEditor.Presentation presentation} it is. A presentation that is
 * a control of another kind - a {@link com.top_logic.layout.react.control.layout.ReactStackControl
 * stack} of fields, say - uses a {@link RowSetEditor} directly.
 * </p>
 *
 * <p>
 * A control created for a form ({@link #AbstractCompositionControl(ReactContext, FormModel,
 * RowSetBinding, String)}) edits rows of the object of its form model and starts a session whenever
 * the form enters edit mode, ending it when the form leaves edit mode or the control is disposed. A
 * control created for a table editing its rows itself ({@link #AbstractCompositionControl(ReactContext,
 * RowSetOwner, RowSetBinding, String)}) owns its session as well, without a form: its session runs
 * for as long as the control lives. A control created for a running session
 * ({@link #AbstractCompositionControl(ReactContext, RowSetEditSession, String)}) only displays that
 * session, which outlives the control. See {@link RowSetEditor} for the details, also for how the
 * display mode of the bound attribute is followed.
 * </p>
 *
 * <p>
 * Subclasses render the row objects: {@link #buildContent(List, boolean)} builds the presentation
 * for a row list, {@link #refreshRows()} updates it after {@link #addRow()} or
 * {@link #removeRow(TLObject)} changed the list.
 * </p>
 */
public abstract class AbstractCompositionControl extends ReactControl {

	private final RowSetEditor _editor;

	/**
	 * Creates a new {@link AbstractCompositionControl} over the given row-set binding of the form
	 * object.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param formModel
	 *        The model of the object holding the rows: the {@link FormControl} managing the editing
	 *        lifecycle, a model nested into a form such as an {@link ObjectFieldsControl}, or a
	 *        {@link ViewOnlyFormModel} displaying the rows only.
	 * @param binding
	 *        The row-set semantics (row objects, create types, remove mode, commit).
	 * @param reactModule
	 *        The React module rendering this control.
	 */
	public AbstractCompositionControl(ReactContext context, FormModel formModel,
			RowSetBinding binding, String reactModule) {
		super(context, null, reactModule);
		_editor = new RowSetEditor(this, new Presentation(), formModel, binding);
	}

	/**
	 * Creates a new {@link AbstractCompositionControl} of a table that edits its rows itself,
	 * without a form.
	 *
	 * <p>
	 * The control owns its session, which starts with {@link #init()} and ends when the control is
	 * disposed or {@link #restartSession() restarted}.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param owner
	 *        The owner of the rows, see {@link RowSetOwner#ofTable(Runnable, Runnable)}.
	 * @param binding
	 *        The row-set semantics (row objects, create types, remove mode, commit).
	 * @param reactModule
	 *        The React module rendering this control.
	 */
	public AbstractCompositionControl(ReactContext context, RowSetOwner owner, RowSetBinding binding,
			String reactModule) {
		super(context, null, reactModule);
		_editor = new RowSetEditor(this, new Presentation(), owner, binding);
	}

	/**
	 * Creates a new {@link AbstractCompositionControl} editing a composition or plain reference
	 * attribute of the form object.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param formModel
	 *        The model of the form whose object holds the rows, see
	 *        {@link #AbstractCompositionControl(ReactContext, FormModel, RowSetBinding, String)}.
	 * @param compositionAttributeName
	 *        The name of the reference attribute on the parent object holding the rows.
	 * @param reactModule
	 *        The React module rendering this control.
	 */
	public AbstractCompositionControl(ReactContext context, FormModel formModel,
			String compositionAttributeName, String reactModule) {
		this(context, formModel, new AttributeRowSetBinding(compositionAttributeName), reactModule);
	}

	/**
	 * Creates a new {@link AbstractCompositionControl} displaying the given running session.
	 *
	 * <p>
	 * The control neither starts nor ends the session: the session keeps its state when the
	 * control is disposed.
	 * </p>
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param session
	 *        The session to display.
	 * @param reactModule
	 *        The React module rendering this control.
	 */
	public AbstractCompositionControl(ReactContext context, RowSetEditSession session, String reactModule) {
		super(context, null, reactModule);
		_editor = new RowSetEditor(this, new Presentation(), session);
	}

	/**
	 * Initializes the presentation.
	 *
	 * <p>
	 * Must be called after construction, see {@link RowSetEditor#init()}.
	 * </p>
	 */
	public void init() {
		_editor.init();
	}

	/**
	 * Builds the presentation for the given row objects.
	 *
	 * @see RowSetEditor.Presentation#buildContent(List, boolean)
	 */
	protected abstract void buildContent(List<? extends TLObject> rows, boolean editMode);

	/**
	 * Updates the presentation after the row list changed through {@link #addRow()} or
	 * {@link #removeRow(TLObject)}. The current list is available from the
	 * {@link #fieldModel()}.
	 */
	protected abstract void refreshRows();

	/**
	 * The parent form control, {@code null} for a table editing its rows itself.
	 */
	protected final FormControl formControl() {
		return _editor.formControl();
	}

	/**
	 * The object holding the displayed rows: the form's current object, or the owner of the
	 * displayed session.
	 */
	protected final TLObject ownerObject() {
		return _editor.ownerObject();
	}

	/**
	 * Whether this control edits the rows of a table without a form, each row on its own.
	 */
	protected final boolean isTableEditing() {
		return _editor.isTableEditing();
	}

	/**
	 * The row-set semantics of this control.
	 */
	protected final RowSetBinding binding() {
		return _editor.binding();
	}

	/**
	 * The displayed session, or {@code null} while no session runs.
	 */
	public final RowSetEditSession session() {
		return _editor.session();
	}

	/**
	 * The name of the bound reference attribute, or {@code null} for bindings without a bound
	 * attribute (e.g. a query binding).
	 */
	protected final String compositionAttributeName() {
		return _editor.compositionAttributeName();
	}

	/**
	 * The bound reference of the row-set binding, or {@code null} before {@link #init()}, when the
	 * current object's type does not declare the attribute, or for a binding without a bound
	 * attribute.
	 */
	protected final TLStructuredTypePart compositionPart() {
		return _editor.compositionPart();
	}

	/**
	 * The field model holding the edited row list, or {@code null} outside edit mode.
	 */
	protected final CompositionFieldModel fieldModel() {
		return _editor.fieldModel();
	}

	/**
	 * Whether an edit session is running.
	 */
	protected final boolean isEditing() {
		return _editor.isEditing();
	}

	/**
	 * Whether an edit session is running in which the rows may be changed, see
	 * {@link RowSetEditSession#isEditable()}.
	 */
	protected final boolean isEditable() {
		return _editor.isEditable();
	}

	/**
	 * Called after the rows followed a change of the state of the form (object switched, mode
	 * changed, overlay reset).
	 *
	 * @see RowSetEditor.Presentation#formStateChanged(FormModel)
	 */
	public void onFormStateChanged(FormModel source) {
		// Hook for subclasses.
	}

	/**
	 * Ends the session of a table editing its rows itself and starts a new one.
	 *
	 * @see RowSetEditor#restartSession()
	 */
	protected final void restartSession() {
		_editor.restartSession();
	}

	/**
	 * Called after the rights of the user on the rows were checked again, so that a presentation can
	 * offer what the user may do now.
	 *
	 * @see RowSetEditor.Presentation#rightsChecked()
	 */
	protected void rightsChecked() {
		// Hook for subclasses.
	}

	/**
	 * Called after the value of an attribute of a row was changed through its cell.
	 *
	 * @see RowSetEditor.Presentation#rowValueChanged(TLObject, TLStructuredTypePart)
	 */
	protected void rowValueChanged(TLObject row, TLStructuredTypePart part) {
		// Hook for subclasses.
	}

	/**
	 * Called after values of a row were changed without passing its cells.
	 *
	 * @see RowSetEditor.Presentation#rowChanged(TLObject, Collection)
	 */
	protected void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
		// Hook for subclasses.
	}

	/**
	 * Called after a value was written into a buffer of the session.
	 *
	 * @see RowSetEditor.Presentation#valueWritten(TLObject, TLStructuredTypePart)
	 */
	protected void valueWritten(TLObject buffer, TLStructuredTypePart part) {
		// Hook for subclasses.
	}

	/**
	 * Called after an input in a cell of the given row was rejected.
	 *
	 * @see RowSetEditor.Presentation#inputRejected(TLObject)
	 */
	protected void inputRejected(TLObject row) {
		// Hook for subclasses.
	}

	/**
	 * Reflects the current validation error of the row-set {@link #fieldModel()} in the
	 * presentation.
	 *
	 * <p>
	 * Subclasses that render an error location override this.
	 * </p>
	 *
	 * @see RowSetEditor.Presentation#updateErrorDisplay()
	 */
	protected void updateCompositionErrorDisplay() {
		// Hook for subclasses.
	}

	// -- Row Manipulation --

	/**
	 * Adds a new, empty row of the only type offered for new rows to the row set.
	 *
	 * @see RowSetEditor#addRow()
	 */
	public TLObject addRow() {
		return _editor.addRow();
	}

	/**
	 * Adds a new row of the only type offered for new rows to the row set, optionally initialized by
	 * the given function.
	 *
	 * @see RowSetEditor#addRow(Consumer)
	 */
	public TLObject addRow(Consumer<TLObject> initializer) {
		return _editor.addRow(initializer);
	}

	/**
	 * Adds a new, empty row of the given type to the row set.
	 *
	 * @see RowSetEditor#addRowOfType(TLClass)
	 */
	public TLObject addRowOfType(TLClass type) {
		return _editor.addRowOfType(type);
	}

	/**
	 * The types the user may choose from for a new row, empty while no edit session is running.
	 *
	 * @see RowSetEditor#createTypes()
	 */
	public List<TLClass> createTypes() {
		return _editor.createTypes();
	}

	/**
	 * Removes the given row from the row set.
	 *
	 * @see RowSetEditor#removeRow(TLObject)
	 */
	public void removeRow(TLObject rowObject) {
		_editor.removeRow(rowObject);
	}

	/**
	 * Removes the given rows from the row set at once.
	 *
	 * @see RowSetEditor#removeRows(Collection)
	 */
	public void removeRows(Collection<? extends TLObject> rowObjects) {
		_editor.removeRows(rowObjects);
	}

	// -- Cell Model Support --

	/**
	 * Builds the editable control for a cell: the control the column's {@link CellEditing} says the
	 * value is entered with, bound to the field model of that cell, see
	 * {@link RowSetEditSession#cellModel(TLObject, ColumnSetup)}.
	 *
	 * <p>
	 * The control stands in the compact field chrome of an edited cell, see
	 * {@link ColumnSetup#createEditControl(ReactContext, Object, BoundFieldModel)}.
	 * </p>
	 *
	 * @param context
	 *        The React context for control creation.
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param column
	 *        The column whose cell is edited.
	 * @return The editable cell control, or {@code null} if the cell cannot be edited (the column
	 *         offers no edit on this row, or the row is not part of the session).
	 */
	protected final ReactControl buildEditCellControl(ReactContext context, TLObject row, ColumnSetup column) {
		RowSetEditSession session = session();
		if (session == null) {
			return null;
		}
		BoundFieldModel cellFieldModel = session.cellModel(row, column);
		if (cellFieldModel == null) {
			return null;
		}
		return column.createEditControl(context, row, cellFieldModel);
	}

	/**
	 * The row model tracking the given row object, or {@code null} if unknown.
	 */
	protected final CompositionRowModel findRowModel(TLObject rowObject) {
		return _editor.findRowModel(rowObject);
	}

	@Override
	protected void onCleanup() {
		_editor.dispose();
		super.onCleanup();
	}

	/**
	 * Forwards the calls of the {@link RowSetEditor} to the presentation methods of this control.
	 */
	private final class Presentation implements RowSetEditor.Presentation {

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			AbstractCompositionControl.this.buildContent(rows, editMode);
		}

		@Override
		public void refreshRows() {
			AbstractCompositionControl.this.refreshRows();
		}

		@Override
		public void formStateChanged(FormModel source) {
			onFormStateChanged(source);
		}

		@Override
		public void rightsChecked() {
			AbstractCompositionControl.this.rightsChecked();
		}

		@Override
		public void rowValueChanged(TLObject row, TLStructuredTypePart part) {
			AbstractCompositionControl.this.rowValueChanged(row, part);
		}

		@Override
		public void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
			AbstractCompositionControl.this.rowChanged(row, parts);
		}

		@Override
		public void valueWritten(TLObject buffer, TLStructuredTypePart part) {
			AbstractCompositionControl.this.valueWritten(buffer, part);
		}

		@Override
		public void inputRejected(TLObject row) {
			AbstractCompositionControl.this.inputRejected(row);
		}

		@Override
		public void updateErrorDisplay() {
			updateCompositionErrorDisplay();
		}
	}
}
