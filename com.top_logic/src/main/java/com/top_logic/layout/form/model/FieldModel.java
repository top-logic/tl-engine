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
}
