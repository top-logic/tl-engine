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
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.Visibility;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;

/**
 * Fields of the object a single-valued reference of a form's object points to, edited together
 * with the form's object.
 *
 * <p>
 * The control is the {@link FormModel} of the fields nested into it: they display the
 * {@link #getReferencedObject() referenced object} and, while the form is edited, a
 * {@link TLObjectOverlay} of it. The overlay belongs to the edit session of the enclosing
 * {@link FormControl}: it is registered in the form's {@link FormValidationModel} (so that
 * constraints of either object see the values entered for the other one), and this control takes
 * part in the form's editing lifecycle as {@link FormParticipant}. Dirty state, validation, the
 * write-rights check, cancel and save are therefore those of the form; a save stores the changes of
 * the referenced object in the transaction storing the form's object. A form editing on top of
 * the {@link FormControl#setParentLevel(EditLevel) level of its object} - the dialog of a table
 * cell, say - edits the referenced object in a buffer of its own level and commits it into that
 * level with its object.
 * </p>
 *
 * <p>
 * The reference may be a forward or a backward reference. The control follows the display mode of
 * the reference on the form's object: a reference that is hidden (statically, on creation, by a
 * dynamic visibility, or because the user may not read it) displays nothing, a reference that is
 * read-only by its visibility displays the referenced object without editing it. That the
 * reference itself cannot be changed (a backward reference, or one the user may not write) does not
 * make the referenced object read-only: the control does not replace the referenced object, it
 * edits it, and the rights on its attributes are checked by its fields.
 * </p>
 *
 * <p>
 * A reference that becomes hidden or read-only while the form is edited keeps the changes entered
 * in the fields of the referenced object: they are saved with the form as far as the user may write
 * the attributes, and displayed again with the reference.
 * </p>
 *
 * <p>
 * Without a referenced object, the control is hidden. It follows the referenced object: when the
 * form displays another object, or when the reference points to another object after a change
 * stored outside the form (e.g. a command creating or deleting the referenced object), the fields
 * are bound to the new object. The fields are created once and rebind themselves, so no subtree is
 * disposed while a notification is running.
 * </p>
 */
