/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.attr.storage.AttributeValueEquality;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ValueNormalizer;

/**
 * Base implementation of {@link FieldModel} with listener management and dirty tracking.
 *
 * <p>
 * Subclasses can override value storage by overriding {@link #getValue()} and
 * {@link #setValueInternal(Object)}.
 * </p>
 *
 * <p>
 * A value given to {@link #setValue(Object)} is brought into its canonical form by the
 * {@link #setNormalizer(ValueNormalizer) normalizer} of the field before it is taken. A value the
 * field takes over by {@link #setValueInternal(Object)} is not normalized: it is shown as it is.
 * </p>
 */
public class AbstractFieldModel implements FieldModel {

	private Object _value;

	private Object _defaultValue;

	private boolean _editable = true;

	private boolean _disabled;

	private boolean _mandatory;

	private boolean _nullable = true;

	private ResKey _error;

	/** See {@link #getRejectedInput()}. */
	private Object _rejectedInput;

	private List<ResKey> _warnings = Collections.emptyList();

	private ResKey _modelError;

	private List<ResKey> _modelWarnings = Collections.emptyList();

	private boolean _revealed;

	private List<FieldModelListener> _listeners = Collections.emptyList();

	private ValueNormalizer _normalizer;

	/**
	 * Creates a new model with the given initial value.
	 *
	 * @param initialValue
	 *        The initial value, also used as default for dirty tracking.
	 */
	public AbstractFieldModel(Object initialValue) {
		_value = initialValue;
		_defaultValue = initialValue;
	}

	@Override
	public Object getValue() {
		return _value;
	}

	@Override
	public void setValue(Object value) {
		Object newValue = normalize(value);
		Object oldValue = _value;
		if (AttributeValueEquality.INSTANCE.equals(oldValue, newValue)) {
			fireIfRewritten(value, newValue);
			return;
		}
		_value = newValue;
		fireValueChanged(oldValue, newValue);
	}

	/**
	 * The {@link ValueNormalizer} bringing a value given to {@link #setValue(Object)} into its
	 * canonical form, or {@code null} if a value is taken as given.
	 */
	public ValueNormalizer getNormalizer() {
		return _normalizer;
	}

	/**
	 * Sets the {@link #getNormalizer() normalizer} of this field.
	 */
	public void setNormalizer(ValueNormalizer normalizer) {
		_normalizer = normalizer;
	}

	/**
	 * The canonical form of the given value, as the {@link #getNormalizer() normalizer} computes it
	 * for the {@link #normalizationObject() object} and {@link #normalizationAttribute() attribute}
	 * this field edits.
	 *
	 * <p>
	 * Called by {@link #setValue(Object)} implementations before they take a value.
	 * </p>
	 *
	 * @param value
	 *        The value given to the field.
	 * @return The value the field takes, the given value itself if the field has no normalizer.
	 */
	protected final Object normalize(Object value) {
		if (_normalizer == null) {
			return value;
		}
		return _normalizer.normalize(normalizationObject(), normalizationAttribute(), value);
	}

	/**
	 * Announces a value that {@link #normalize(Object) normalization} rewrote to the value the field
	 * already holds.
	 *
	 * <p>
	 * The value of the field does not change, but an input still shows the value it gave, which it
	 * replaces with the canonical form only when it is told about it.
	 * </p>
	 *
	 * @param value
	 *        The value given to the field.
	 * @param normalized
	 *        The {@link #normalize(Object) canonical form} of the given value, which the field
	 *        already holds.
	 */
	protected final void fireIfRewritten(Object value, Object normalized) {
		if (!AttributeValueEquality.INSTANCE.equals(value, normalized)) {
			fireValueChanged(normalized, normalized);
		}
	}

	/**
	 * The object whose value this field edits, as the {@link #getNormalizer() normalizer} sees it.
	 *
	 * @return {@code null} for a field that is not bound to an attribute, which is the default.
	 */
	protected TLObject normalizationObject() {
		return null;
	}

	/**
	 * The attribute this field edits, as the {@link #getNormalizer() normalizer} sees it.
	 *
	 * @return {@code null} for a field that is not bound to an attribute, which is the default.
	 */
	protected TLStructuredTypePart normalizationAttribute() {
		return null;
	}

	/**
	 * Internal setter that does not fire listeners. For use by subclasses.
	 */
	protected void setValueInternal(Object value) {
		_value = value;
	}

	/**
	 * The last value stored via {@link #setValueInternal(Object)} or on construction.
	 *
	 * <p>
	 * Unlike {@link #getValue()}, which subclasses may override to read live from an external
	 * source, this method always returns the internally cached value. Use this to detect changes
	 * when the external source has already been updated (e.g., after a KB commit) but the cached
	 * state has not yet been synchronized.
	 * </p>
	 */
	protected final Object getCachedValue() {
		return _value;
	}

