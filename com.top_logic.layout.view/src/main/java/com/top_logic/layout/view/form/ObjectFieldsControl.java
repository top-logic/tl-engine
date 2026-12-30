/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.basic.listener.Registration;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;

/**
 * Fields of another object than the form's one, edited together with the form's object: of the
 * object a single-valued reference of it points to, or of a computed one, see
 * {@link ObjectFieldsSource}.
 *
 * <p>
 * The control is the {@link FormModel} of the fields nested into it: they display the
 * {@link #getDisplayedObject() displayed object} and, while the form is edited, a
 * {@link TLObjectOverlay} of it. The overlay belongs to the edit session of the enclosing
 * {@link FormControl}: it is registered in the form's {@link FormValidationModel} (so that
 * constraints of either object see the values entered for the other one), and this control takes
 * part in the form's editing lifecycle as {@link FormParticipant}. Dirty state, validation, the
 * write-rights check, cancel and save are therefore those of the form; a save stores the changes of
 * the displayed object in the transaction storing the form's object. A form editing on top of
 * the {@link FormControl#setParentLevel(EditLevel) level of its object} - the dialog of a table
 * cell, say - edits the displayed object in a buffer of its own level and commits it into that
 * level with its object.
 * </p>
 *
 * <p>
 * All editors of a form edit an object through one buffer, see {@link FormControl#rowLevel()}: two
 * controls displaying the same object, or a control displaying an object that is a row of a table in
 * the form, show each input of the other one. A control displaying the form's object itself edits
 * the {@link FormControl#getOverlay() overlay of the form}, which the form stores.
 * </p>
 *
 * <p>
 * The {@link ObjectFieldsSource source} decides whether the object is hidden or displayed without
 * being edited. The rights on the attributes of the object are checked by its fields.
 * </p>
 *
 * <p>
 * An object that becomes hidden or read-only while the form is edited keeps the changes entered in
 * its fields: they are saved with the form as far as the user may write the attributes, and
 * displayed again with the object.
 * </p>
 *
 * <p>
 * Without an object, the control is hidden. It follows its object: when the form displays another
 * object, or when the source yields another one, e.g. after a change stored outside the form, the
 * fields are bound to the new object. The fields are created once and rebind themselves, so no
 * subtree is disposed while a notification is running.
 * </p>
 */