public class ObjectFieldsControl extends ReactFormGroupControl
		implements FormModel, FormModelListener, FormParticipant, ModelListener {

	private final FormModel _parent;

	private final FormControl _form;

	private final String _attribute;

	private final boolean _readOnly;

	private final ModelScope _modelScope;

	private final List<FormModelListener> _listeners = new ArrayList<>();

	/** Computes the dynamic mode of the reference. */
	private final AttributeModeTracker _modeTracker;

	/** The reference on the type of the form's current object, {@code null} if it has none. */
	private TLStructuredTypePart _reference;

	/**
	 * The object the reference points to, {@code null} for none, and for a hidden reference without
	 * an {@link #_overlay}.
	 */
	private TLObject _base;

	/** The controls displaying the fields of the referenced object. */
	private List<? extends ReactControl> _content = List.of();

	/**
	 * Whether the {@link #_content} is kept without being displayed, because the reference was hidden
	 * while its object is edited.
	 */
	private boolean _withheld;

	/** Whether the {@link #_base referenced object} is edited. */
	private boolean _editMode;

	/**
	 * The overlay editing {@link #_base}, {@code null} outside editing. It is kept until the edit
	 * session of the form ends, also while the object is displayed only or hidden.
	 */
	private TLObjectOverlay _overlay;

	/** The validation model of the edit session {@link #_overlay} is registered in. */
	private FormValidationModel _session;

	private TLStructuredType _observedType;

	private Registration _modelRegistration = Registration.NONE;

	private boolean _disposed;

	/**
	 * Creates an {@link ObjectFieldsControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param parent
	 *        The model of the form (or of the enclosing {@link ObjectFieldsControl}) whose object
	 *        holds the reference.
	 * @param attribute
	 *        The name of the single-valued reference on the object of the parent model.
	 * @param readOnly
	 *        Whether the referenced object is displayed without being edited, also while the form is
	 *        edited.
	 * @param modelScope
	 *        The scope reporting changes stored outside the form, {@code null} to not observe
	 *        changes.
	 */
	public ObjectFieldsControl(ReactContext context, FormModel parent, String attribute, boolean readOnly,
			ModelScope modelScope) {
		super(context, null, false, false, GroupBorder.NONE, true, List.of(), List.of());
		_parent = parent;
		_form = parent.getFormControl();
		_attribute = attribute;
		_readOnly = readOnly;
		_modelScope = modelScope;
		_modeTracker = new AttributeModeTracker(_form, this::onModeDependencyChanged);
		_modeTracker.followCommits(this, _form);

		_parent.addFormModelListener(this);
		addAttachListener(this::onDisplayed);
		addDetachListener(this::stopObserving);

		update();
	}

	/**
	 * Sets the controls displaying the fields of the referenced object.
	 *
	 * <p>
	 * The controls are created in a context whose form model is this control, and bind themselves
	 * to the current referenced object.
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
	 * The object the reference points to, {@code null} if there is none or the reference is
	 * hidden.
	 */
	public TLObject getReferencedObject() {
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

	private void onModeDependencyChanged() {
		if (!_disposed) {
			update();
		}
	}

	/**
	 * Binds this control to the object the reference currently points to, in the mode the parent
	 * form and the reference allow, and announces the result to the nested fields.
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
		TLStructuredTypePart reference = owner == null || !owner.tValid() ? null : owner.tType().getPart(_attribute);
		FormVisibility mode;
		if (reference == null) {
			_modeTracker.detach();
			_modeTracker.forgetRights();
			mode = FormVisibility.HIDDEN;
		} else {
			mode = mode(owner, reference);
		}

		boolean hidden = mode == FormVisibility.HIDDEN;
		TLObject target = reference == null ? null : referenced(owner, reference);
		FormValidationModel session = _form.getValidationModel();
		boolean editing = target != null && !hidden && session != null && _parent.isEditMode() && !_readOnly
			&& mode != FormVisibility.READ_ONLY;

		if (_overlay == null || target != _base || session != _session) {
			if (isEditing() && owner != null && !_overlay.tValid() && holdsInput()) {
				_form.inputLost();
			}
			dropOverlay();
			_base = hidden ? null : target;
			if (editing) {
				EditLevel level = _form.editLevel();
				// A form editing on top of the level of its object commits the overlay into that
				// level, see levelBuffers().
				_overlay = level != null ? (TLObjectOverlay) level.buffer(target) : TLObjectOverlay.newOverlay(target);
				_session = session;
				session.addOverlay(_overlay, target);
			}
		}
		_editMode = editing;
		if (_overlay != null) {
			// The form forgets its participants with every new edit session.
			_form.registerParticipant(this);
		}

		_reference = reference;
		observe(reference);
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

	/**
	 * The display mode of the reference on the given object: {@link FormVisibility#HIDDEN},
	 * {@link FormVisibility#READ_ONLY}, or {@link FormVisibility#EDITABLE}.
	 */
	private FormVisibility mode(TLObject owner, TLStructuredTypePart reference) {
		if (!_modeTracker.checkDisplayable(owner, reference)) {
			_modeTracker.detach();
			return FormVisibility.HIDDEN;
		}

		_modeTracker.attach(reference);
		switch (_modeTracker.computeDynamicMode(owner, _parent.isEditMode())) {
			case HIDDEN:
				return FormVisibility.HIDDEN;
			case READ_ONLY:
			case DISABLED:
				return FormVisibility.READ_ONLY;
			case EDITABLE:
			case MANDATORY:
				return FormVisibility.EDITABLE;
			case DEFAULT:
			default:
				Visibility visibility = AttributeModeTracker.isNewObject(owner)
					? DisplayAnnotations.getCreateVisibility(reference)
					: DisplayAnnotations.getVisibility(reference);
				switch (visibility) {
					case HIDDEN:
						return FormVisibility.HIDDEN;
					case READ_ONLY:
						return FormVisibility.READ_ONLY;
					default:
						return FormVisibility.EDITABLE;
				}
		}
	}

	private static TLObject referenced(TLObject owner, TLStructuredTypePart reference) {
		Object value = owner.tValue(reference);
		if (value instanceof TLObject target && target.tValid()) {
			return target;
		}
		return null;
	}

	/** Whether the referenced object is edited in the current edit session of the form. */
	private boolean isEditing() {
		return _overlay != null && _session != null && _session == _form.getValidationModel();
	}

	private void dropOverlay() {
		if (isEditing()) {
			_session.removeOverlay(_overlay);
			EditLevel level = _form.editLevel();
			if (level != null) {
				level.release(_overlay);
			}
		}
		_overlay = null;
		_session = null;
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
	 * Observes the objects of the type the reference points to, so that a referenced object
	 * created, changed or deleted outside the form is displayed.
	 */
	private void observe(TLStructuredTypePart reference) {
		TLStructuredType type = targetType(reference);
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

	private static TLStructuredType targetType(TLStructuredTypePart reference) {
		if (!(reference instanceof TLReference)) {
			return null;
		}
		TLType type = reference.getType();
		return type instanceof TLStructuredType structured ? structured : null;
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
		TLObject owner = _parent.getCurrentObject();
		TLObject target = _reference == null || owner == null || !owner.tValid() ? null : referenced(owner, _reference);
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
	 * Gives up the edit of a referenced object that was deleted, so that the save does not pass over
	 * the input in its fields silently, and takes deleted parts out of the edited one.
	 */
	@Override
	public void commitPendingInput() {
		TLObjectOverlay overlay = _overlay;
		if (overlay == null) {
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
		// The fields of the referenced object validate themselves as participants of the form.
		return true;
	}

	@Override
	public void checkApplyState() {
		if (_overlay != null) {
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
		return _overlay != null && _overlay.isDirty() && !_base.tTransient() ? List.of(_overlay) : List.of();
	}

	@Override
	public void persist(Transaction tx) {
		// Stored by applyState(), which also runs for a transient form object.
	}

	/**
	 * Stores the changes of the referenced object.
	 *
	 * <p>
	 * A new (transient) referenced object receives the changes and becomes persistent with the
	 * object that makes it so. A persistent one is stored through the {@link BufferSave} of the
	 * form's save in a transaction that joins the transaction storing the form's object. Its buffer
	 * keeps the changes until the outermost transaction is committed, so that they are still unsaved
	 * changes of the form when that transaction is rolled back or its commit fails; the form goes
	 * on with its edit session until that commit, see {@link FormControl#executeStoreState()}.
	 * </p>
	 */
	@Override
	public void applyState() {
		if (_overlay != null) {
			_form.storeAlong(_overlay);
		}
	}

	/**
	 * The buffer of the referenced object, when the form edits on top of the level of its object:
	 * the form commits it with its object, see {@link FormControl#setParentLevel(EditLevel)}.
	 */
	@Override
	public Collection<TLObjectOverlay> levelBuffers() {
		EditLevel level = _form.editLevel();
		if (_overlay == null || level == null || !level.owns(_overlay)) {
			return List.of();
		}
		return List.of(_overlay);
	}

	@Override
	public void onObjectChanged() {
		// The form's object was stored by someone else: the reference may point elsewhere now.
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
		// The fields of the referenced object reveal their errors as participants of the form.
	}

	@Override
	public boolean isDirty() {
		return _overlay != null && _base != null && _base.tValid() && _overlay.isDirty();
	}

	@Override
	protected void onCleanup() {
		_disposed = true;
		stopObserving();
		_modeTracker.detach();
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