	/**
	 * Whether the field holds an input of the user: another value than the one it started with, or
	 * an input that was {@link #getInputError() rejected}, which is part of no value.
	 */
	@Override
	public boolean isDirty() {
		return getInputError() != null || !isSameValue(_value, _defaultValue);
	}

	/**
	 * Whether the given values are the same value of this field, so that holding the one instead of
	 * the other does not make the field {@link #isDirty() dirty}.
	 *
	 * @param value
	 *        The value of the field.
	 * @param defaultValue
	 *        The value the field is compared with.
	 */
	protected boolean isSameValue(Object value, Object defaultValue) {
		return AttributeValueEquality.INSTANCE.equals(value, defaultValue);
	}

	/**
	 * Whether the value is currently editable.
	 *
	 * <p>
	 * The effective editability combines the state set by {@link #setEditable(boolean)} with the
	 * {@link #isDisabled() disabled} state: a disabled field is not editable, regardless of
	 * {@link #setEditable(boolean)}.
	 * </p>
	 */
	@Override
	public boolean isEditable() {
		return _editable && !_disabled;
	}

	/**
	 * Sets the editability state.
	 *
	 * <p>
	 * The field is only {@link #isEditable() editable} if it is also not
	 * {@link #isDisabled() disabled}. Fires
	 * {@link FieldModelListener#onEditabilityChanged(FieldModel, boolean)} if the effective
	 * editability changes.
	 * </p>
	 */
	public void setEditable(boolean editable) {
		if (_editable == editable) {
			return;
		}
		boolean before = isEditable();
		_editable = editable;
		handleEditabilityChange(before);
	}

	@Override
	public boolean isDisabled() {
		return _disabled;
	}

	/**
	 * Sets the disabled state.
	 *
	 * <p>
	 * A disabled field is not {@link #isEditable() editable}; the state set by
	 * {@link #setEditable(boolean)} is kept and applies again when the field is no longer
	 * disabled.
	 * </p>
	 *
	 * <p>
	 * Fires {@link FieldModelListener#onDisabledChanged(FieldModel, boolean)} if the state changes,
	 * followed by {@link FieldModelListener#onEditabilityChanged(FieldModel, boolean)} if the
	 * effective editability changes with it.
	 * </p>
	 */
	public void setDisabled(boolean disabled) {
		if (_disabled == disabled) {
			return;
		}
		boolean before = isEditable();
		_disabled = disabled;
		fireDisabledChanged(disabled);
		handleEditabilityChange(before);
	}

	private void handleEditabilityChange(boolean before) {
		boolean after = isEditable();
		if (before == after) {
			return;
		}
		fireEditabilityChanged(after);
		// Validation visibility depends on editable state.
		fireValidationChanged();
	}

	@Override
	public boolean isMandatory() {
		return _mandatory;
	}

	/**
	 * Sets the mandatory flag.
	 *
	 * <p>
	 * Fires {@link FieldModelListener#onValidationChanged(FieldModel)}.
	 * </p>
	 */
	public void setMandatory(boolean mandatory) {
		if (_mandatory == mandatory) {
			return;
		}
		_mandatory = mandatory;
		fireValidationChanged();
	}

	@Override
	public boolean isNullable() {
		return _nullable;
	}

	/**
	 * Sets whether {@code null} is a legal value for this field.
	 */
	public void setNullable(boolean nullable) {
		_nullable = nullable;
	}

	@Override
	public boolean hasError() {
		if (_error != null) {
			return true;
		}
		// Model-level errors only visible when editable and revealed.
		return isEditable() && _revealed && _modelError != null;
	}

	@Override
	public ResKey getError() {
		if (_error != null) {
			return _error;
		}
		return (isEditable() && _revealed) ? _modelError : null;
	}

	@Override
	public boolean hasWarnings() {
		if (!_warnings.isEmpty()) {
			return true;
		}
		// Model-level warnings only visible when editable and revealed.
		return isEditable() && _revealed && !_modelWarnings.isEmpty();
	}

	@Override
	public List<ResKey> getWarnings() {
		List<ResKey> visibleModelWarnings = (isEditable() && _revealed) ? _modelWarnings : Collections.emptyList();
		if (_warnings.isEmpty()) return visibleModelWarnings;
		if (visibleModelWarnings.isEmpty()) return _warnings;
		List<ResKey> combined = new ArrayList<>(_warnings);
		combined.addAll(visibleModelWarnings);
		return combined;
	}

	/**
	 * Whether model-level validation errors are visible.
	 *
	 * <p>
	 * Initially {@code false} for create forms. Set to {@code true} when the user interacts with
	 * the field (blur) or attempts to submit.
	 * </p>
	 */
	public boolean isRevealed() {
		return _revealed;
	}

