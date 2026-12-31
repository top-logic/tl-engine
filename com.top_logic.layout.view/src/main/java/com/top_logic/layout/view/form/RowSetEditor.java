/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.element.meta.form.validation.AttributeInputs.Display;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.form.AttributeModeTracker.AttributeMode;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;

/**
 * The editing of a set of row objects that a control displays, whatever the control looks like.
 *
 * <p>
 * The editing itself - row overlays, per-cell field models, validation, participation in the
 * form's save - is a {@link RowSetEditSession}. A {@link RowSetEditor} decides when a session runs
 * and tells its {@link Presentation} what to display: the rows of the running session while the
 * form is edited, the stored rows otherwise. The presentation is free in how it shows the rows - a
 * table, a field per row, a field per category of rows - and changes them through
 * {@link #addRow(Consumer)}, {@link #removeRow(TLObject)} and the buffers of the {@link #session()}.
 * An attribute of a row shown in a field of its own is edited through the field model
 * {@link #attributeModel(TLObject, TLStructuredTypePart)} provides, which shows the errors of the
 * constraints of the attribute and the mandatory state at the field, as a table cell does.
 * </p>
 *
 * <p>
 * An editor created for a form ({@link #RowSetEditor(ReactControl, Presentation, FormModel,
 * RowSetBinding)}) edits rows of the object of its form model - the form's own object, or the object
 * a reference of it points to, see {@link ObjectFieldsControl} - and owns its sessions: it listens to
 * the form as a {@link FormModelListener} and starts a session whenever the form enters edit mode,
 * ending it when the form leaves edit mode or the editor is {@link #dispose() disposed}. Over a
 * {@link ViewOnlyFormModel}, the editor displays the rows of the form object without editing them.
 * An editor created for a table editing its rows itself ({@link #RowSetEditor(ReactControl,
 * Presentation, RowSetOwner, RowSetBinding)}) owns its sessions as well, without a form: its session
 * runs for as long as the editor lives. An editor created for a running session
 * ({@link #RowSetEditor(ReactControl, Presentation, RowSetEditSession)}) only displays that session,
 * which outlives the editor.
 * </p>
 *
 * <p>
 * The membership semantics of the row set (which objects are the rows, what adding and removing
 * means, what is written back on commit) are delegated to a {@link RowSetBinding}. An
 * {@link AttributeRowSetBinding} derives them from a composition or plain reference of the form
 * object; a {@link QueryRowSetBinding} computes the rows from a query and takes them from explicit
 * configuration.
 * </p>
 *
 * <p>
 * An editor owning its sessions over the attribute of an {@link AttributeRowSetBinding} follows the
 * display mode of that attribute (see {@link AttributeModeTracker}) when the form state changes and
 * when a field changes that a dynamic {@link ModeSelector} of the attribute depends on:
 * </p>
 * <ul>
 * <li>An attribute that is not {@link AttributeModeTracker#isDisplayable(TLObject, TLStructuredTypePart)
 * displayable} on the form object (hidden by its static visibility, or not readable by the user)
 * {@link ReactControl#setHidden(boolean) hides} the control, which then displays no rows and starts
 * no session.</li>
 * <li>A hidden mode hides the control.</li>
 * <li>A mode that does not let the attribute be edited while the form is edited makes the running
 * session {@link RowSetEditSession#setEditable(boolean) view only}: no rows are added or removed and
 * the cells are displayed read-only. So does a control {@link #setReadOnly(boolean) set read-only},
 * whatever the mode is.</li>
 * </ul>
 * <p>
 * A change of the mode while the form is edited keeps the session: the rows changed before stay
 * changed and are saved with the form.
 * </p>
 *
 * <p>
 * The editor lives as long as the control displaying the rows: it is disposed together with the
 * control at the latest.
 * </p>
 */
public final class RowSetEditor implements FormModelListener {

	/**
	 * What a {@link RowSetEditor} displays its rows with.
	 */
	public interface Presentation {

