/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.overlay;

import static com.top_logic.basic.shared.collection.CollectionUtilShared.*;
import static com.top_logic.model.util.TLModelUtil.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.element.meta.ChangeAware;
import com.top_logic.element.meta.FormChangeAware;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.AttributeFormFactory;
import com.top_logic.element.meta.form.FallbackFieldDisplay;
import com.top_logic.element.meta.form.FieldAttributeUpdate;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.mig.html.Media;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.TLModelUtil;

/**
 * Base class for transient {@link TLObject} backed up by values from a {@link FormContext form}
 * currently being edited.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@FrameworkInternal
public abstract class FormObjectOverlay extends TransientObject implements TLFormObject {

	private final AttributeUpdateContainer _scope;

	private final TLStructuredType _type;

	/**
	 * The {@link AttributeUpdate}s of this object, indexed by the
	 * {@link TLStructuredTypePart#getDefinition() definition} of their attribute.
	 *
	 * <p>
	 * An attribute and its overrides share one value, so they share one update, whichever of them
	 * it is looked up with. The update itself is bound to the attribute of the type of this object
	 * (see {@link AttributeOperations#getAttributeOverride(TLObject, TLStructuredTypePart)}), whose
	 * annotations it applies.
	 * </p>
	 */
	private Map<TLStructuredTypePart, AttributeUpdate> _updates = new HashMap<>();

	/**
	 * The callbacks waiting for the creation of an {@link AttributeUpdate}, see
	 * {@link #withUpdate(TLStructuredTypePart, Consumer)}, indexed like {@link #_updates}.
	 */
	private Map<TLStructuredTypePart, Consumer<AttributeUpdate>> _updateFutures;

	private FormContainer _formContainer;

	private String _id;

	/**
	 * Creates a {@link FormObjectOverlay}.
	 * 
	 * @param scope
	 *        The {@link AttributeUpdateContainer} with all current edit operations.
	 * @param type
	 *        The type of the transient object.
	 */
	public FormObjectOverlay(AttributeUpdateContainer scope, TLStructuredType type, String id) {
		_scope = scope;
		_type = type;
		_id = id;
	}

	/**
	 * The {@link AttributeUpdateContainer} with all current edit operations.
	 */
	@Override
	public AttributeUpdateContainer getScope() {
		return _scope;
	}

	/**
	 * The given object of an {@link AttributeFormContext} with access to its form representation.
	 */
	public static FormObjectOverlay of(TLFormObject overlay) {
		return (FormObjectOverlay) overlay;
	}

	@Override
	public Media getOutputMedia() {
		return _scope.getOutputMedia();
	}

	/**
	 * The {@link FormContainer} that was
	 * {@link AttributeFormContext#createFormContainerForOverlay(TLFormObject) created} for this
	 * overlay object.
	 *
	 * @see AttributeFormContext#createFormContainerForOverlay(TLFormObject)
	 */
	public FormContainer getFormContainer() {
		return _formContainer == null ? _scope.getFormContext() : _formContainer;
	}

	/**
	 * @see #getFormContainer()
	 */
	@FrameworkInternal
	public void initContainer(FormContainer formContainer) {
		if (_formContainer != null) {
			throw new IllegalStateException("Overlay has already a form container.");
		}
		_formContainer = formContainer;
	}

	/**
	 * Access to the {@link FormContainer} set in {@link #initContainer(FormContainer)}.
	 * 
	 * <p>
	 * May be <code>null</code> when {@link #initContainer(FormContainer)} was not called yet.
	 * Otherwise the same value as in {@link #getFormContainer()}.
	 * </p>
	 */
	@FrameworkInternal
	public FormContainer internalContainer() {
		return _formContainer;
	}

	@Override
	public final Iterable<AttributeUpdate> getUpdates() {
		return _updates.values();
	}

	/**
	 * The field representing the given attribute in the form.
	 * 
	 * @return The form representation of the given attribute or <code>null</code>, if the given
	 *         attribute is not part of the current form.
	 */
	public final FormMember getField(TLStructuredTypePart attribute) {
		AttributeUpdate update = getUpdate(attribute);
		return (update == null) ? null : FieldAttributeUpdate.fieldOf(update);
	}

	@Override
	public final Object getBaseValue(TLStructuredTypePart attribute) {
		AttributeUpdate update = getUpdate(attribute);
		return update == null ? defaultValue(attribute) : update.getCorrectValues();
	}
	
	@Override
	public final AttributeUpdate getUpdate(TLStructuredTypePart part) {
		return _updates.get(part.getDefinition());
	}

	@Override
	public void withUpdate(TLStructuredTypePart attribute, Consumer<AttributeUpdate> callback) {
		AttributeUpdate update = getUpdate(attribute);
		if (update == null) {
			Map<TLStructuredTypePart, Consumer<AttributeUpdate>> futures = mkUpdateFutures();
			TLStructuredTypePart definition = attribute.getDefinition();
			Consumer<AttributeUpdate> clash = futures.put(definition, callback);
			if (clash != null) {
				futures.put(definition, clash.andThen(callback));
			}
		} else {
			callback.accept(update);
		}
	}

	private Map<TLStructuredTypePart, Consumer<AttributeUpdate>> mkUpdateFutures() {
		if (_updateFutures == null) {
			_updateFutures = new HashMap<>();
		}
		return _updateFutures;
	}

	/**
	 * Adds the given {@link AttributeUpdate} to this object.
	 */
	private final void addUpdate(AttributeUpdate update) {
		TLStructuredTypePart definition = update.getAttribute().getDefinition();
		_updates.put(definition, update);
		if (_updateFutures != null) {
			Consumer<AttributeUpdate> future = _updateFutures.remove(definition);
			if (future != null) {
				future.accept(update);
			}
		}
	}

	@Override
	public final AttributeUpdate removeUpdate(TLStructuredTypePart attribute) {
		return _updates.remove(attribute.getDefinition());
	}

	@Override
	public abstract TLObject getEditedObject();

	/**
	 * The {@link #getEditedObject() edited object}: an edited object reports the life-cycle
	 * information of the persistent object, an object being created has none before it is
	 * allocated.
	 */
	@Override
	protected TLObject persistentCounterpart() {
		return getEditedObject();
	}

	@Override
	public String getFormId() {
		return _id;
	}

	@Override
	public abstract String getDomain();

	@Override
	public TLStructuredType tType() {
		return _type;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * In a {@link TracingScope}, the read is reported to the scope's trace.
	 * </p>
	 */
	@Override
	public Object tValue(TLStructuredTypePart part) {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object overlayValue = scope.read(this, part);
			if (overlayValue != TracingScope.PLAIN) {
				return overlayValue;
			}
		}
		return part.getStorageImplementation().getFormValue(this, part);
	}

	@Override
	public Object getFieldValue(TLStructuredTypePart part) {
		FormMember member = getField(part);

		if (member instanceof FormField field) {
			if (!field.hasValue()) {
				return null;
			}

			AttributeUpdate update = getUpdate(part);
			// The field of an attribute with fallback edits the value of the storage attribute, which
			// may be empty even if the attribute itself cannot.
			FallbackFieldDisplay display = FallbackFieldDisplay.get(field);
			TLStructuredTypePart edited = display == null ? part : display.getStorageAttribute();
			return toModelValue(edited, update, FieldAttributeUpdate.of(update).fieldToAttributeValue(field));
		} else if (member == null) {
			AttributeUpdate fallbackUpdate = fallbackUpdateStoringIn(part);
			if (fallbackUpdate != null) {
				// The explicit value of an attribute with fallback is edited in the field of that
				// attribute, the storage attribute has no field of its own.
				FormField fallbackField = (FormField) FieldAttributeUpdate.fieldOf(fallbackUpdate);
				Object explicitValue = FallbackFieldDisplay.get(fallbackField).getExplicitValue();
				return toModelValue(part, fallbackUpdate,
					FieldAttributeUpdate.of(fallbackUpdate).fieldToAttributeValue(fallbackField, explicitValue));
			}
		}
		return getBaseValue(part);
	}

	/**
	 * The {@link AttributeUpdate} of an attribute with fallback whose field edits the explicit
	 * value stored in the given storage attribute, or <code>null</code> if there is none.
	 */
	private AttributeUpdate fallbackUpdateStoringIn(TLStructuredTypePart storageAttribute) {
		TLStructuredTypePart storageDefinition = storageAttribute.getDefinition();
		for (AttributeUpdate update : getUpdates()) {
			if (FieldAttributeUpdate.fieldOf(update) instanceof FormField field) {
				FallbackFieldDisplay display = FallbackFieldDisplay.get(field);
				if (display != null && display.getStorageAttribute().getDefinition() == storageDefinition) {
					return update;
				}
			}
		}
		return null;
	}

	/**
	 * Converts the value of an {@link AttributeUpdate} to the value of the given attribute in the
	 * model.
	 */
	private Object toModelValue(TLStructuredTypePart part, AttributeUpdate update, Object attributeValue) {
		Object uiValue = update.convertValue(attributeValue);
		StorageMapping<?> storageMapping = part.getStorageImplementation().getValueMapping(part);
		if (storageMapping != null) {
			if (part.isMultiple()) {
				return toDBValues(part, storageMapping, uiValue);
			} else {
				return toDBValue(storageMapping, uiValue);
			}
		}
		return uiValue;
	}

	private Object toDBValues(TLStructuredTypePart part, StorageMapping<?> storageMapping, Object uiValues) {
		Collection<Object> dbValues = createCollection(part);
		for (Object uiValue : nonNull((Collection<?>) uiValues)) {
			Object dbValue = toDBValue(storageMapping, uiValue);
			dbValues.add(dbValue);
		}
		return dbValues;
	}

	private Object toDBValue(StorageMapping<?> storageMapping, Object uiValue) {
		return storageMapping.getBusinessObject(storageMapping.getStorageObject(uiValue));
	}

	/** Create a {@link Collection} for the values of the given {@link TLStructuredTypePart}. */
	private Collection<Object> createCollection(TLStructuredTypePart attribute) {
		if (!attribute.isMultiple()) {
			throw new IllegalArgumentException("Attribute is not multiple: " + qualifiedName(attribute));
		}
		if (attribute.isBag()) {
			return new ArrayList<>();
		} else {
			// Values must not appear multiple times, cannot use List.
			if (attribute.isOrdered()) {
				return new LinkedHashSet<>();
			} else {
				return new HashSet<>();
			}
		}
	}

	@Override
	public Set<? extends TLObject> tReferers(TLReference ref) {
		TLStructuredType owningType = ref.getDefinition().getOwner();
		
		Set<TLObject> result = new HashSet<>();
		for (TLFormObject object : getScope().getAllOverlays()) {
			if (TLModelUtil.isCompatibleType(owningType, object.tType())) {
				Object value = object.tValue(ref);
				if (value instanceof Collection<?>) {
					if (((Collection<?>) value).contains(this)) {
						result.add(object);
					}
				} else if (value == this) {
					result.add(object);
				}
			}
		}

		// For edited objects, consider references from the outside of the current edit scope.
		TLObject editedObject = getEditedObject();
		if (editedObject != null) {
			for (TLObject persistentObject : editedObject.tReferers(ref)) {
				TLFormObject overlay = getScope().getOverlay(persistentObject, null);
				if (overlay == null) {
					result.add(persistentObject);
				} else {
					result.add(overlay);
				}
			}
		}

		return result;
	}

	@Override
	public void tUpdate(TLStructuredTypePart part, Object value) {
		AttributeUpdate update = getUpdate(part);
		if (update == null) {
			TLObject object = getEditedObject();
			if (object == null) {
				update = newCreateUpdate(part);
			} else {
				update = newEditUpdateDefault(part, false);
			}
		}

		update.setValue(value);

		FormMember member = FieldAttributeUpdate.fieldOf(update);
		if (member instanceof FormField) {
			FormField field = (FormField) member;
			AttributeFormFactory.initFieldValue(update, field);
		}
		
		update.touch();
	}

	/**
	 * Stores all updates to attributes of this overlay object.
	 * 
	 * @param updateContainer
	 *        All updates of the current transaction.
	 */
	public Modification store(AttributeUpdateContainer updateContainer) {
		Iterable<AttributeUpdate> updates = getUpdates();
		for (AttributeUpdate update : updates) {
			update.checkUpdate();
		}

		Modification result = Modification.NONE;
		for (AttributeUpdate update : updates) {
			if (this instanceof ChangeAware) {
				TLStructuredTypePart attribute = update.getAttribute();
				((ChangeAware) this).notifyPreChange(attribute.getName(), update.getCorrectValues());
			}
		
			result = result.andThen(update.store());
		}
		if (this instanceof FormChangeAware) {
			((FormChangeAware) this).updateValues(updateContainer);
		}
		return result;
	}

	@Override
	public AttributeUpdate newEditUpdateCustom(TLStructuredTypePart attribute, boolean disabled, boolean mandatory) {
		AttributeUpdate result = newUpdate(attribute);
		if (result == null) {
			return null;
		}
		return result.editUpdateCustom(disabled, mandatory);
	}

	@Override
	public AttributeUpdate newEditUpdateCustom(TLStructuredTypePart attribute, boolean disabled, boolean mandatory,
			AnnotationLookup annotations) {
		AttributeUpdate update = newEditUpdateCustom(attribute, disabled, mandatory);
		if (update == null) {
			return null;
		}
		update.setLocalAnnotations(annotations);
		return update;
	}

	@Override
	public AttributeUpdate newEditUpdateDefault(TLStructuredTypePart attribute, boolean disabled) {
		AttributeUpdate result = newUpdate(attribute);
		if (result == null) {
			return null;
		}
		return result.editUpdateDefault(disabled);
	}

	@Override
	public AttributeUpdate newCreateUpdate(TLStructuredTypePart attribute) {
		AttributeUpdate result = newUpdate(attribute);
		if (result == null) {
			return null;
		}
		return result.createUpdate();
	}

	@Override
	public AttributeUpdate newSearchUpdate(TLStructuredTypePart attribute, Object presetValue, Object presetValue2) {
		AttributeUpdate result = newUpdate(attribute);
		if (result == null) {
			return null;
		}
		return result.searchUpdate(presetValue, presetValue2);
	}

	private AttributeUpdate newUpdate(TLStructuredTypePart attribute) {
		TLStructuredTypePart specializedAttribute = AttributeOperations.getAttributeOverride(this, attribute);
		if (specializedAttribute == null) {
			return null;
		}

		AttributeUpdate existing = _updates.get(specializedAttribute.getDefinition());
		if (existing != null) {
			// May happen due to legacy code forcing an update creation while the update has already
			// been created before.
			return existing;
		}

		AttributeUpdate result = new FieldAttributeUpdate(this, specializedAttribute);
		addUpdate(result);
		return result;
	}

	@Override
	protected String toStringValues() {
		return super.toStringValues() + ", edited: " + String.valueOf(getEditedObject());
	}
}