	/**
	 * Makes model-level validation errors visible and fires validation changed.
	 */
	public void setRevealed(boolean revealed) {
		if (_revealed != revealed) {
			_revealed = revealed;
			fireValidationChanged();
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Unlike a model validation error, this one is not produced by a constraint but by the input,
	 * while the model still holds the last accepted value. It is therefore visible regardless of
	 * {@link #isRevealed()}, and makes the field {@link #isDirty() dirty}.
	 * </p>
	 *
	 * @see #setError(ResKey)
	 */
	@Override
	public ResKey getInputError() {
		return _error;
	}

	@Override
	public Object getRejectedInput() {
		return _rejectedInput;
	}

	@Override
	public void rejectInput(ResKey error, Object input) {
		setInputError(Objects.requireNonNull(error), input);
	}

	@Override
	public void discardRejectedInput() {
		setInputError(null, null);
	}

	/**
	 * Sets an {@link #getInputError() input error} without knowing the input it is about, e.g. for a
	 * verdict about a value the user has entered.
	 *
	 * <p>
	 * An error found while reading an input is reported with {@link #rejectInput(ResKey, Object)},
	 * which keeps the input as well.
	 * </p>
	 *
	 * <p>
	 * Fires {@link FieldModelListener#onValidationChanged(FieldModel)}.
	 * </p>
	 *
	 * @param error
	 *        The error key, or {@code null} to clear.
	 */
	public void setError(ResKey error) {
		setInputError(error, null);
	}

	private void setInputError(ResKey error, Object input) {
		if (Objects.equals(_error, error) && Objects.equals(_rejectedInput, input)) {
			return;
		}
		_error = error;
		_rejectedInput = input;
		fireValidationChanged();
	}

	@Override
	public void setModelValidationError(ResKey error) {
		if (!Objects.equals(_modelError, error)) {
			_modelError = error;
			fireValidationChanged();
		}
	}

	@Override
	public void setModelValidationWarnings(List<ResKey> warnings) {
		List<ResKey> newWarnings = warnings.isEmpty() ? Collections.emptyList() : List.copyOf(warnings);
		if (!_modelWarnings.equals(newWarnings)) {
			_modelWarnings = newWarnings;
			fireValidationChanged();
		}
	}

	@Override
	public void addListener(FieldModelListener listener) {
		if (_listeners.isEmpty()) {
			_listeners = new ArrayList<>();
		}
		_listeners.add(listener);
	}

	@Override
	public void removeListener(FieldModelListener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Resets the default value used for dirty tracking.
	 */
	public void setDefaultValue(Object defaultValue) {
		_defaultValue = defaultValue;
	}

	/**
	 * Fires {@link FieldModelListener#onValueChanged(FieldModel, Object, Object)}.
	 *
	 * <p>
	 * A field that takes another value holds no {@link #getRejectedInput() rejected input} any more,
	 * whoever has set the value: the input was an attempt to replace the former one. An error
	 * {@link #setError(ResKey) set without an input} may be about the value taken, it is up to who has
	 * set it.
	 * </p>
	 */
	protected void fireValueChanged(Object oldValue, Object newValue) {
		if (_rejectedInput != null && !AttributeValueEquality.INSTANCE.equals(oldValue, newValue)) {
			discardRejectedInput();
		}
		FieldModelListener[] snapshot = _listeners.toArray(new FieldModelListener[0]);
		for (FieldModelListener listener : snapshot) {
			listener.onValueChanged(this, oldValue, newValue);
		}
	}

	/**
	 * Fires {@link FieldModelListener#onEditabilityChanged(FieldModel, boolean)}.
	 */
	protected void fireEditabilityChanged(boolean editable) {
		FieldModelListener[] snapshot = _listeners.toArray(new FieldModelListener[0]);
		for (FieldModelListener listener : snapshot) {
			listener.onEditabilityChanged(this, editable);
		}
	}

	/**
	 * Fires {@link FieldModelListener#onDisabledChanged(FieldModel, boolean)}.
	 */
	protected void fireDisabledChanged(boolean disabled) {
		FieldModelListener[] snapshot = _listeners.toArray(new FieldModelListener[0]);
		for (FieldModelListener listener : snapshot) {
			listener.onDisabledChanged(this, disabled);
		}
	}

	/**
	 * Fires {@link FieldModelListener#onValidationChanged(FieldModel)}.
	 */
	protected void fireValidationChanged() {
		FieldModelListener[] snapshot = _listeners.toArray(new FieldModelListener[0]);
		for (FieldModelListener listener : snapshot) {
			listener.onValidationChanged(this);
		}
	}
}
