/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.gui.MetaAttributeGUIHelper;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.ValueListener;
import com.top_logic.layout.form.model.DataField;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link AttributeUpdate} whose value is edited in a {@link FormMember} of an
 * {@link AttributeFormContext}.
 */
public class FieldAttributeUpdate extends AttributeUpdate {

	private FormMember _field;

	private Consumer<FormMember> _fieldInitializer;

	private final Map<Runnable, ValueListener> _inputObservers = new IdentityHashMap<>();

	/**
	 * Creates a {@link FieldAttributeUpdate}.
	 *
	 * @param overlay
	 *        The transient representative of the edited or created object, this update belongs to.
	 * @param attribute
	 *        the attribute. Must not be <code>null</code>.
	 * 
	 * @see AttributeFormContext#editObject(com.top_logic.model.TLObject)
	 */
	@FrameworkInternal
	public FieldAttributeUpdate(TLFormObject overlay, TLStructuredTypePart attribute) {
		super(overlay, attribute);
	}

	/**
	 * The given update of an {@link AttributeFormContext} with access to its field.
	 */
	public static FieldAttributeUpdate of(AttributeUpdate update) {
		return (FieldAttributeUpdate) update;
	}

	/**
	 * The {@link #getField() field} of the given update of an {@link AttributeFormContext}.
	 */
	public static FormMember fieldOf(AttributeUpdate update) {
		return of(update).getField();
	}

	/**
	 * The {@link FormMember} that was built for this {@link AttributeUpdate}, or <code>null</code>
	 * if no field was built yet.
	 */
	public FormMember getField() {
		return _field;
	}

	/**
	 * Adds an initializer for this update's field.
	 * 
	 * <p>
	 * The initializer is called, when the field for this update becomes available.
	 * </p>
	 */
	public void withField(Consumer<FormMember> fieldInitializer) {
		if (_field != null) {
			fieldInitializer.accept(_field);
		} else {
			_fieldInitializer =
				_fieldInitializer == null ? fieldInitializer : _fieldInitializer.andThen(fieldInitializer);
		}
	}

	@Override
	public boolean addInputObserver(Runnable observer) {
		if (!(_field instanceof FormField field) || _inputObservers.containsKey(observer)) {
			return false;
		}
		ValueListener listener = (sender, oldValue, newValue) -> observer.run();
		_inputObservers.put(observer, listener);
		return field.addValueListener(listener);
	}

	@Override
	public boolean removeInputObserver(Runnable observer) {
		ValueListener listener = _inputObservers.remove(observer);
		return listener != null && ((FormField) _field).removeValueListener(listener);
	}

	/**
	 * Creates an identifier for a form field to be displayed in the user interface.
	 */
	public String createFieldName() {
		if (isUpdateForCreate()) {
			return MetaAttributeGUIHelper.getAttributeIDCreate(getAttribute(), getDomain());
		} else {
			return MetaAttributeGUIHelper.getAttributeID(getAttribute(), getObject());
		}
	}

	/**
	 * Remembers the {@link FormMember} that was built to display this {@link AttributeUpdate}.
	 */
	@FrameworkInternal
	public void initField(FormMember member) {
		assert _field == null : "Must not create multiple fields for the same update: " + _field + " vs. " + member;
		_field = member;

		if (member instanceof FormField field) {
			// Bring field in sync with current state of update. The value of the update may have
			// been set by a default provider before the field was initialized.
			AttributeFormFactory.initFieldValue(this, field);
		}

		if (_fieldInitializer != null) {
			_fieldInitializer.accept(_field);
			_fieldInitializer = null;
		}
	}

