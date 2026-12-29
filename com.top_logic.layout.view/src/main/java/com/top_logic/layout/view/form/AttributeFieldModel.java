/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Objects;

import com.top_logic.layout.react.control.form.ModelDisplay;
import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLValueNormalizer;
import com.top_logic.model.annotate.util.ValueNormalizer;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;

/**
 * {@link com.top_logic.layout.form.model.FieldModel} that reads and writes a single attribute of a
 * {@link TLObject}.
 *
 * <p>
 * The object may be a base persistent object (view mode) or a {@link TLObjectOverlay} (edit mode).
 * Dirty tracking is handled by the inherited {@link BoundFieldModel} logic which compares the
 * current value to the default value.
 * </p>
 *
 * <p>
 * A {@link TLStructuredTypePart#isDerived() derived} attribute follows the edits of the form it is
 * displayed in: while the form is edited, its value is computed in a {@link TracingScope} over the
 * form's overlays, and the attributes read by that computation are recorded. When the field of one
 * of those attributes changes, the value is computed again and
 * {@link #takeComputedValue(Object) taken} as the field's value and as the value it is dirty
 * against. A derived field is therefore never dirty, while its value change is announced to its
 * listeners like any other, so that fields depending on the derived attribute follow in turn.
 * </p>
 *
 * <p>
 * The attributes read are reported to a {@link TracingScope} the value is read in as well. A
 * control displaying the field observes them, to make the field follow a change stored to one of the
 * objects read, see {@link #setRecomputation(Runnable)}.
 * </p>
 *
 * <p>
 * An editable field of an attribute with a {@link com.top_logic.model.fallback.StorageWithFallback}
 * holds the explicit value of the attribute only, see {@link FallbackPlaceholder}. A field of such
 * an attribute that is not editable displays the value of the attribute, which is the fallback
 * while there is no explicit value. Like a derived attribute, it is read in a {@link TracingScope}
 * while the form is edited, so that the field follows a changed fallback.
 * </p>
 *
 * <p>
 * An entered value of an attribute annotated with a {@link TLValueNormalizer} is brought into its
 * canonical form before it is written to the object. The normalizer sees the object the field
 * writes to, in a form the overlay holding the other values entered there.
 * </p>
 *
 * <p>
 * Bound to a {@link TLObjectOverlay}, the field shows a value written to its attribute of the
 * overlay by someone else, e.g. an {@link com.top_logic.model.annotate.AttributeValueListener}
 * reacting to the change of another field: the field takes the written value and announces its
 * change like an edit of the user (see {@link #refreshFromObject()}). The value the field writes
 * itself is announced once, by the field. When the attribute is written again in reaction to that
 * write, the field shows the value written last, after announcing its own.
 * </p>
 */
public class AttributeFieldModel extends BoundFieldModel implements ModelDisplay.Provider {

	private TLObject _object;

	private TLStructuredTypePart _part;

	private final FormControl _form;

	/** See {@link #getModelDisplay()}. */
	private ModelDisplay _modelDisplay;

	/** See {@link #getEdit()}. */
	private AttributeChanges _edit;

	private ReadAttributes _dependencies = new ReadAttributes();

	private final FormControl.FieldChangeListener _dependencyListener = this::onFieldChanged;

	private boolean _listening;

	private Runnable _recomputation = () -> takeComputedValue(getValue());

	private final TLObjectOverlay.ValueChangeListener _overlayListener = this::onOverlayValueChanged;

	/**
	 * The overlay this model is registered at with {@link #_overlayListener}, {@code null} if not
	 * registered.
	 */
	private TLObjectOverlay _observedOverlay;

	/**
	 * Whether this model is writing to its object, so that the change announced by the overlay is
	 * the one this model announces itself.
	 */
	private boolean _writing;

	/**
	 * The value this model is {@link #_writing writing}.
	 */
	private Object _writtenValue;

	/**
	 * Whether the attribute was written again while this model was {@link #_writing writing} it,
	 * e.g. by an {@link com.top_logic.model.annotate.AttributeValueListener} reacting to the write.
	 */
	private boolean _rewritten;