public class ObjectFieldsControl extends ReactFormGroupControl
		implements FormModel, FormModelListener, FormParticipant, ModelListener {

	private final FormModel _parent;

	private final FormControl _form;

	private final ObjectFieldsSource _source;

	private final boolean _readOnly;

	private final ModelScope _modelScope;

	private final List<FormModelListener> _listeners = new ArrayList<>();

	/**
	 * The object of the {@link #_source}, {@code null} for none, and for a hidden object without an
	 * {@link #_overlay}.
	 */
	private TLObject _base;

	/** The controls displaying the fields of the {@link #_base object}. */
	private List<? extends ReactControl> _content = List.of();

	/**
	 * Whether the {@link #_content} is kept without being displayed, because the object was hidden while
	 * it is edited.
	 */
	private boolean _withheld;

	/** Whether the {@link #_base object} is edited. */
	private boolean _editMode;

	/**
	 * The overlay editing {@link #_base}, {@code null} outside editing. It is kept until the edit
	 * session of the form ends, also while the object is displayed only or hidden.
	 */
	private TLObjectOverlay _overlay;

	/** The validation model of the edit session {@link #_overlay} is registered in. */
	private FormValidationModel _session;

	/**
	 * The level {@link #_overlay} is a buffer of, {@code null} while there is none and for the overlay
	 * of the form.
	 */
	private EditLevel _level;

	/** Tells the other editors of the {@link #_level} that this control edits the {@link #_overlay}. */
	private final EditLevel.Listener _holder = new EditLevel.Listener() {
		@Override
		public void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts) {
			// The fields follow the values of the buffer.
		}

		@Override
		public boolean holds(TLObject buffer) {
			return buffer == _overlay;
		}
	};

	private TLStructuredType _observedType;

	private Registration _modelRegistration = Registration.NONE;

	private boolean _disposed;

	/**
	 * Creates an {@link ObjectFieldsControl} for the object a reference points to.
	 *
	 * @param attribute
	 *        The name of the single-valued reference on the object of the parent model, see
	 *        {@link ReferencedObjectSource}.
	 *
	 * @see #ObjectFieldsControl(ReactContext, FormModel, ObjectFieldsSource, boolean, ModelScope)
	 */
	public ObjectFieldsControl(ReactContext context, FormModel parent, String attribute, boolean readOnly,
			ModelScope modelScope) {
		this(context, parent, new ReferencedObjectSource(attribute), readOnly, modelScope);
	}

	/**
	 * Creates an {@link ObjectFieldsControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param parent
	 *        The model of the form (or of the enclosing {@link ObjectFieldsControl}) the object is
	 *        edited with.
	 * @param source
	 *        Provides the object, for this control alone.
	 * @param readOnly
	 *        Whether the object is displayed without being edited, also while the form is edited.
	 * @param modelScope
	 *        The scope reporting changes stored outside the form, {@code null} to not observe
	 *        changes.
	 */
	public ObjectFieldsControl(ReactContext context, FormModel parent, ObjectFieldsSource source, boolean readOnly,
			ModelScope modelScope) {
		super(context, null, false, false, GroupBorder.NONE, true, List.of(), List.of());
		_parent = parent;
		_form = parent.getFormControl();
		_source = source;
		_readOnly = readOnly;
		_modelScope = modelScope;
		_source.connect(this);

		_parent.addFormModelListener(this);
		addAttachListener(this::onDisplayed);
		addDetachListener(this::stopObserving);

		boolean created = false;
		try {
			update();
			created = true;
		} finally {
			if (!created) {
				// Nobody disposes a control that was not created.
				cleanupTree();
			}
		}
	}

	/**
	 * Sets the controls displaying the fields of the object.
	 *
	 * <p>
	 * The controls are created in a context whose form model is this control, and bind themselves
	 * to the current object.
	 * </p>
	 */
	public void setContent(List<? extends ReactControl> children) {
		_content = List.copyOf(children);
		if (!_withheld) {
			replaceChildren(_content);
		}
	}

	/**
	 * Takes the content from the client, or shows it again. The content keeps its state.
	 */
	private void setWithheld(boolean withheld) {
		if (withheld == _withheld) {
			return;
		}
		_withheld = withheld;
		replaceChildren(withheld ? List.of() : _content);
	}

	/**
	 * The object whose fields are displayed, {@code null} if there is none or it is hidden.
	 */
	public TLObject getDisplayedObject() {
		return _withheld ? null : _base;
	}

	@Override
	public TLObject getCurrentObject() {
		return _overlay != null ? _overlay : _base;
	}

	@Override
	public boolean isEditMode() {
		return _editMode;
	}

	/**
	 * The scope reporting changes stored outside the form, {@code null} to not observe changes.
	 */
	ModelScope getModelScope() {
		return _modelScope;
	}

	@Override
	public FormControl getFormControl() {
		return _form;
	}

	@Override
	public void addFormModelListener(FormModelListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeFormModelListener(FormModelListener listener) {
		_listeners.remove(listener);
	}

	// -- Following the parent form --

	@Override
	public void onFormStateChanged(FormModel source) {
		if (_disposed) {
			return;
		}
		update();
	}

	@Override
	public void onValidityChanged(FormModel source) {
		if (_disposed) {
			return;
		}
		for (FormModelListener listener : new ArrayList<>(_listeners)) {
			listener.onValidityChanged(this);
		}
	}

	/**
	 * Called by the {@link ObjectFieldsSource} when the object or its mode may have changed.
	 */
	void onSourceChanged() {
		if (!_disposed) {
			update();
		}
	}

	/**
	 * Binds this control to the current object of its source, in the mode the parent form and the
	 * source allow, and announces the result to the nested fields.
	 *
	 * <p>
	 * When the edited object was deleted, the user is told if input for it is lost.
	 * </p>
	 */
	private void update() {
		TLObject owner = _parent.getCurrentObject();
		if (isEditing() && owner != null && !owner.tValid()) {
			// The parent ends the edit of its deleted object and then notifies this control. It asks
			// whether input is lost, so the input is kept until then.
			return;
		}
		ObjectFieldsSource.Target resolved = _source.resolve(owner, _parent.isEditMode());
		boolean hidden = resolved.mode() == FormVisibility.HIDDEN;
		TLObject target = resolved.object();
		FormValidationModel session = _form.getValidationModel();
		boolean editing = target != null && !hidden && session != null && _parent.isEditMode() && !_readOnly
			&& resolved.mode() != FormVisibility.READ_ONLY;

		if (_overlay == null || target != _base || session != _session) {
			if (isEditing() && owner != null && !_overlay.tValid() && losesInput()) {
				_form.inputLost();
			}
			dropOverlay();
			_base = hidden ? null : target;
			if (editing) {
				createOverlay(target, session);
			}
		}
		_editMode = editing;
		if (_overlay != null) {
			// The form forgets its participants with every new edit session.
			_form.registerParticipant(this);
		}

		observe(resolved.observedType());
		setHidden(hidden || target == null);

		boolean withheld = hidden && _overlay != null;
		if (withheld) {
			setWithheld(true);
		}
		for (FormModelListener listener : new ArrayList<>(_listeners)) {
			listener.onFormStateChanged(this);
		}
		if (!withheld) {
			// Only now that the content shows the current values.
			setWithheld(false);
		}
	}

	/** Whether the object is edited in the current edit session of the form. */
	private boolean isEditing() {
		return _overlay != null && _session != null && _session == _form.getValidationModel();
	}

	/**
	 * Starts editing the given object in the buffer the form edits it through, see
	 * {@link FormControl#rowLevel()}.
	 */
	private void createOverlay(TLObject target, FormValidationModel session) {
		_session = session;
		TLObjectOverlay formOverlay = _form.getOverlay();
		if (TLFormObjectBase.editedObject(target) == TLFormObjectBase.editedObject(formOverlay)) {
			_overlay = formOverlay;
			return;
		}
		_level = _form.rowLevel();
		_overlay = (TLObjectOverlay) _level.buffer(target);
		_level.addListener(_holder);
		if (session.getExistingOverlay(_overlay) != _overlay) {
			session.addOverlay(_overlay, _overlay.getBase());
		}
	}

	private void dropOverlay() {
		if (_level != null) {
			_level.removeListener(_holder);
			if (isEditing() && !isHeldElsewhere()) {
				_session.removeOverlay(_overlay);
				_level.release(_overlay);
			}
		}
		_level = null;
		_overlay = null;
		_session = null;
	}

	/** Whether another editor of the form edits the object through the same buffer. */
	private boolean isHeldElsewhere() {
		return _level.isHeld(_overlay, _holder);
	}

	/**
	 * Whether input is lost when this control stops editing its object. Input in a buffer that
	 * another editor holds as well is lost with the last of them.
	 */
	private boolean losesInput() {
		return _level != null && holdsInput() && !(_overlay.holdsInput() && isHeldElsewhere());
	}

	/**
	 * The object edited, if it exists and its {@link #contentHoldsInput() fields hold input}, which
	 * would be lost if another object was displayed; {@code null} otherwise.
	 */
	TLObject objectWithInput() {
		return isEditing() && _overlay.tValid() && contentHoldsInput() ? _base : null;
	}

	/**
	 * Whether the user has entered something in the content of this control: in a field, in a table,
	 * or in the fields of a further object displayed in it.
	 */
	boolean contentHoldsInput() {
		if (_level != null && _overlay.holdsInput()) {
			return true;
		}
		for (FormModelListener listener : _listeners) {
			if (listener instanceof ObjectFieldsControl nested) {
				if (nested.contentHoldsInput()) {
					return true;
				}
			} else if (listener instanceof RowSetEditor rows) {
				if (rows.holdsInput()) {
					return true;
				}
			} else if (_overlay != null && listener instanceof FormParticipant field && field.holdsInput()) {
				return true;
			}
		}
		return false;
	}

	// -- Changes stored outside the form --

	private void onDisplayed() {
		if (_disposed) {
			return;
		}
		// What was stored while the control was not displayed is unknown.
		update();
	}

	/**
	 * Observes the objects of the given type, so that an object created, changed or deleted outside
	 * the form is displayed.
	 */
	private void observe(TLStructuredType type) {
		if (type == _observedType && _modelRegistration.isActive()) {
			return;
		}
		stopObserving();
		if (type == null || _modelScope == null || !isAttached()) {
			return;
		}
		_observedType = type;
		_modelRegistration = _modelScope.addModelListener(type, this);
	}

	private void stopObserving() {
		_modelRegistration.dispose();
		_modelRegistration = Registration.NONE;
		_observedType = null;
	}

	@Override
	public void notifyChange(ModelChangeEvent event) {
		if (_disposed) {
			return;
		}
		TLObject target = _source.object(_parent.getCurrentObject());
		if (target != _base) {
			update();
			return;
		}
		if (_base == null) {
			return;
		}
		ModelChangeEvent.ChangeType change = event.getChange(_base);
		// An object displayed before its creation was delivered may have changed since.
		if (change != ModelChangeEvent.ChangeType.UPDATED && change != ModelChangeEvent.ChangeType.CREATED) {
			return;
		}
		if (_editMode) {
			// The fields show the stored values where the user has not changed anything.
			_form.reportLossOnce(() -> {
				for (FormModelListener listener : new ArrayList<>(_listeners)) {
					if (listener instanceof FormParticipant participant) {
						participant.onObjectChanged();
					}
				}
			});
			_form.fireValidityChanged();
		} else {
			for (FormModelListener listener : new ArrayList<>(_listeners)) {
				listener.onFormStateChanged(this);
			}
		}
	}

	// -- FormParticipant --

	/**
	 * Gives up the edit of an object that was deleted, so that the save does not pass over
	 * the input in its fields silently, and takes deleted parts out of the edited one.
	 */
	@Override
	public void commitPendingInput() {
		TLObjectOverlay overlay = _overlay;
		if (_level == null) {
			// Nothing is edited, or the object of the form, which the form checks itself.
			return;
		}
		if (overlay.tValid()) {
			if (overlay.isDirty() && _form.getValueListenerDispatch()
				.suspended(() -> BufferSave.dropDeletedParts(List.of(overlay)))) {
				_form.inputLost();
			}
			return;
		}
		update();
	}

	@Override
	public boolean holdsInput() {
		if (_overlay == null) {
			return false;
		}
		if (_overlay.holdsInput()) {
			return true;
		}
		for (FormModelListener listener : _listeners) {
			if (listener instanceof FormParticipant field && field.holdsInput()) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean validate() {
		// The fields of the object validate themselves as participants of the form.
		return true;
	}

	@Override
	public void checkApplyState() {
		if (_level != null) {
			// The store deletes each part taken out of a composition, see BufferSave.
			_form.editedBuffers().checkApply(List.of(_overlay));
		}
	}

	@Override
	public void announceBuffers(BufferSave save) {
		save.add(storedBuffers(), null, null);
	}

	@Override
	public List<TLObjectOverlay> storedBuffers() {
		return _level != null && _overlay.isDirty() && !_overlay.getBase().tTransient() ? List.of(_overlay) : List.of();
	}

	@Override
	public void persist(Transaction tx) {
		// Stored by applyState(), which also runs for a transient form object.
	}

	/**
	 * Stores the changes of the object, unless it is the one of the form.
	 *
	 * <p>
	 * A new (transient) object receives the changes and becomes persistent with the
	 * object that makes it so. A persistent one is stored through the {@link BufferSave} of the
	 * form's save in a transaction that joins the transaction storing the form's object. Its buffer
	 * keeps the changes until the outermost transaction is committed, so that they are still unsaved
	 * changes of the form when that transaction is rolled back or its commit fails; the form goes
	 * on with its edit session until that commit, see {@link FormControl#executeStoreState()}.
	 * </p>
	 */
	@Override
	public void applyState() {
		if (_level != null) {
			_form.storeAlong(_overlay);
		}
	}

	/**
	 * The buffer of the object, when the form edits on top of the level of its object:
	 * the form commits it with its object, see {@link FormControl#setParentLevel(EditLevel)}.
	 */
	@Override
	public Collection<TLObjectOverlay> levelBuffers() {
		EditLevel level = _form.editLevel();
		if (_level == null || level == null || !level.owns(_overlay)) {
			return List.of();
		}
		return List.of(_overlay);
	}

	@Override
	public void onObjectChanged() {
		// The form's object was stored by someone else: another object may be displayed now.
		update();
	}

	@Override
	public void cancel() {
		if (_overlay != null) {
			_overlay.reset();
		}
	}

	@Override
	public void revealAll() {
		// The fields of the object reveal their errors as participants of the form.
	}

	@Override
	public boolean isDirty() {
		return _overlay != null && _base != null && _base.tValid() && _overlay.isDirty();
	}

	@Override
	protected void onCleanup() {
		_disposed = true;
		stopObserving();
		_source.disconnect();
		_parent.removeFormModelListener(this);
		_form.unregisterParticipant(this);
		dropOverlay();
		if (_withheld) {
			// Content that is displayed is disposed as part of the state.
			for (ReactControl child : _content) {
				child.cleanupTree();
			}
		}
		super.onCleanup();
	}

}
