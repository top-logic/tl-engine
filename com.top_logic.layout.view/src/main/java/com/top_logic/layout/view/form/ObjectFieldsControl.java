/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.listener.Registration;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.servlet.DeliveryScope;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.util.error.TopLogicException;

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
 * the {@link FormControl#getOverlay() overlay of the form}, which the form stores. A control that
 * only displays its object while the form is edited displays the buffer as well, and thereby what is
 * entered elsewhere in the form.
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
 * object, or when the source yields another one, e.g. after a change stored outside the form or
 * because the user selects another object in the reference, the fields are bound to the new object.
 * The fields are created once and rebind themselves, so no subtree is disposed while a notification
 * is running.
 * </p>
 *
 * <p>
 * An edited object whose fields hold input stays until the input is saved or taken back: only then,
 * at the end of that interaction, the control turns to the object its source yields.
 * </p>
 *
 * <p>
 * An object the source wants {@link ObjectFieldsSource#isLocked() locked} is locked with the object
 * of the form: the form does not start editing if one of them is locked by someone else. When the
 * object changes during the edit, the new one is locked before the lock of the old one is released.
 * If the next object is locked by someone else, it is displayed read-only until the next edit, and
 * the user is told. The same happens in a form editing on top of another level, whose edit then holds
 * the lock, see {@link FormControl#setParentLevel(EditLevel, RowSetOwner)}. An object is not locked
 * if the user may change neither its attributes nor one of its parts displayed in the fields.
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

	/** The object the {@link #_source} yielded last, also a hidden one. */
	private TLObject _target;

	/** The controls displaying the fields of the {@link #_base object}. */
	private List<? extends ReactControl> _content = List.of();

	/**
	 * Whether the {@link #_content} is kept without being displayed, because the object is hidden.
	 */
	private boolean _withheld;

	/** Whether the {@link #_base object} is edited. */
	private boolean _editMode;

	/**
	 * The buffer {@link #_base} is edited or displayed through, {@code null} while the form is not
	 * edited. It is kept until the edit session of the form ends, also while the object is displayed
	 * only or, once its fields hold input, hidden.
	 */
	private TLObjectOverlay _overlay;

	/** The validation model of the edit session {@link #_overlay} belongs to. */
	private FormValidationModel _session;

	/**
	 * The level this control edits the {@link #_overlay} on, {@code null} for an overlay it does not
	 * check and store itself: the one of the form, and one that is only displayed.
	 */
	private EditLevel _level;

	/** Follows a value written to the {@link #_overlay} while this control edits it. */
	private final TLObjectOverlay.ValueChangeListener _valueListener = this::onValueWritten;

	/** Removes the {@link FormControl#addInputListener(Runnable) listener} calling {@link #onInput()}. */
	private final Runnable _unfollowInput;

	/** Ends {@link #recheckLock()} after each commit. */
	private final Runnable _unfollowRights;

	/** Whether {@link #followSource()} runs at the end of the interaction. */
	private boolean _following;

	/** The object displayed read-only in this edit because someone else has locked it, or {@code null}. */
	private TLObject _refused;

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
		_unfollowInput = _form.addInputListener(this::onInput);
		_unfollowRights = _form.rights().follow(this::recheckLock);

		_parent.addFormModelListener(this);
		addAttachListener(this::onDisplayed);
		addDetachListener(this::stopObserving);

		boolean created = false;
		try {
			update();
			created = true;
			if (parent instanceof ObjectFieldsControl outer) {
				outer.contentAdded();
			}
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
		_form.reportLossOnce(this::doUpdate);
	}

	private void doUpdate() {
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
		boolean displaying = target != null && !hidden;
		boolean buffered = displaying && session != null && _parent.isEditMode();
		boolean editing = buffered && !_readOnly && resolved.mode() != FormVisibility.READ_ONLY;
		_target = target;

		if (!editing && _level != null && target == _base && !contentHoldsInput()) {
			endEdit();
		}
		boolean onlyDisplayed = _level == null && _overlay != _form.getOverlay();
		if (_overlay == null || target != _base || session != _session || (hidden && onlyDisplayed)) {
			if (isEditing() && losesInput()) {
				_form.inputLost();
			}
			dropOverlay();
			_base = hidden ? null : target;
			if (buffered) {
				_session = session;
				_overlay = (TLObjectOverlay) _form.rowLevel().buffer(target);
			}
		}
		if (followLock(target, editing)) {
			editOverlay();
		} else {
			editing = false;
		}
		_editMode = editing;
		if (_overlay != null) {
			// The form forgets its participants with every new edit session.
			_form.registerParticipant(this);
		}

		observe(resolved.observedType());
		setHidden(hidden || target == null);

		boolean withheld = hidden && target != null;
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

	/**
	 * Adds the objects this control and the ones nested in it are going to edit when the form starts
	 * editing, and that must be locked for that.
	 *
	 * @param owner
	 *        The object of the parent model.
	 */
	void collectLocked(TLObject owner, Map<ObjectFieldsControl, TLObject> result) {
		ObjectFieldsSource.Target resolved = _source.resolve(owner, true);
		TLObject target = resolved.object();
		if (target == null || _readOnly || resolved.mode() == FormVisibility.HIDDEN
			|| resolved.mode() == FormVisibility.READ_ONLY) {
			return;
		}
		if (needsLock(target, true)) {
			result.put(this, TLFormObjectBase.editedObject(target));
		}
		for (FormModelListener listener : new ArrayList<>(_listeners)) {
			if (listener instanceof ObjectFieldsControl nested) {
				nested.collectLocked(target, result);
			}
		}
	}

	/**
	 * Whether the given object must be locked to be edited: a transient object is visible to no other
	 * session, and an object of which the user may change nothing is displayed only.
	 *
	 * <p>
	 * All attributes of the type count, whether they are displayed or not. If the user may write none
	 * of them, the object is locked for its parts: those edited in the content of this control, in the
	 * fields of a reference or in a table.
	 * </p>
	 *
	 * @param starting
	 *        See {@link #editsPart(TLObject, TLObject, boolean)}.
	 */
	private boolean needsLock(TLObject target, boolean starting) {
		if (!_source.isLocked()) {
			return false;
		}
		TLObject object = TLFormObjectBase.editedObject(target);
		if (object.tTransient()) {
			return false;
		}
		TLObject owner = target == _base ? getCurrentObject() : target;
		return StoreRights.mayWriteAny(object) || editsPart(object, owner, starting);
	}

	/**
	 * Whether the user may change a part of the given object in the content of this control.
	 *
	 * @param object
	 *        The stored object whose parts are looked for.
	 * @param owner
	 *        The current object of this control.
	 * @param starting
	 *        Whether the edit of the owner is about to start, so that the content does not display it
	 *        yet.
	 */
	private boolean editsPart(TLObject object, TLObject owner, boolean starting) {
		for (FormModelListener listener : new ArrayList<>(_listeners)) {
			if (listener instanceof ObjectFieldsControl nested) {
				if (nested.editsPartOf(object, owner, starting)) {
					return true;
				}
			} else if (listener instanceof RowSetEditor rows && rows.mayChangePartOf(object, owner)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the user may change a part of the given object in the fields of this control, which is
	 * nested in the ones of that object. An object this control locks itself does not count.
	 */
	private boolean editsPartOf(TLObject object, TLObject owner, boolean starting) {
		if (_source.isLocked()) {
			return false;
		}
		TLObject target;
		if (starting) {
			ObjectFieldsSource.Target resolved = _source.resolve(owner, true);
			target = _readOnly || resolved.mode() == FormVisibility.HIDDEN
				|| resolved.mode() == FormVisibility.READ_ONLY ? null : resolved.object();
		} else {
			target = _editMode ? getCurrentObject() : null;
		}
		if (target == null || !target.tValid()) {
			return false;
		}
		TLObject edited = TLFormObjectBase.editedObject(target);
		return (StoreRights.isPartOf(edited, object) && StoreRights.mayWriteAny(edited))
			|| editsPart(object, target, starting);
	}

	/**
	 * Lets the lock follow content created while the object is edited, e.g. in a tab opened then: it
	 * may edit parts of the object.
	 */
	void contentAdded() {
		if (!_source.isLocked()) {
			if (_parent instanceof ObjectFieldsControl outer) {
				outer.contentAdded();
			}
		} else if (isLockOutdated()) {
			onInput();
		}
	}

	/**
	 * Whether the edited object is locked without need, or needs a lock it does not have, because the
	 * rights of the user changed.
	 */
	private boolean isLockOutdated() {
		if (!_editMode || !_base.tValid()) {
			return false;
		}
		boolean locked = _form.locks().lockedBy(this) != null;
		return needsLock(_base, false) ? !locked : locked && !contentHoldsInput();
	}

	/**
	 * Lets the lock follow the rights of the user after a commit, once the fields have followed them.
	 *
	 * @return Whether the lock changes.
	 */
	private boolean recheckLock() {
		boolean outdated = isLockOutdated();
		if (outdated) {
			onInput();
		}
		return outdated;
	}

	/**
	 * Locks the given object if it is going to be edited, and releases the lock of an object that is
	 * not edited any longer, or that the user may not write any longer. It stays locked as long as its
	 * fields hold input, which this control stores.
	 *
	 * @return Whether the object is edited: not if it should not be, or if someone else has locked it.
	 */
	private boolean followLock(TLObject target, boolean editing) {
		EditLocks locks = _form.locks();
		TLObject object = target == null ? null : TLFormObjectBase.editedObject(target);
		if (object != _refused || !_parent.isEditMode()) {
			_refused = null;
		}
		if (!editing || !needsLock(target, true)) {
			boolean storesInput = _level != null && (!editing || contentHoldsInput());
			if (locks.lockedBy(this) != object || !storesInput) {
				locks.release(this);
			}
			return editing;
		}
		if (_refused != null) {
			return false;
		}
		try {
			locks.acquire(this, object);
			return true;
		} catch (TopLogicException ex) {
			_refused = object;
			ViewMessages.lockConflict(getReactContext(), I18NConstants.FORM_SHOWN_READ_ONLY,
				ViewMessages.namingObject(ex, object));
			return false;
		}
	}

	/** Whether the object is edited in the current edit session of the form. */
	private boolean isEditing() {
		return _overlay != null && _session != null && _session == _form.getValidationModel();
	}

	/**
	 * Makes this control check and store the {@link #_overlay}, unless it is the one of the form, which
	 * does that itself.
	 */
	private void editOverlay() {
		if (_level != null || _overlay == _form.getOverlay()) {
			return;
		}
		_level = _form.rowLevel();
		_level.addListener(_holder);
		_overlay.addValueChangeListener(_valueListener);
		if (_session.getExistingOverlay(_overlay) != _overlay) {
			_session.addOverlay(_overlay, _overlay.getBase());
		}
	}

	private void dropOverlay() {
		endEdit();
		_overlay = null;
		_session = null;
	}

	/** Leaves the check and the store of the {@link #_overlay} to others, if there are any. */
	private void endEdit() {
		if (_level != null) {
			_level.removeListener(_holder);
			_overlay.removeValueChangeListener(_valueListener);
			if (isEditing() && !isHeldElsewhere()) {
				_session.removeOverlay(_overlay);
				discardInput();
			}
		}
		_level = null;
	}

	/**
	 * Empties the buffer nobody stores any longer. It stays the buffer of its object, which others may
	 * display.
	 */
	private void discardInput() {
		if (!_overlay.tValid()) {
			_level.release(_overlay);
			return;
		}
		for (TLStructuredTypePart part : new ArrayList<>(_overlay.getChangedParts())) {
			_overlay.revert(part);
		}
	}

	/**
	 * Follows a value written to the edited object, in the same way as the form follows one written to
	 * its own object: the change of an attribute without a field is announced here, and the
	 * {@link com.top_logic.model.annotate.AttributeValueListener}s of the attribute are called. Of
	 * several editors of the object, the first one does that.
	 */
	private void onValueWritten(TLObjectOverlay overlay, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		if (!isEditing() || !_level.isFirstHolder(overlay, _holder)) {
			return;
		}
		boolean announced = _form.isDisplayed(overlay, part);
		if (!announced) {
			_session.onValueChanged(overlay, part);
			_form.notifyFieldChanged(overlay, part);
		}
		_form.getValueListenerDispatch().valueChanged(overlay, part, oldValue, newValue);
		if (!announced) {
			// At last: without this input, the control may turn to another object.
			_form.updateDirtyState();
		}
	}

	/**
	 * Turns to the object the source yields at the end of the interaction, after an input in the form:
	 * the user may have selected another object, or taken back the input that kept the edited one.
	 */
	private void onInput() {
		if (_following || _disposed || !_parent.isEditMode()) {
			return;
		}
		_following = true;
		DeliveryScope.afterInteraction(() -> {
			try {
				followSource();
			} finally {
				_following = false;
			}
		});
	}

	private void followSource() {
		TLObject owner = _parent.getCurrentObject();
		if (_disposed || !_parent.isEditMode() || _form.getValidationModel() == null || owner == null
			|| !owner.tValid()) {
			return;
		}
		if (_source.object(owner) != _target || (_level != null && !_editMode && !contentHoldsInput())
			|| isLockOutdated()) {
			update();
		}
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
		boolean edits = _level != null || _editMode;
		for (FormModelListener listener : _listeners) {
			if (listener instanceof ObjectFieldsControl nested) {
				if (nested.contentHoldsInput()) {
					return true;
				}
			} else if (listener instanceof RowSetEditor rows) {
				if (rows.holdsInput()) {
					return true;
				}
			} else if (edits && listener instanceof FormParticipant field && field.holdsInput()) {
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
		if (_level != null && _overlay.holdsInput()) {
			return true;
		}
		if (_level == null && !_editMode) {
			return false;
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
		if (_level != null) {
			_overlay.reset();
		}
	}

	@Override
	public void revealAll() {
		// The fields of the object reveal their errors as participants of the form.
	}

	@Override
	public boolean isDirty() {
		return _level != null && _base != null && _base.tValid() && _overlay.isDirty();
	}

	@Override
	protected void onCleanup() {
		_disposed = true;
		stopObserving();
		_source.disconnect();
		_unfollowInput.run();
		_unfollowRights.run();
		_parent.removeFormModelListener(this);
		_form.unregisterParticipant(this);
		dropOverlay();
		_form.locks().release(this);
		if (_withheld) {
			// Content that is displayed is disposed as part of the state.
			for (ReactControl child : _content) {
				child.cleanupTree();
			}
		}
		super.onCleanup();
	}

}