	/**
	 * Creates a new model for the given attribute, outside of a form.
	 *
	 * @param object
	 *        The object to read/write values from.
	 * @param part
	 *        The attribute to bind to.
	 */
	public AttributeFieldModel(TLObject object, TLStructuredTypePart part) {
		this(object, part, null);
	}

	/**
	 * Creates a new model for the given attribute, displayed in the given form.
	 *
	 * @param object
	 *        The object to read/write values from.
	 * @param part
	 *        The attribute to bind to.
	 * @param form
	 *        The form the field is displayed in, providing the overlays a derived value is computed
	 *        over and the notifications about changed fields. {@code null} for a field outside of
	 *        a form.
	 */
	public AttributeFieldModel(TLObject object, TLStructuredTypePart part, FormControl form) {
		super(FallbackPlaceholder.fieldValue(object, part, true));
		_object = object;
		_part = part;
		_form = form;
		if (form != null) {
			followEdit(AttributeChanges.of(form));
		}
		setNormalizer(ValueNormalizer.annotated(part));
		setMandatory(part.isMandatory());
		if (isTraced()) {
			Object value = readValue();
			setDefaultValue(value);
			setValueInternal(value);
		} else {
			setDefaultValue(unchangedValue(getCachedValue()));
		}
		updateDependencyListener();
		updateOverlayListener();
	}

	/**
	 * The value of the attribute, computed over the form's overlays for a derived attribute of a
	 * form being edited.
	 *
	 * <p>
	 * Reading a computed value records the attributes the computation reads, whose changes make
	 * the field compute its value again. They are reported to the {@link TracingScope} this method
	 * is called in as well.
	 * </p>
	 */
	@Override
	protected Object readValue() {
		OverlayLookup overlays = _form == null ? null : _form.getValidationModel();
		if (!isTraced() || overlays == null) {
			_dependencies = new ReadAttributes();
			return readAttribute();
		}
		ReadAttributes dependencies = new ReadAttributes();
		Object value;
		try (TracingScope scope = TracingScope.open(ObservedComputation.recordAttributes(dependencies), overlays)) {
			value = readAttribute();
		}
		_dependencies = dependencies;
		return value;
	}

	/**
	 * The value of the attribute the field displays, see
	 * {@link FallbackPlaceholder#fieldValue(TLObject, TLStructuredTypePart, boolean)}.
	 */
	private Object readAttribute() {
		return FallbackPlaceholder.fieldValue(_object, _part, isEditable());
	}

	/**
	 * Makes the field take what it displays in its new editability as its value, since the
	 * displayed value of an attribute with a fallback depends on it, see
	 * {@link FallbackPlaceholder#fieldValue(TLObject, TLStructuredTypePart, boolean)}.
	 */
	@Override
	public void setEditable(boolean editable) {
		boolean before = isEditable();
		super.setEditable(editable);
		followEditability(before);
	}

	/**
	 * Makes the field take what it displays in its new editability as its value, see
	 * {@link #setEditable(boolean)}.
	 */
	@Override
	public void setDisabled(boolean disabled) {
		boolean before = isEditable();
		super.setDisabled(disabled);
		followEditability(before);
	}

	/**
	 * Takes the displayed value of an attribute with a fallback as the value of the field and the
	 * value it is dirty against, unless the user has changed the field.
	 *
	 * <p>
	 * The control has already been sent the displayed value on the editability change, so no value
	 * change is fired.
	 * </p>
	 *
	 * <p>
	 * While the editability stays the same, value and default are left alone: the object may hold a
	 * value just written that the field has not announced yet.
	 * </p>
	 *
	 * @param before
	 *        Whether the field was {@link #isEditable() editable} before the change.
	 */
	private void followEditability(boolean before) {
		if (isEditable() == before) {
			return;
		}
		updateDependencyListener();
		if (FallbackPlaceholder.storage(_part) == null || isObjectDeleted() || isDirty()) {
			return;
		}
		Object value = readValue();
		setDefaultValue(value);
		setValueInternal(value);
	}

