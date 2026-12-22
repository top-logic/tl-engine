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
import com.top_logic.layout.view.form.AttributeModeTracker.AttributeMode;
import com.top_logic.layout.view.table.CellEditing;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;

/**
 * Base class for form controls that display and edit a set of row objects inline.
 *
 * <p>
 * The editing itself - row overlays, per-cell field models, validation, participation in the
 * form's save - is a {@link RowSetEditSession}; this control displays the rows of a session and
 * offers to change them.
 * </p>
 *
 * <p>
 * A control created for a form ({@link #AbstractCompositionControl(ReactContext, FormModel,
 * RowSetBinding, String)}) edits rows of the object of its form model - the form's own object, or
 * the object a reference of it points to, see {@link ObjectFieldsControl} - and owns its sessions:
 * it implements {@link FormModelListener} to react to form state changes and starts a session
 * whenever the form enters edit mode, ending it when the form leaves edit mode or the control is
 * disposed. Over a
 * {@link ViewOnlyFormModel}, the control displays the rows of the form object without editing
 * them. A control
 * created for a table editing its rows itself ({@link #AbstractCompositionControl(ReactContext,
 * RowSetOwner, RowSetBinding, String)}) owns its sessions as well, without a form: its session
 * runs for as long as the control lives. A control
 * created for a running session
 * ({@link #AbstractCompositionControl(ReactContext, RowSetEditSession, String)}) only displays that
 * session, which outlives the control.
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
 * A control owning its sessions over the attribute of an {@link AttributeRowSetBinding} follows the
 * display mode of that attribute (see {@link AttributeModeTracker}) when the form state changes and
 * when a field changes that a dynamic {@link ModeSelector} of the attribute depends on:
 * </p>
 * <ul>
 * <li>An attribute that is not {@link AttributeModeTracker#isDisplayable(TLObject, TLStructuredTypePart)
 * displayable} on the form object (hidden by its static visibility, or not readable by the user)
 * {@link #setHidden(boolean) hides} the control, which then displays no rows and starts no
 * session.</li>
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
 * Subclasses render the row objects: {@link #buildContent(List, boolean)} builds the presentation
 * for a row list, {@link #refreshRows()} updates it after {@link #addRow()} or
 * {@link #removeRow(TLObject)} changed the list.
 * </p>
 */
public abstract class AbstractCompositionControl extends ReactControl implements FormModelListener {

	/**
	 * The model of the form whose object holds the rows, {@code null} for a table editing its rows
	 * itself.
	 */
	private final FormModel _formModel;

	/** The form the rows are edited in, {@code null} for a table editing its rows itself. */
	private final FormControl _formControl;

	/**
	 * The owner of the sessions of a table editing its rows itself, {@code null} for a control
	 * created for a form or for a running session.
	 */
	private final RowSetOwner _tableOwner;

	private final RowSetBinding _binding;

	/**
	 * Whether this control starts and ends its sessions itself, following the edit mode of its
	 * form.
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
	 * Whether the presentation of a session this control does not own lets the rows be changed.
	 */
	private boolean _builtEditable;

	/**
	 * The display mode of the bound attribute, {@code null} for a control displaying a session it
	 * does not own.
	 */
	private final AttributeModeTracker _modeTracker;

	/** @see #setReadOnly(boolean) */
	private boolean _readOnly;

	private final RowSetEditSession.Listener _sessionListener = new RowSetEditSession.Listener() {
		@Override
		public void onRowsChanged(RowSetEditSession session) {
			refreshRows();
		}

		@Override
		public void onRowSetValidationChanged(RowSetEditSession session) {
			updateCompositionErrorDisplay();
		}
		@Override
		public void onRowValueChanged(RowSetEditSession session, TLObject row, TLStructuredTypePart part) {
			rowValueChanged(row, part);
		}

		@Override
		public void onRowChanged(RowSetEditSession session, TLObject row,
				Collection<TLStructuredTypePart> parts) {
			rowChanged(row, parts);
		}

		@Override
		public void onValueWritten(RowSetEditSession session, TLObject buffer, TLStructuredTypePart part) {
			valueWritten(buffer, part);
		}

		@Override
		public void onInputRejected(RowSetEditSession session, TLObject row) {
			inputRejected(row);
		}

		@Override
		public void onRightsChecked(RowSetEditSession session) {
			if (!_ownsSession && session.isEditable() != _builtEditable) {
				build(session.currentRows(), session.isEditable());
			} else {
				rightsChecked();
			}
		}

	};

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
		_formModel = formModel;
		_formControl = formModel.getFormControl();
		_tableOwner = null;
		_binding = binding;
		_ownsSession = true;
		_modeTracker = new AttributeModeTracker(_formControl, this::onModeDependencyChanged);
		_modeTracker.followCommits(this, _formControl);

