/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.model;

import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.form.ValidationResult;

/**
 * Lightweight model for a single form field value.
 *
 * <p>
 * Captures typed value, dirty tracking, and edit lifecycle.
 * </p>
 */
public interface FieldModel {

	/**
	 * The current typed value.
	 */
	Object getValue();

	/**
	 * Sets the typed value.
	 *
	 * <p>
	 * Fires {@link FieldModelListener#onValueChanged(FieldModel, Object, Object)} if the value
	 * changes.
	 * </p>
	 *
	 * @param value
	 *        The new value. May be {@code null}.
	 */
	void setValue(Object value);

	/**
	 * Whether the user has changed the field: its value differs from its default/original, or the
	 * field holds an input that was rejected.
	 *
	 * <p>
	 * A change is reported by {@link FieldModelListener#onValueChanged(FieldModel, Object, Object)} or,
	 * for an input rejected or taken back, by
	 * {@link FieldModelListener#onValidationChanged(FieldModel)}.
	 * </p>
	 */
	boolean isDirty();

	/**
	 * The error the last input was rejected with (e.g. a text that is no number), or {@code null} if
	 * the last input was accepted.
	 *
	 * @see #rejectInput(ResKey, Object)
	 */
	default ResKey getInputError() {
		return null;
	}

	/**
	 * The last input, if the field has rejected it: what the user entered, in the form the control
	 * received it in.
	 *
	 * <p>
	 * The rejected input is no value of the field, which keeps its last accepted one. It is held
	 * together with the {@link #getInputError() error} rejecting it, so that every control displaying
	 * the field shows what the user has to correct, also one created after the input was rejected.
	 * </p>
	 *
	 * @return {@code null} if the last input was accepted, or if what was entered is not known.
	 */
	default Object getRejectedInput() {
		return null;
	}

	/**
	 * Rejects an input that cannot be read as a value of the field.
	 *
	 * <p>
	 * The value of the field does not change. The field has the given {@link #getInputError() error}
	 * and is {@link #isDirty() dirty} until the input is {@link #discardRejectedInput() discarded} or
	 * the field takes another value. Fires
	 * {@link FieldModelListener#onValidationChanged(FieldModel)}.
	 * </p>
	 *
	 * @param error
	 *        Why the input is rejected, not {@code null}.
	 * @param input
	 *        The {@link #getRejectedInput() rejected input}, {@code null} if it is not known.
	 *
	 * @implNote Does nothing by default, for a model that cannot hold an input error.
	 */
	default void rejectInput(ResKey error, Object input) {
		// No input error supported.
	}

	/**
	 * Drops the {@link #getRejectedInput() rejected input} and its {@link #getInputError() error}, so
	 * that the field shows its value again. Does nothing if no input is rejected.
	 *
	 * <p>
	 * Called when the user has entered an input that is accepted, and when the edit is over.
	 * </p>
	 */
	default void discardRejectedInput() {
		// No input error supported.
	}

	/**
	 * Whether the value is currently editable.
	 *
	 * <p>
	 * Only an editable field accepts user input. A field that is not editable is presented either
	 * as a read-only value display or, if it is {@link #isDisabled() disabled}, as an inactive
	 * input.
	 * </p>
	 */
	boolean isEditable();

	/**
	 * Whether the field is presented as an inactive input.
	 *
	 * <p>
	 * A disabled field is never {@link #isEditable() editable}: it accepts no user input and its
	 * value is never written. The flag only decides the presentation of the non-editable field: an
	 * input control that is visibly inactive instead of a read-only display of the value.
	 * </p>
	 *
	 * <p>
	 * Changes are reported through {@link FieldModelListener#onDisabledChanged(FieldModel, boolean)}.
	 * </p>
	 */
	default boolean isDisabled() {
		return false;
	}

	/**
	 * Whether a value is required.
	 */
	boolean isMandatory();

	/**
	 * Whether {@code null} is a legal value for this field.
	 *
	 * <p>
	 * Non-nullable fields (e.g. primitive and enum properties without {@code @Nullable}) never hold
	 * {@code null}; UI controls can suppress "clear" affordances such as an empty placeholder
	 * option in a select.
	 * </p>
	 */
	default boolean isNullable() {
		return true;
	}

	/**
	 * Whether the field currently has a validation error.
	 */
	boolean hasError();

	/**
	 * The current validation error, or {@code null} if no error.
	 */
	ResKey getError();

	/**
	 * Whether the field currently has validation warnings.
	 */
	boolean hasWarnings();

	/**
	 * The current validation warnings, or an empty list if none.
	 */
	List<ResKey> getWarnings();

	/**
	 * Sets a validation error from the {@code FormValidationModel}.
	 *
	 * <p>
	 * This is called by the view's bridging listener to propagate model-level
	 * validation results.
	 * </p>
	 *
	 * @param error
	 *        The error key, or {@code null} to clear.
	 */
	default void setModelValidationError(ResKey error) {
		// Default no-op, overridden in AbstractFieldModel.
	}

	/**
	 * Sets validation warnings from the {@code FormValidationModel}.
	 *
	 * @param warnings
	 *        The warning keys, or empty list to clear.
	 */
	default void setModelValidationWarnings(List<ResKey> warnings) {
		// Default no-op, overridden in AbstractFieldModel.
	}

	/**
	 * Applies a {@link ValidationResult} from the {@code FormValidationModel} to this field.
	 *
	 * @param result
	 *        The validation result to apply.
	 */
	default void applyValidationResult(ValidationResult result) {
		if (result.isValid()) {
			setModelValidationError(null);
		} else {
			setModelValidationError(result.getErrors().get(0));
		}
		setModelValidationWarnings(result.getWarnings());
	}

	/**
	 * Adds a listener for value, editability, disabled state, and validation changes.
	 */
	void addListener(FieldModelListener listener);

	/**
	 * Removes a previously added listener.
	 */
	void removeListener(FieldModelListener listener);

	/**
	 * Creates a model holding the given value apart from this model, to edit it before it is
	 * written back to this model, e.g. in a dialog that may be cancelled.
	 *
	 * <p>
	 * The buffer is a model of the same kind as this one: whatever a control reads from this model
	 * besides its value - the options of a {@link SelectFieldModel}, for instance - it reads from
	 * the buffer as well. Only the value is kept apart; writing it back is the caller's task.
	 * </p>
	 *
	 * @param value
	 *        The value the buffer starts with, a copy of the value of this model.
	 * @return A new model not connected to the value of this model.
	 */
	default AbstractFieldModel createBuffer(Object value) {
		return new AbstractFieldModel(value);
	}
}