	/**
	 * Whether the attributes read for the value of the field are traced, so that the field follows
	 * their changes.
	 *
	 * <p>
	 * This is the case for a {@link TLStructuredTypePart#isDerived() derived} attribute, and for an
	 * attribute with a {@link com.top_logic.model.fallback.StorageWithFallback} whose field is not
	 * editable and therefore displays the fallback while there is no explicit value.
	 * </p>
	 */
	final boolean isTraced() {
		return _part.isDerived() || (!isEditable() && FallbackPlaceholder.storage(_part) != null);
	}

	/**
	 * Registers for the changes of the form's fields while the attribute is
	 * {@link #isTraced() traced}, and deregisters otherwise.
	 */
	private void updateDependencyListener() {
		boolean listen = _form != null && isTraced();
		if (listen == _listening) {
			return;
		}
		if (listen) {
			_form.addFieldChangeListener(_dependencyListener);
		} else {
			_form.removeFieldChangeListener(_dependencyListener);
		}
		_listening = listen;
	}

	/**
	 * Registers for the value changes of the bound object, if it is a {@link TLObjectOverlay}, and
	 * deregisters from a previously bound overlay.
	 */
	private void updateOverlayListener() {
		TLObjectOverlay overlay = _object instanceof TLObjectOverlay bound ? bound : null;
		if (overlay == _observedOverlay) {
			return;
		}
		stopObservingOverlay();
		if (overlay != null) {
			overlay.addValueChangeListener(_overlayListener);
			_observedOverlay = overlay;
		}
	}

	private void stopObservingOverlay() {
		if (_observedOverlay != null) {
			_observedOverlay.removeValueChangeListener(_overlayListener);
			_observedOverlay = null;
		}
	}

	/**
	 * Shows a value written to the attribute of the bound overlay by someone else than this model.
	 *
	 * <p>
	 * A value written through an override of the attribute or the attribute it overrides is the
	 * value of the attribute as well.
	 * </p>
	 *
	 * <p>
	 * The field of an attribute with a {@link StorageWithFallback} also follows the changes of the
	 * {@link StorageWithFallback#getStorageAttr() storage attribute} holding its explicit value:
	 * the overlay announces the attribute itself only when its value in force changes, which it
	 * does not when an explicit value equal to the fallback is set or removed. Whether the
	 * attribute was written again while this model wrote it is decided from the explicit value
	 * announced for the storage attribute, since that is the value this model writes.
	 * </p>
	 */
	private void onOverlayValueChanged(TLObjectOverlay overlay, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		if (overlay != _observedOverlay) {
			return;
		}
		boolean ownPart = part.getDefinition() == _part.getDefinition();
		boolean storagePart = !ownPart && FallbackPlaceholder.isStorageAttribute(overlay.tType(), part, _part);
		if (!ownPart && !storagePart) {
			return;
		}
		if (_writing) {
			boolean announcesWrittenValue = storagePart || FallbackPlaceholder.storage(_part) == null;
			if (announcesWrittenValue && !Objects.equals(newValue, _writtenValue)) {
				_rewritten = true;
			}
			return;
		}
		refreshFromObject();
	}

	@Override
	public void setValue(Object value) {
		super.setValue(value);
		showRewrittenValue();
	}

	/**
	 * Shows the value of the attribute after it was written again while this model wrote it.
	 *
	 * <p>
	 * To be called by an override of {@link #setValue(Object)}, after the written value is
	 * announced.
	 * </p>
	 */
	protected final void showRewrittenValue() {
		if (_rewritten) {
			_rewritten = false;
			refreshFromObject();
		}
	}

	/**
	 * Computes the value again when an attribute the last computation read has changed.
	 */
	private void onFieldChanged(TLObject changedObject, TLStructuredTypePart changedPart) {
		if (!_listening) {
			// Disposed, notified from a snapshot of the listeners.
			return;
		}
		if (ReadValues.sameValue(changedObject, changedPart, _object, _part)) {
			// The own change of a derived field is no reason to compute it again.
			return;
		}
		if (_dependencies.contains(changedPart)) {
			_recomputation.run();
		}
	}