		formModel.addFormModelListener(this);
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
		_formModel = null;
		_formControl = null;
		_tableOwner = owner;
		_binding = binding;
		_ownsSession = true;
		_modeTracker = null;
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
		_formControl = session.owner().form();
		_formModel = _formControl;
		_tableOwner = null;
		_binding = session.binding();
		_ownsSession = false;
		_modeTracker = null;
		_session = session;
	}

	/**
	 * Sets whether a control created for a form only displays the rows, also while the form is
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
	 * Initializes the presentation.
	 *
	 * <p>
	 * Must be called after construction. A control displaying a given session builds the content
	 * of that session, editable when the session {@link RowSetEditSession#isEditable() may change}
	 * its rows. A control owning its sessions resolves the row-set binding against the form's
	 * current object and builds the initial content in the display mode of the bound attribute;
	 * when the binding is not available (e.g. the current object's type does not declare the bound
	 * attribute), builds empty view-mode content.
	 * </p>
	 *
	 * <p>
	 * When the form is already in edit mode (e.g. the control is created lazily within a tab of a
	 * form that is opened in edit mode), the edit session of this control starts right away, as it
	 * does for a control that observes the form entering edit mode.
	 * </p>
	 */
	public void init() {
		if (!_ownsSession) {
			_session.addListener(_sessionListener);
			build(_session.currentRows(), _session.isRunning() && _session.isEditable());
			updateCompositionErrorDisplay();
			return;
		}
		if (_tableOwner != null) {
			startSession(true);
			return;
		}
		TLObject currentObject = _formModel.getCurrentObject();
		if (!_binding.resolve(currentObject)) {
			buildContent(List.of(), false);
			return;
		}
		display(currentObject, _formModel.isEditMode());
	}

	private void build(List<? extends TLObject> rows, boolean editable) {
		_builtEditable = editable;
		buildContent(rows, editable);
	}

	/**
	 * Builds the presentation for the given row objects.
	 *
	 * @param rows
	 *        The row objects to display: overlays and transient objects while an edit session runs,
	 *        persistent objects otherwise.
	 * @param editMode
	 *        Whether the rows may be changed: an edit session runs that is
	 *        {@link RowSetEditSession#isEditable() editable}.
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
		return _formControl;
	}

	/**
	 * The object holding the displayed rows: the form's current object, or the owner of the
	 * displayed session.
	 */
	protected final TLObject ownerObject() {
		if (!_ownsSession) {
			return _session.owner().object();
		}
		return _formModel == null ? null : _formModel.getCurrentObject();
	}

	/**
	 * Whether this control edits the rows of a table without a form, each row on its own.
	 */
	protected final boolean isTableEditing() {
		return _tableOwner != null;
	}

	/**
	 * The row-set semantics of this control.
	 */
	protected final RowSetBinding binding() {
		return _binding;
	}

	/**
	 * The displayed session, or {@code null} while no session runs.
	 */
	public final RowSetEditSession session() {
		return _session;
	}

	/**
	 * The name of the bound reference attribute, or {@code null} for bindings without a bound
	 * attribute (e.g. a query binding).
	 */
	protected final String compositionAttributeName() {
		return _binding instanceof AttributeRowSetBinding attributeBinding
			? attributeBinding.getAttributeName()
			: null;
	}

	/**
	 * The bound reference of the row-set binding, or {@code null} before {@link #init()}, when the
	 * current object's type does not declare the attribute, or for a binding without a bound
	 * attribute.
	 */
	protected final TLStructuredTypePart compositionPart() {
		return _binding.getBoundPart();
	}

	/**
	 * The field model holding the edited row list, or {@code null} outside edit mode.
	 */
	protected final CompositionFieldModel fieldModel() {
		return _session == null ? null : _session.fieldModel();
	}

	/**
	 * Whether an edit session is running.
	 */
	protected final boolean isEditing() {
		return fieldModel() != null;
	}

	/**
	 * Whether an edit session is running in which the rows may be changed, see
	 * {@link RowSetEditSession#isEditable()}.
	 */
	protected final boolean isEditable() {
		return isEditing() && _session.isEditable();
	}

	// -- FormModelListener --

	@Override
	public void onFormStateChanged(FormModel source) {
		if (isDisposed()) {
			// A form notifies a snapshot of its listeners, so a control disposed by the very change
			// being announced - e.g. in content swapped for another one - can still be reached.
			return;
		}
		TLObject currentObject = source.getCurrentObject();

		if (!_binding.resolve(currentObject)) {
			_modeTracker.detach();
			_modeTracker.forgetRights();
			endSession();
			// No rows of the previous object stay displayed.
			buildContent(List.of(), false);
			return;
		}

		display(currentObject, source.isEditMode());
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
	 * The session this control owns, displayed or {@link #_withheldSession withheld}, as long as it
	 * edits the given object in the edit session the form has now; {@code null} otherwise.
	 *
	 * <p>
	 * Such a session goes on with the changes of its rows, also while the {@link FormModel} of this
	 * control is not in edit mode, because the part of the form it stands for may not be changed.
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
			buildContent(_session.currentRows(), editable);
		}
	}

	/**
	 * Starts a session this control owns and builds the presentation of its rows.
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
		buildContent(_session.currentRows(), editable);
	}

	/**
	 * Ends the session of a table editing its rows itself and starts a new one, which reads the
	 * rows again: what was saved is shown as it is stored, together with the changes of others.
	 *
	 * <p>
	 * Discards all unsaved changes of the rows.
	 * </p>
	 */
	protected final void restartSession() {
		if (_tableOwner == null) {
			throw new IllegalStateException("Only a table editing its rows itself restarts its session.");
		}
		endSession();
		startSession(true);
	}

	/**
	 * Computes the display mode of the bound attribute and shows or hides this control
	 * accordingly.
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
		if (isHidden() != hidden) {
			setHidden(hidden);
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
		if (isDisposed()) {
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
		updateCompositionErrorDisplay();
		hideRows();
	}

	private void hideRows() {
		_modeTracker.detach();
		updateHidden(true);
		buildContent(List.of(), false);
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
		updateCompositionErrorDisplay();
		return true;
	}

	/**
	 * Called after the rights of the user on the rows were checked again, so that a presentation can
	 * offer what the user may do now.
	 *
	 * @see RowSetEditSession.Listener#onRightsChecked(RowSetEditSession)
	 */
	protected void rightsChecked() {
		// Hook for subclasses.
	}

	/**
	 * Called after the value of an attribute of a row was changed through its cell, so that a
	 * presentation can show what depends on the value anew.
	 *
	 * @param row
	 *        The row whose value changed.
	 * @param part
	 *        The attribute whose value changed.
	 */
	protected void rowValueChanged(TLObject row, TLStructuredTypePart part) {
		// Hook for subclasses.
	}

	/**
	 * Called after values of a row were changed without passing its cells, by a dialog editing the
	 * parts of another row, so that a presentation can show the row and what depends on it anew.
	 *
	 * @param row
	 *        The row whose values changed.
	 * @param parts
	 *        The attributes whose values changed.
	 *
	 * @see RowSetEditSession.Listener#onRowChanged(RowSetEditSession, TLObject, Collection)
	 */
	protected void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
		// Hook for subclasses.
	}

	/**
	 * Called after a value was written into a buffer of the session, whoever wrote it: a cell, a
	 * script, or the commit of a dialog editing the parts of a row.
	 *
	 * @param buffer
	 *        The buffer whose value changed: a row, or an object edited with the rows.
	 * @param part
	 *        The attribute whose value changed.
	 *
	 * @see RowSetEditSession.Listener#onValueWritten(RowSetEditSession, TLObject, TLStructuredTypePart)
	 */
	protected void valueWritten(TLObject buffer, TLStructuredTypePart part) {
		// Hook for subclasses.
	}

	/**
	 * Called after an input in a cell of the given row was rejected.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 *
	 * @see RowSetEditSession.Listener#onInputRejected(RowSetEditSession, TLObject)
	 */
	protected void inputRejected(TLObject row) {
		// Hook for subclasses.
	}

	/**
	 * Reflects the current validation error of the row-set {@link #fieldModel()} in the
	 * presentation.
	 *
	 * <p>
	 * Called whenever the bound attribute's validation state changes and when the edit session
	 * ends (with a then-cleared field model). Subclasses that render an error location override
	 * this.
	 * </p>
	 */
	protected void updateCompositionErrorDisplay() {
		// Hook for subclasses.
	}

	private void exitEditMode(TLObject currentObject) {
		endSession();
		applyMode();

		// Rebuild the presentation in view mode.
		List<TLObject> rows = _binding.readRows(currentObject);
		buildContent(rows, false);
	}

	/**
	 * Ends the session this control owns, discarding all its state; stops displaying a session it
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
		updateCompositionErrorDisplay();
	}

	// -- Row Manipulation --

	/**
	 * Adds a new, empty row of the only type offered for new rows to the row set.
	 *
	 * @return The buffer of the new row (an overlay over its transient object),
	 *         or {@code null} if no edit session is running or not
	 *         exactly one type is offered for new rows.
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
	 * @return The buffer of the new row (an overlay over its transient object),
	 *         or {@code null} if no edit session is running or not
	 *         exactly one type is offered for new rows.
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
	 * @return The buffer of the new row (an overlay over its transient object),
	 *         or {@code null} if no edit session is running or the
	 *         given type is not offered for new rows.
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
		if (_session == null) {
			return null;
		}
		BoundFieldModel cellFieldModel = _session.cellModel(row, column);
		if (cellFieldModel == null) {
			return null;
		}
		return column.createEditControl(context, row, cellFieldModel);
	}

	/**
	 * The row model tracking the given row object, or {@code null} if unknown.
	 */
	protected final CompositionRowModel findRowModel(TLObject rowObject) {
		return _session == null ? null : _session.findRowModel(rowObject);
	}

	@Override
	protected void onCleanup() {
		if (_ownsSession && _formModel != null) {
			_formModel.removeFormModelListener(this);
			_modeTracker.detach();
		}
		endSession();
		super.onCleanup();
	}
}