	/**
	 * Transfers the value of the {@link #getField() field} to this update.
	 * 
	 * <p>
	 * Nothing happens for a {@link #isDisabled() disabled} update, for an update without field, and
	 * for a field with an invalid input.
	 * </p>
	 */
	@FrameworkInternal
	public void update() {
		if (isDisabled()) {
			return;
		}
	
		FormMember member = getField();
		if (member == null) {
			// No field was created for this update, but the update was added
			// programmatically.
			return;
		}
	
		final TLStructuredTypePart attribute = getAttribute();
		if (isSearchUpdate() && AttributeOperations.allowsSearchRange(attribute)) {
			FormContainer group = (FormContainer) member;
			FormField from = group.getField(AttributeFormFactory.SEARCH_FROM_FIELDNAME);
			FormField to = group.getField(AttributeFormFactory.SEARCH_TO_FIELDNAME);
	
			if (!(from.isValid() && to.isValid())) {
				return;
			}
	
			updateValues(from.getValue(), to.getValue());
		} else if (member instanceof FormField) {
			FormField field = (FormField) member;
	
			if (!field.isValid()) {
				return;
			}
	
			FallbackFieldDisplay fallbackDisplay = FallbackFieldDisplay.get(field);
			if (fallbackDisplay != null) {
				// The field may display the fallback value, but only its explicit value is
				// transferred to the model.
				if (!isUpdateForCreate() && !isChanged() && !fallbackDisplay.isChanged()) {
					return;
				}
				updateValue(fieldToAttributeValue(field, fallbackDisplay.getExplicitValue()));
				return;
			}

			if (!isUpdateRequired()) {
				return;
			}
	
			updateValue(fieldToAttributeValue(field));
		}
	}

	/**
	 * Service method to convert the value of the field to be a potential attribute value.
	 * 
	 * @param field
	 *        The {@link FormField} to get value form. It is expected that the field has a value
	 *        ({@link FormField#hasValue()}).
	 * @return The value that can be used as value for this {@link AttributeUpdate}.
	 * 
	 * @see AttributeFormFactory#toFieldValue(EditContext,
	 *      FormField, Object)
	 */
	@FrameworkInternal
	public final Object fieldToAttributeValue(FormField field) {
		return fieldToAttributeValue(field, field.getValue());
	}

	/**
	 * Converts the given value in the representation of the given field to a potential attribute
	 * value.
	 *
	 * @param field
	 *        The {@link FormField} the value is meant for.
	 * @param fieldValue
	 *        A value in the representation of the given field, e.g. the explicit value of a field
	 *        displaying an attribute with fallback.
	 * @return The value that can be used as value for this {@link AttributeUpdate}.
	 *
	 * @see #fieldToAttributeValue(FormField)
	 */
	@FrameworkInternal
	public final Object fieldToAttributeValue(FormField field, Object fieldValue) {
		if (field instanceof StringField) {
			if (StringServices.isEmpty(fieldValue)) {
				// The field value represents "null".
				if (getObject() != null && getAttribute() != null) {
					String storedValue = (String) getObject().tValue(getAttribute());
					if (StringServices.isEmpty(storedValue)) {
						// The current value represents "null".
						// Use the stored value instead of the empty string. This
						// prevents changing from null to "" by typing a value and
						// deleting it afterwards.
						fieldValue = storedValue;
					}
				}
			}
		} else if (field instanceof SelectField) {
			if (!((SelectField)field).isMultiple()) {
				fieldValue = singleValue(fieldValue);
			}
		} else if (field instanceof DataField) {
			if (!((DataField) field).isMultiple()) {
				fieldValue = singleValue(fieldValue);
			}
		}
		return fieldValue;
	}

	/**
	 * The single value of a single-valued field whose value may be a collection.
	 */
	private static Object singleValue(Object fieldValue) {
		if (fieldValue instanceof Collection<?> collection) {
			return collection.isEmpty() ? null : collection.iterator().next();
		}
		return fieldValue;
	}

	/**
	 * Whether field values must be transfered.
	 */
	private boolean isUpdateRequired() {
		/* Update is to create a new object. Therefore the AttributeUpdate must be updated with the
		 * value of the form field. */
		if (isUpdateForCreate()) {
			return true;
		}
		/* Update was changed before, therefore the update must changed again. This is necessary as
		 * the field may be re-changed to its old value, therefore the update must also be
		 * re-changed. (See #10966) */
		if (isChanged()) {
			return true;
		}

		/* AttributeUpdate must only be changed when field is changed. (See #9118) */
		return getField().isChanged();
	}

}