	/**
	 * Sets how the value is computed again when the field of an attribute it was computed from has
	 * changed in the form.
	 *
	 * <p>
	 * By default, the field {@link #takeComputedValue(Object) takes} its {@link #getValue() value}
	 * read anew. An observer of the computation has to run it itself, to learn what it reads.
	 * </p>
	 *
	 * @param recomputation
	 *        Computes the value and hands it to {@link #takeComputedValue(Object)}.
	 */
	final void setRecomputation(Runnable recomputation) {
		_recomputation = recomputation;
	}

	/**
	 * Takes the value of a {@link #isTraced() traced} attribute, computed again after a change of a
	 * value it depends on, as the value of the field and the value it is dirty against.
	 *
	 * <p>
	 * A derived attribute the user has edited is left to {@link #followObject()}, which keeps the
	 * input. The value written to an attribute with a fallback is part of the computed value, since
	 * it may be the explicit value set by someone else.
	 * </p>
	 *
	 * <p>
	 * The value is taken over like a stored one, so it does not reveal the errors of the field, see
	 * {@link #revealUnlessStoredValue()}.
	 * </p>
	 *
	 * @param value
	 *        The current {@link #getValue() value} of the attribute.
	 */
	final void takeComputedValue(Object value) {
		if (isObjectDeleted()) {
			return;
		}
		if (_part.isDerived() && isEdited()) {
			followObject();
			return;
		}
		Object shownValue = getCachedValue();
		setDefaultValue(value);
		if (!Objects.equals(shownValue, value)) {
			setValueInternal(value);
			fireStoredValue(shownValue, value);
		}
	}

	/**
	 * Whether the field holds an input of the user, be it one that was rejected or one that was
	 * taken back.
	 */
	private boolean isEdited() {
		return isDirty() || (_object instanceof TLObjectOverlay overlay && overlay.isChanged(_part));
	}

	/**
	 * Compares the values as values of the attribute, see
	 * {@link TLObjectOverlay#isChange(TLStructuredTypePart, Object, Object)}.
	 */
	@Override
	protected boolean isSameValue(Object value, Object defaultValue) {
		return !TLObjectOverlay.isChange(_part, value, defaultValue);
	}

	@Override
	protected TLObject normalizationObject() {
		return _object;
	}

	@Override
	protected TLStructuredTypePart normalizationAttribute() {
		return _part;
	}

	@Override
	protected void writeValue(Object value) {
		boolean before = _writing;
		Object writtenBefore = _writtenValue;
		_writing = true;
		_writtenValue = value;
		try {
			_object.tUpdate(_part, value);
		} finally {
			_writing = before;
			_writtenValue = writtenBefore;
		}
	}

	/**
	 * Whether the bound object is an overlay holding no value of its own for the attribute.
	 */
	@Override
	protected boolean holdsStoredValue() {
		return _object instanceof TLObjectOverlay overlay && !overlay.isChanged(_part);
	}

	@Override
	protected void discardWrittenValue() {
		if (_object instanceof TLObjectOverlay overlay) {
			boolean before = _writing;
			Object writtenBefore = _writtenValue;
			_writing = true;
			_writtenValue = overlay.getBaseValue(_part);
			try {
				overlay.revert(_part);
			} finally {
				_writing = before;
				_writtenValue = writtenBefore;
				// The caller shows the value the object holds after the revert.
				_rewritten = false;
			}
		}
	}

	/**
	 * Rebinds this model to a different object.
	 *
	 * <p>
	 * Called when the form switches objects or transitions between view and edit mode. Re-resolves
	 * the attribute from the new object's type, updates the default value, and fires value changed
	 * if the value differs. The field is dirty only if the new object holds an input for the
	 * attribute, e.g. because it is the object edited before. The errors of the field are hidden until the
	 * user edits it or attempts to save.
	 * </p>
	 *
	 * @param newObject
	 *        The new object to bind to.
	 */
	public void setObject(TLObject newObject) {
		Object oldValue = getCachedValue();
		_object = newObject;
		TLStructuredTypePart oldPart = _part;
		_part = resolvePart(newObject);
		if (_part != oldPart) {
			setNormalizer(ValueNormalizer.annotated(_part));
		}
		updateDependencyListener();
		updateOverlayListener();
		setMandatory(_part.isMandatory());
		Object newValue = getValue();
		setDefaultValue(unchangedValue(newValue));
		setValueInternal(newValue);

		// Reset validation state from previous object. This includes an input error: the raw text
		// it rejected belongs to an edit that is over (saved, cancelled, or on another object).
		setRevealed(false);
		discardRejectedInput();
		setModelValidationError(null);
		setModelValidationWarnings(java.util.Collections.emptyList());

		if (!Objects.equals(oldValue, newValue)) {
			fireStoredValue(oldValue, newValue);
		}
	}