		/**
		 * Builds the presentation for the given row objects.
		 *
		 * @param rows
		 *        The row objects to display: overlays and transient objects while an edit session
		 *        runs, persistent objects otherwise.
		 * @param editMode
		 *        Whether the rows may be changed: an edit session runs that is
		 *        {@link RowSetEditSession#isEditable() editable}.
		 */
		void buildContent(List<? extends TLObject> rows, boolean editMode);

		/**
		 * Updates the presentation after the row list of the running session changed, e.g. through
		 * {@link RowSetEditor#addRow()} or {@link RowSetEditor#removeRow(TLObject)}. The current
		 * list is available from the {@link RowSetEditor#fieldModel()}.
		 */
		void refreshRows();

		/**
		 * Called after the state of the form changed (object switched, mode changed, overlay reset)
		 * and the editor followed it, see {@link FormModelListener#onFormStateChanged(FormModel)}.
		 *
		 * @param source
		 *        The form model that changed.
		 */
		default void formStateChanged(FormModel source) {
			// No reaction by default.
		}

		/**
		 * Called after the rights of the user on the rows were checked again, so that the
		 * presentation can offer what the user may do now.
		 *
		 * @see RowSetEditSession.Listener#onRightsChecked(RowSetEditSession)
		 */
		default void rightsChecked() {
			// No reaction by default.
		}

		/**
		 * How the presentation displays the given attribute of an edited row, beside the fields of the
		 * session: the form demands no value for a mandatory attribute displayed read-only.
		 *
		 * @see RowSetEditSession.Listener#display(RowSetEditSession, TLObject, TLStructuredTypePart)
		 */
		default Display display(TLObject row, TLStructuredTypePart part) {
			return Display.NONE;
		}

		/**
		 * Called after the value of an attribute of a row was changed through its cell, so that the
		 * presentation can show what depends on the value anew.
		 *
		 * @param row
		 *        The row whose value changed.
		 * @param part
		 *        The attribute whose value changed.
		 */
		default void rowValueChanged(TLObject row, TLStructuredTypePart part) {
			// No reaction by default.
		}

		/**
		 * Called after values of a row were changed without passing its cells, by a dialog editing
		 * the parts of another row, so that the presentation can show the row and what depends on it
		 * anew.
		 *
		 * @param row
		 *        The row whose values changed.
		 * @param parts
		 *        The attributes whose values changed.
		 *
		 * @see RowSetEditSession.Listener#onRowChanged(RowSetEditSession, TLObject, Collection)
		 */
		default void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
			// No reaction by default.
		}

		/**
		 * Called after a value was written into a buffer of the session, whoever wrote it: a cell, a
		 * field of the form, a script, or the commit of a dialog editing the parts of a row.
		 *
		 * @param buffer
		 *        The buffer whose value changed: a row, an object edited with the rows, or the
		 *        editing buffer of the {@link RowSetEditor#ownerObject() object holding the rows}.
		 * @param part
		 *        The attribute whose value changed.
		 *
		 * @see RowSetEditSession.Listener#onValueWritten(RowSetEditSession, TLObject,
		 *      TLStructuredTypePart)
		 */
		default void valueWritten(TLObject buffer, TLStructuredTypePart part) {
			// No reaction by default.
		}

		/**
		 * Called after code running while a new row is edited has changed other objects that are stored
		 * with the row.
		 *
		 * @param row
		 *        The new row.
		 * @return Whether the change stands, see
		 *         {@link RowSetEditSession.Listener#onChangedWithRow(RowSetEditSession, TLObject)}.
		 */
		default boolean changedWithRow(TLObject row) {
			return true;
		}

		/**
		 * Called after an input in a cell of the given row was rejected, or dropped because the
		 * object of the row is deleted.
		 *
		 * @param row
		 *        The row object (the overlay it is edited in).
		 *
		 * @see RowSetEditSession.Listener#onInputRejected(RowSetEditSession, TLObject)
		 */
		default void inputRejected(TLObject row) {
			// No reaction by default.
		}