	/**
	 * Whether the field edits the given object already and holds an input of the user, be it one that
	 * was rejected. The edit goes on then: {@link #setObject(TLObject) binding} the field to the
	 * object again would drop the rejected text and hide the errors shown to the user.
	 *
	 * @param object
	 *        The object the form displays.
	 */
	final boolean keepsInput(TLObject object) {
		return object == _object && object instanceof TLObjectOverlay overlay
			&& (getInputError() != null || (isDirty() && AttributeModeTracker.holdsInput(overlay, _part)));
	}

	/**
	 * Makes the field unchanged after the input in the bound object was dropped, because the user may
	 * not write the attribute: the field drops a rejected input as well, and is dirty against the
	 * value it shows now, which the same commit may have stored.
	 */
	final void discardInput() {
		discardRejectedInput();
		setDefaultValue(unchangedValue(getValue()));
	}

	/**
	 * The value the field is dirty against: the one of the object being edited where the bound
	 * object holds an input, made in this field before it was bound again, or in a field that was
	 * hidden meanwhile.
	 *
	 * @param value
	 *        The value of the bound object.
	 */
	private Object unchangedValue(Object value) {
		if (!isTraced() && _object instanceof TLObjectOverlay overlay
			&& AttributeModeTracker.holdsInput(overlay, _part)) {
			return FallbackPlaceholder.fieldValue(overlay.getBase(), _part, isEditable());
		}
		return value;
	}

	/**
	 * Makes what the controls of the field show beside its value follow the given edit: the objects
	 * in the value are shown as they are edited there, and the value the field inherits is computed
	 * over the values entered there, see {@link FallbackPlaceholder}.
	 *
	 * <p>
	 * To be called before the control of the field is created. A field of a form follows the edit of
	 * its form.
	 * </p>
	 */
	public final void followEdit(AttributeChanges edit) {
		_edit = edit;
		_modelDisplay = new EditedModelDisplay(edit, this::isReadable);
	}

	/**
	 * The edit the field {@link #followEdit(AttributeChanges) follows}, {@code null} for none.
	 */
	final AttributeChanges getEdit() {
		return _edit;
	}

	@Override
	public ModelDisplay getModelDisplay() {
		return _modelDisplay;
	}

	/**
	 * Whether the current user may see the value of the field.
	 */
	final boolean isReadable() {
		return !isObjectDeleted() && AttributeModeTracker.isReadable(_object, _part);
	}

	/**
	 * Detaches this model from the form's field-change notifications and from the value changes of
	 * the bound overlay.
	 */
	@Override
	public void dispose() {
		super.dispose();
		if (_listening) {
			_form.removeFieldChangeListener(_dependencyListener);
			_listening = false;
		}
		stopObservingOverlay();
	}

	/**
	 * The resolved attribute part.
	 */
	public TLStructuredTypePart getPart() {
		return _part;
	}

	/**
	 * The object this model currently reads from and writes to (base object or overlay).
	 *
	 * <p>
	 * Public because a field control may have to look at what it is editing, not only at its value:
	 * {@link AnnotationsFieldControlProvider} decides from the element's kind which surroundings to
	 * build for an annotation.
	 * </p>
	 */
	@Override
	public TLObject getObject() {
		return _object;
	}

	private TLStructuredTypePart resolvePart(TLObject obj) {
		TLStructuredType type = obj.tType();
		TLStructuredTypePart part = type.getPart(_part.getName());
		if (part == null) {
			throw new IllegalArgumentException(
				"Attribute '" + _part.getName() + "' not found in type '" + type + "'.");
		}
		return part;
	}
}