		/**
		 * Reflects the current validation error of the row set - the error of the
		 * {@link RowSetEditor#fieldModel()} - in the presentation.
		 *
		 * <p>
		 * Called whenever the validation state of the row set changes, and whenever the displayed
		 * session changes - also when it ends, with a then-cleared field model.
		 * </p>
		 */
		default void updateErrorDisplay() {
			// No error location by default.
		}
	}

	/** The control displaying the rows. */
	private final ReactControl _control;

	private final Presentation _presentation;

	/**
	 * The model of the form whose object holds the rows, {@code null} for a table editing its rows
	 * itself.
	 */
	private final FormModel _formModel;

	/** The form the rows are edited in, {@code null} for a table editing its rows itself. */
	private final FormControl _formControl;

	/**
	 * The owner of the sessions of a table editing its rows itself, {@code null} for an editor
	 * created for a form or for a running session.
	 */
	private final RowSetOwner _tableOwner;

	private final RowSetBinding _binding;

	/**
	 * Whether this editor starts and ends its sessions itself, following the edit mode of its form.
	 */
	private final boolean _ownsSession;

	/** The session displayed, {@code null} while no session runs. */
	private RowSetEditSession _session;

	/**
	 * The running session while its rows are not displayed, because the user lost the right to read
	 * the bound attribute; {@code null} otherwise. It goes on with the input the user may still
	 * write, which the form saves.
	 */
	private RowSetEditSession _withheldSession;

	/**
	 * Whether the presentation of a session this editor does not own lets the rows be changed.
	 */
	private boolean _builtEditable;

	/**
	 * The display mode of the bound attribute, {@code null} for an editor displaying a session it
	 * does not own or for a table editing its rows itself.
	 */
	private final AttributeModeTracker _modeTracker;

	/** @see #setReadOnly(boolean) */
	private boolean _readOnly;

	/** Whether this editor has been {@link #dispose() disposed}. */
	private boolean _disposed;

	private final RowSetEditSession.Listener _sessionListener = new RowSetEditSession.Listener() {
		@Override
		public void onRowsChanged(RowSetEditSession session) {
			_presentation.refreshRows();
		}

		@Override
		public void onRowSetValidationChanged(RowSetEditSession session) {
			_presentation.updateErrorDisplay();
		}

		@Override
		public void onRowValueChanged(RowSetEditSession session, TLObject row, TLStructuredTypePart part) {
			_presentation.rowValueChanged(row, part);
		}

		@Override
		public void onRowChanged(RowSetEditSession session, TLObject row,
				Collection<TLStructuredTypePart> parts) {
			_presentation.rowChanged(row, parts);
		}

		@Override
		public void onValueWritten(RowSetEditSession session, TLObject buffer, TLStructuredTypePart part) {
			_presentation.valueWritten(buffer, part);
		}

		@Override
		public boolean onChangedWithRow(RowSetEditSession session, TLObject row) {
			return _presentation.changedWithRow(row);
		}

		@Override
		public void onInputRejected(RowSetEditSession session, TLObject row) {
			_presentation.inputRejected(row);
		}

		@Override
		public void onRightsChecked(RowSetEditSession session) {
			if (!_ownsSession && session.isEditable() != _builtEditable) {
				build(session.currentRows(), session.isEditable());
			} else {
				_presentation.rightsChecked();
			}
		}

		@Override
		public Display display(RowSetEditSession session, TLObject row, TLStructuredTypePart part) {
			return _presentation.display(row, part);
		}

	};

	/**
	 * Creates a {@link RowSetEditor} over the given row-set binding of the form object.
	 *
	 * <p>
	 * The editor listens to the given form model until it is {@link #dispose() disposed}.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the rows: it is {@link ReactControl#setHidden(boolean) hidden}
	 *        while the bound attribute must not be displayed, and the editor is disposed with it.
	 * @param presentation
	 *        What displays the rows.
	 * @param formModel
	 *        The model of the object holding the rows: the {@link FormControl} managing the editing
	 *        lifecycle, a model nested into a form such as an {@link ObjectFieldsControl}, or a
	 *        {@link ViewOnlyFormModel} displaying the rows only.
	 * @param binding
	 *        The row-set semantics (row objects, create types, remove mode, commit).
	 */
	public RowSetEditor(ReactControl control, Presentation presentation, FormModel formModel,
			RowSetBinding binding) {
		_control = control;
		_presentation = presentation;
		_formModel = formModel;
		_formControl = formModel.getFormControl();
		_tableOwner = null;
		_binding = binding;
		_ownsSession = true;
		_modeTracker = new AttributeModeTracker(_formControl, this::onModeDependencyChanged);
		_modeTracker.followCommits(control, _formControl);

		formModel.addFormModelListener(this);
		control.addCleanupAction(this::dispose);
	}

	/**
	 * Creates a {@link RowSetEditor} of a table that edits its rows itself, without a form.
	 *
	 * <p>
	 * The editor owns its session, which starts with {@link #init()} and ends when the editor is
	 * disposed or {@link #restartSession() restarted}.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the rows, see
	 *        {@link #RowSetEditor(ReactControl, Presentation, FormModel, RowSetBinding)}.
	 * @param presentation
	 *        What displays the rows.
	 * @param owner
	 *        The owner of the rows, see
	 *        {@link RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck, EditLocks)}.
	 * @param binding
	 *        The row-set semantics (row objects, create types, remove mode, commit).
	 */
	public RowSetEditor(ReactControl control, Presentation presentation, RowSetOwner owner,
			RowSetBinding binding) {
		_control = control;
		_presentation = presentation;
		_formModel = null;
		_formControl = null;
		_tableOwner = owner;
		_binding = binding;
		_ownsSession = true;
		_modeTracker = null;
		control.addCleanupAction(this::dispose);
	}

	/**
	 * Creates a {@link RowSetEditor} displaying the given running session.
	 *
	 * <p>
	 * The editor neither starts nor ends the session: the session keeps its state when the editor
	 * is disposed.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the rows, see
	 *        {@link #RowSetEditor(ReactControl, Presentation, FormModel, RowSetBinding)}.
	 * @param presentation
	 *        What displays the rows.
	 * @param session
	 *        The session to display.
	 */
	public RowSetEditor(ReactControl control, Presentation presentation, RowSetEditSession session) {
		_control = control;
		_presentation = presentation;
		_formControl = session.owner().form();
		_formModel = _formControl;
		_tableOwner = null;
		_binding = session.binding();
		_ownsSession = false;
		_modeTracker = null;
		_session = session;
		control.addCleanupAction(this::dispose);
	}

	/**
	 * Sets whether an editor created for a form only displays the rows, also while the form is
	 * edited.
	 *
	 * <p>
	 * While the form is edited, the rows are displayed by a session that is
	 * {@link RowSetEditSession#setEditable(boolean) view only}, as those of an attribute that may not
	 * be edited are. So the control shows the changes other fields and tables of the form make to the
	 * rows before they are saved.
	 * </p>
	 *
	 * <p>
	 * Must be called before {@link #init()}.
	 * </p>
	 */
	public void setReadOnly(boolean readOnly) {
		_readOnly = readOnly;
	}

	/**
	 * Builds the initial presentation.
	 *
	 * <p>
	 * Must be called after construction. An editor displaying a given session builds the content of
	 * that session, editable when the session {@link RowSetEditSession#isEditable() may change} its
	 * rows. An editor owning its sessions resolves the row-set binding against the form's current
	 * object and builds the initial content in the display mode of the bound attribute; when the
	 * binding is not available (e.g. the current object's type does not declare the bound
	 * attribute), builds empty view-mode content.
	 * </p>
	 *
	 * <p>
	 * When the form is already in edit mode (e.g. the control is created lazily within a tab of a
	 * form that is opened in edit mode), the edit session of this editor starts right away, as it
	 * does for an editor that observes the form entering edit mode.
	 * </p>
	 */
	public void init() {
		if (!_ownsSession) {
			_session.addListener(_sessionListener);
			build(_session.currentRows(), _session.isRunning() && _session.isEditable());
			_presentation.updateErrorDisplay();
			return;
		}
		if (_tableOwner != null) {
			startSession(true);
			return;
		}
		TLObject currentObject = _formModel.getCurrentObject();
		if (!_binding.resolve(currentObject)) {
			_presentation.buildContent(List.of(), false);
			return;
		}
		display(currentObject, _formModel.isEditMode());
		if (_formModel instanceof ObjectFieldsControl fields) {
			fields.contentAdded();
		}
	}

	private void build(List<? extends TLObject> rows, boolean editable) {
		_builtEditable = editable;
		_presentation.buildContent(rows, editable);
	}

	/**
	 * The form the rows are edited in, {@code null} for a table editing its rows itself.
	 */
	public FormControl formControl() {
		return _formControl;
	}

	/**
	 * The object holding the displayed rows: the form's current object, or the owner of the
	 * displayed session.
	 */
	public TLObject ownerObject() {
		if (!_ownsSession) {
			return _session.owner().object();
		}
		return _formModel == null ? null : _formModel.getCurrentObject();
	}

	/**
	 * Whether this editor edits the rows of a table without a form, each row on its own.
	 */
	public boolean isTableEditing() {
		return _tableOwner != null;
	}

	/**
	 * The row-set semantics of this editor.
	 */
	public RowSetBinding binding() {
		return _binding;
	}

	/**
	 * The displayed session, or {@code null} while no session runs.
	 */
	public RowSetEditSession session() {
		return _session;
	}

	/**
	 * The name of the bound reference attribute, or {@code null} for bindings without a bound
	 * attribute (e.g. a query binding).
	 */
	public String compositionAttributeName() {
		return _binding instanceof AttributeRowSetBinding attributeBinding
			? attributeBinding.getAttributeName()
			: null;
	}

	/**
	 * The bound reference of the row-set binding, or {@code null} before {@link #init()}, when the
	 * current object's type does not declare the attribute, or for a binding without a bound
	 * attribute.
	 */
	public TLStructuredTypePart compositionPart() {
		return _binding.getBoundPart();
	}

	/**
	 * The field model holding the edited row list and the validation state of the row set, or
	 * {@code null} while no session is displayed.
	 */
	public CompositionFieldModel fieldModel() {
		return _session == null ? null : _session.fieldModel();
	}

	/**
	 * Whether an edit session is running.
	 */
	public boolean isEditing() {
		return fieldModel() != null;
	}

	/**
	 * Whether an edit session is running in which the rows may be changed, see
	 * {@link RowSetEditSession#isEditable()}.
	 */
	public boolean isEditable() {
		return isEditing() && _session.isEditable();
	}

	// -- FormModelListener --

	/**
	 * Follows the form: displays the rows of its current object, in an edit session while it is
	 * edited; then tells the {@link Presentation#formStateChanged(FormModel) presentation}.
	 */
	@Override
	public void onFormStateChanged(FormModel source) {
		if (_disposed || _control.isDisposed()) {
			// A form notifies a snapshot of its listeners, so an editor disposed by the very change
			// being announced - e.g. in content swapped for another one - can still be reached.
			return;
		}
		TLObject currentObject = source.getCurrentObject();

		if (!_binding.resolve(currentObject)) {
			_modeTracker.detach();
			_modeTracker.forgetRights();
			endSession();
			// No rows of the previous object stay displayed.
			_presentation.buildContent(List.of(), false);
		} else {
			display(currentObject, source.isEditMode());
		}
		_presentation.formStateChanged(source);
	}

	/**
	 * Displays the rows of the given object, for which the binding is resolved, in the display mode
	 * of the bound attribute.
	 */
	private void display(TLObject currentObject, boolean editMode) {
		RowSetEditSession session = currentSession(currentObject);
		TLStructuredTypePart part = compositionPart();
		if (part == null) {
			// No attribute whose mode applies, e.g. a query binding.
			_modeTracker.detach();
			_modeTracker.forgetRights();
		} else if (!_modeTracker.checkDisplayable(currentObject, part)) {
			// No row of an attribute that must not be shown may reach the client.
			if (session != null) {
				withholdSession();
			} else {
				endSession();
				hideRows();
			}
			return;
		} else {
			_modeTracker.attach(part);
		}

		if (session != null) {
			continueSession(applyMode());
		} else if (editMode) {
			endSession();
			startSession(applyMode());
		} else {
			exitEditMode(currentObject);
		}
	}

	/**
	 * The session this editor owns, displayed or {@link #_withheldSession withheld}, as long as it
	 * edits the given object in the edit session the form has now; {@code null} otherwise.
	 *
	 * <p>
	 * Such a session goes on with the changes of its rows, also while the {@link FormModel} of this
	 * editor is not in edit mode, because the part of the form it stands for may not be changed.
	 * </p>
	 */
	private RowSetEditSession currentSession(TLObject currentObject) {
		RowSetEditSession session = _session != null ? _session : _withheldSession;
		return session != null && session.isEditing(currentObject) ? session : null;
	}

	/**
	 * Displays the rows of the {@link #currentSession(TLObject) current session}, which are kept as
	 * they are.
	 */
	private void continueSession(boolean editable) {
		boolean resumed = resumeSession();
		if (resumed || _session.isEditable() != editable) {
			_session.setEditable(editable);
			_presentation.buildContent(_session.currentRows(), editable);
		}
	}

	/**
	 * Starts a session this editor owns and builds the presentation of its rows.
	 *
	 * @param editable
	 *        Whether the rows may be changed.
	 */
	private void startSession(boolean editable) {
		RowSetOwner owner = _tableOwner != null ? _tableOwner : RowSetOwner.ofForm(_formModel);
		_session = new RowSetEditSession(owner, _binding);
		_session.setEditable(editable);
		_session.addListener(_sessionListener);
		_session.start();

		// Rebuild the presentation in edit mode.
		_presentation.buildContent(_session.currentRows(), editable);
	}

	/**
	 * Ends the session of a table editing its rows itself and starts a new one, which reads the
	 * rows again: what was saved is shown as it is stored, together with the changes of others.
	 *
	 * <p>
	 * Discards all unsaved changes of the rows.
	 * </p>
	 *
	 * @throws IllegalStateException
	 *         If this editor is not {@link #isTableEditing() editing the rows of a table}.
	 */
	public void restartSession() {
		if (_tableOwner == null) {
			throw new IllegalStateException("Only a table editing its rows itself restarts its session.");
		}
		endSession();
		startSession(true);
	}

	/**
	 * Computes the display mode of the bound attribute and shows or hides the control accordingly.
	 *
	 * @return Whether the rows may be changed while the form is edited: the mode lets them be
	 *         changed, or there is no attribute whose mode applies, and the control is not
	 *         {@link #setReadOnly(boolean) read-only}.
	 */
	private boolean applyMode() {
		if (_modeTracker.getPart() == null) {
			return !_readOnly;
		}
		AttributeMode mode =
			_modeTracker.computeMode(_formModel.getCurrentObject(), _formModel.isEditMode(), _readOnly);
		updateHidden(!mode.visible());
		return mode.editable();
	}

	private void updateHidden(boolean hidden) {
		if (_control.isHidden() != hidden) {
			_control.setHidden(hidden);
		}
	}

	/**
	 * Applies the display mode of the bound attribute after a value changed that its dynamic
	 * {@link ModeSelector} depends on, be it entered in the form or stored by someone else, and after
	 * a commit changed the rights of the user on the bound attribute.
	 *
	 * <p>
	 * A running session keeps its rows; only when it becomes editable or view only, the
	 * presentation is built again. This may happen while the form notifies the change of a field to
	 * its listeners. The listeners of the form among the cells are the field models of the cells,
	 * which the session owns and keeps; building the presentation again disposes the cell controls
	 * only.
	 * </p>
	 *
	 * <p>
	 * While the user may not read the rows, the session is {@link #withholdSession() withheld}. The
	 * session itself drops the inputs the user may not save any longer, see
	 * {@link RowSetEditSession.Listener#onRightsChecked(RowSetEditSession)}.
	 * </p>
	 */
	private void onModeDependencyChanged() {
		if (_disposed || _control.isDisposed()) {
			return;
		}
		TLObject object = _formModel.getCurrentObject();
		TLStructuredTypePart part = compositionPart();
		if (object == null || part == null) {
			return;
		}
		boolean displayed = _modeTracker.getPart() != null;
		if (displayed && currentSession(object) == null && _modeTracker.checkDisplayable(object, part)) {
			// The stored rows stay as they are displayed.
			applyMode();
			return;
		}
		if (displayed || _modeTracker.checkDisplayable(object, part)) {
			display(object, _formModel.isEditMode());
		}
	}

	/**
	 * Displays no rows, as the user may not read them any longer. The running session goes on
	 * without being displayed.
	 */
	private void withholdSession() {
		if (_session == null) {
			// Withheld already.
			return;
		}
		_session.removeListener(_sessionListener);
		_withheldSession = _session;
		_session = null;
		_presentation.updateErrorDisplay();
		hideRows();
	}

	private void hideRows() {
		_modeTracker.detach();
		updateHidden(true);
		_presentation.buildContent(List.of(), false);
	}

	/**
	 * Takes the {@link #_withheldSession} as the displayed one again, if there is one.
	 *
	 * @return Whether the presentation of the rows has to be built.
	 */
	private boolean resumeSession() {
		if (_withheldSession == null) {
			return false;
		}
		_session = _withheldSession;
		_withheldSession = null;
		_session.addListener(_sessionListener);
		_presentation.updateErrorDisplay();
		return true;
	}

	private void exitEditMode(TLObject currentObject) {
		endSession();
		applyMode();

		// Rebuild the presentation in view mode.
		List<TLObject> rows = _binding.readRows(currentObject);
		_presentation.buildContent(rows, false);
	}

	/**
	 * The rows of the form object as they are stored, read anew; empty while the user may not see the
	 * bound attribute, or there is none.
	 */
	List<TLObject> storedRows() {
		if (_modeTracker == null || _modeTracker.getPart() == null) {
			return List.of();
		}
		TLObject object = _formModel.getCurrentObject();
		return object == null || !object.tValid() ? List.of() : _binding.readRows(object);
	}

	/**
	 * Ends the session this editor owns, discarding all its state; stops displaying a session it
	 * does not own.
	 */
	private void endSession() {
		if (_withheldSession != null) {
			_withheldSession.end();
			_withheldSession = null;
		}
		RowSetEditSession session = _session;
		if (session == null) {
			return;
		}
		session.removeListener(_sessionListener);
		if (_ownsSession) {
			_session = null;
			session.end();
		}
		// Clear any displayed composition error.
		_presentation.updateErrorDisplay();
	}

	// -- Row Manipulation --

	/**
	 * Adds a new, empty row of the only type offered for new rows to the row set.
	 *
	 * @return The buffer of the new row (an overlay over its transient object), or {@code null} if
	 *         no edit session is running or not exactly one type is offered for new rows.
	 * @see RowSetEditSession#addRow(Consumer)
	 */
	public TLObject addRow() {
		return addRow(null);
	}

	/**
	 * Adds a new row of the only type offered for new rows to the row set, optionally initialized by
	 * the given function.
	 *
	 * @param initializer
	 *        Initializes attribute values of the created transient object before it is added to the
	 *        list, or {@code null} for an empty row.
	 * @return The buffer of the new row (an overlay over its transient object), or {@code null} if
	 *         no edit session is running or not exactly one type is offered for new rows.
	 * @see RowSetEditSession#addRow(Consumer)
	 */
	public TLObject addRow(Consumer<TLObject> initializer) {
		return _session == null ? null : _session.addRow(initializer);
	}

	/**
	 * Adds a new, empty row of the given type to the row set.
	 *
	 * @param type
	 *        The type of the new row, one of the {@link #createTypes() types offered for new rows}.
	 * @return The buffer of the new row (an overlay over its transient object), or {@code null} if
	 *         no edit session is running or the given type is not offered for new rows.
	 * @see RowSetEditSession#addRow(TLClass, Consumer)
	 */
	public TLObject addRowOfType(TLClass type) {
		return _session == null ? null : _session.addRow(type, null);
	}

	/**
	 * The types the user may choose from for a new row, empty while no edit session is running.
	 *
	 * @see RowSetEditSession#createTypes()
	 */
	public List<TLClass> createTypes() {
		return _session == null ? List.of() : _session.createTypes();
	}

	/**
	 * Removes the given row from the row set. The binding's remove semantics are applied on commit,
	 * not here.
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to remove.
	 */
	public void removeRow(TLObject rowObject) {
		if (_session != null) {
			_session.removeRow(rowObject);
		}
	}

	/**
	 * Removes the given rows from the row set at once.
	 *
	 * @see RowSetEditSession#removeRows(Collection)
	 */
	public void removeRows(Collection<? extends TLObject> rowObjects) {
		if (_session != null) {
			_session.removeRows(rowObjects);
		}
	}

	/**
	 * The row model tracking the given row object, or {@code null} if unknown.
	 */
	public CompositionRowModel findRowModel(TLObject rowObject) {
		return _session == null ? null : _session.findRowModel(rowObject);
	}

	/**
	 * The field model editing an attribute of a row, for a presentation showing that attribute in
	 * a field of its own: the input of the field is written into the row and checked by the
	 * constraints of the attribute, whose errors the model shows.
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in).
	 * @param part
	 *        The attribute of the row to edit.
	 * @return The field model, or {@code null} if no edit session is running or the attribute
	 *         cannot be edited on the row.
	 * @see RowSetEditSession#attributeModel(TLObject, TLStructuredTypePart)
	 */
	public BoundFieldModel attributeModel(TLObject rowObject, TLStructuredTypePart part) {
		return _session == null ? null : _session.attributeModel(rowObject, part);
	}

	/**
	 * Whether the user may change a part of the given object in the rows, once they are edited: change
	 * or delete a row that is one, or create one.
	 *
	 * <p>
	 * The rows of an attribute do not count: they are changed only by a user who may write the
	 * attribute, that is an attribute of the object holding them. For the same reason, a row created in
	 * the given object itself does not count.
	 * </p>
	 *
	 * @param object
	 *        The stored object whose parts are looked for.
	 * @param owner
	 *        The object of the form the rows are displayed for.
	 */
	boolean mayChangePartOf(TLObject object, TLObject owner) {
		if (_readOnly || !_binding.resolve(owner) || compositionPart() != null) {
			return false;
		}
		RowSetEditSession session = currentSession(owner);
		List<? extends TLObject> rows = session != null ? session.currentRows() : _binding.readRows(owner);
		for (TLObject row : rows) {
			TLObject stored = TLFormObjectBase.editedObject(row);
			if (stored.tValid() && StoreRights.isPartOf(stored, object) && mayChange(stored)) {
				return true;
			}
		}
		RowPlace place = _binding.getRowPlace(TLFormObjectBase.editedObject(owner));
		TLObject container = place == null ? null : place.container();
		return container != null && StoreRights.isPartOf(container, object)
			&& _binding.getCreateTypes().stream()
				.anyMatch(type -> StoreRights.mayCreate(type, container, place.reference()));
	}

	/** Whether the user may change the given row, which includes to create a row in it, or delete it. */
	private boolean mayChange(TLObject row) {
		return StoreRights.mayWriteAny(row)
			|| (_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE && StoreRights.mayDelete(row));
	}

	/**
	 * Whether the user has entered something in the rows of a session this editor owns, also while
	 * they are not displayed.
	 */
	boolean holdsInput() {
		RowSetEditSession session = _session != null ? _session : _withheldSession;
		return _ownsSession && session != null && session.holdsInput();
	}

	/**
	 * Stops following the form and ends the session this editor owns; stops displaying a session
	 * it does not own.
	 *
	 * <p>
	 * Happens when the control displaying the rows is cleaned up, at the latest. Disposing an
	 * editor twice is a no-op.
	 * </p>
	 */
	public void dispose() {
		if (_disposed) {
			return;
		}
		_disposed = true;
		if (_ownsSession && _formModel != null) {
			_formModel.removeFormModelListener(this);
			_modeTracker.detach();
		}
		endSession();
	}
}
