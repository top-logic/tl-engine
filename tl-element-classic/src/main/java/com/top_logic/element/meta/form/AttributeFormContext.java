/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;

import com.top_logic.basic.Logger;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeUpdate.StoreAlgorithm;
import com.top_logic.element.meta.AttributeUpdate.UpdateCheck;
import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.form.overlay.FormObjectOverlay;
import com.top_logic.element.meta.form.overlay.ObjectConstructor;
import com.top_logic.element.meta.form.overlay.ObjectCreation;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.form.tag.DisplayProvider;
import com.top_logic.element.meta.form.tag.TagProviderAnnotation;
import com.top_logic.element.meta.gui.MetaAttributeGUIHelper;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.event.Modification;
import com.top_logic.layout.Control;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormContextStoreAlgorithm;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.mig.html.Media;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link FormContext} for attributes and their values.
 *
 * <p>
 * The process of editing a persistent object through a form allowing user input is as follows:
 * </p>
 * 
 * <ul>
 * <li>An {@link AttributeFormContext} is created.</li>
 * 
 * <li>For each attribute of the edited object:
 * <ul>
 * <li>A {@link FieldProvider} is determined from the attribute's configuration, see
 * {@link FieldProviderAnnotation}.</li>
 * <li>The {@link FieldProvider} creates a form field through
 * {@link FieldProvider#getFormField(EditContext, String)}. This process includes the initialization
 * of the created field with the base value of the attribute, see
 * {@link AbstractFieldProvider#initValue(EditContext, FormMember)}. By
 * default, this process takes the value to edit from {@link EditContext#getCorrectValues()},
 * potentially converts it to a value that can be displayed in a form field by
 * {@link AttributeFormFactory#toFieldValue(EditContext, FormField, Object)},
 * and initializes the field value through {@link FormField#initializeField(Object)}.</li>
 * <li>A {@link DisplayProvider} is determined from the attribute's configuration, see
 * {@link TagProviderAnnotation}</li>
 * <li>The {@link DisplayProvider} creates a {@link Control} through
 * {@link DisplayProvider#createDisplay(EditContext, FormMember)} for the
 * attribute's {@link FormMember} created in the previous step.</li>
 * <li>The attribute's control is rendered to the UI, interacts with the browser and updates the
 * form field's value based on user input.</li>
 * </ul>
 * </li>
 * 
 * <li>The user requests to save the form values.</li>
 * 
 * <li>The input is checked for consistency by calling {@link FormContext#checkAll()}. This in turn
 * performs the following steps for all edited fields:
 * <ul>
 * <li>The {@link FormField}'s input is checked for syntactical errors.</li>
 * <li>Potential dependencies that are attached to {@link FormField}s are checked.</li>
 * <li>The {@link FormField}s new value is converted through
 * {@link FieldAttributeUpdate#fieldToAttributeValue(FormField)} to a value suitable for storage.</li>
 * <li>The converted value is set to the {@link EditContext#getCorrectValues()} and the
 * {@link EditContext} is marked as {@link AttributeUpdate#isChanged() changed}, if the new value
 * differs from the value the edit operation started with.</li>
 * <li>The {@link UpdateCheck} {@link AttributeUpdate#setUpdateCheck(UpdateCheck) registered} for
 * the {@link EditContext} is {@link UpdateCheck#checkUpdate(AttributeUpdate) tested}.</li>
 * </ul>
 * </li>
 * 
 * <li>A transaction is started in the persistency layer.</li>
 * <li>The new values from {@link AttributeUpdate#isChanged() changed} {@link EditContext}s are
 * stored back to the persistency layer by a call to {@link FormContext#store()}. This in turn
 * performs the following steps on each field:
 * <ul>
 * <li>All {@link FormContextStoreAlgorithm}s
 * {@link FormContext#addStoreAlgorithm(FormContextStoreAlgorithm) registered} in the context are
 * called.</li>
 * <li>All object creations (objects transiently allocated during the edit operation, e.g. new
 * composite values) are performed: {@link ObjectCreation#create()}.</li>
 * <li>All updates are performed:
 * {@link FormObjectOverlay#store(AttributeUpdateContainer)}. This calls
 * the {@link StoreAlgorithm} for all {@link EditContext}s, see
 * {@link EditContext#setStoreAlgorithm(StoreAlgorithm)}. The storage algorithm by default calls
 * {@link StorageImplementation#update(AttributeUpdate)} on the storage implementation of the
 * attribute, which in turn calls
 * {@link StorageImplementation#setAttributeValue(TLObject, TLStructuredTypePart, Object)}
 * with the {@link EditContext#getCorrectValues() updated value} from the {@link EditContext}. This
 * method is finally responsible to perform an operation on the persistent object, e.g. setting a
 * value on the underlying {@link KnowledgeObject}, see
 * {@link KnowledgeObject#setAttributeValue(String, Object)}.</li>
 * <li>All deletions (objects marked for deletion during the edit operation, e.g. removed composite
 * values) are performed: {@link Modification#execute()}.</li>
 * </ul>
 * </li>
 * 
 * <li>The transaction in the persistency layer is committed.</li>
 * <li>The UI is updated.</li>
 * </ul>
 *
 * @author    <a href="mailto:kbu@top-logic.com">Karsten Buch</a>
 */
public class AttributeFormContext extends FormContext {

	private static final Property<FormObjectOverlay> OVERLAY = TypedAnnotatable.property(FormObjectOverlay.class, "overlay");

	/** Glue Object that ties {@link FormContext} back to the underlying object. */
	private final AttributeUpdateContainer _updateContainer;

	private final Media _media;

	/**
	 * Creates a {@link AttributeFormContext}.
	 *
	 * @see FormContext#FormContext(String, ResPrefix)
	 */
	public AttributeFormContext(String name, ResPrefix resPrefix) {
		this(name, resPrefix, Media.BROWSER);
	}
	
	/**
	 * Creates a {@link AttributeFormContext}.
	 *
	 * @param name
	 *        See {@link #getName()}.
	 * @param resPrefix
	 *        See {@link #getResources()}
	 * @param media
	 *        See {@link #getOutputMedia()}
	 */
	public AttributeFormContext(String name, ResPrefix resPrefix, Media media) {
		super(name, resPrefix);
		_updateContainer = new AttributeUpdateContainer(this);
		_media = media;
	}
	
	/**
	 * Creates an {@link AttributeFormContext} with a default name.
	 *
	 * @param resPrefix
	 *        See {@link FormContext#FormContext(String, ResPrefix)}.
	 */
	public AttributeFormContext(ResPrefix resPrefix) {
		this(resPrefix, Media.BROWSER);
	}
	
	/**
	 * Creates an {@link AttributeFormContext} with a default name.
	 *
	 * @param resPrefix
	 *        See {@link FormContext#FormContext(String, ResPrefix)}.
	 * @param media
	 *        The output media.
	 */
	public AttributeFormContext(ResPrefix resPrefix, Media media) {
		this("attributeform", resPrefix, media);
	}

	/**
	 * The {@link AttributeUpdateContainer} with {@link AttributeUpdate}s for attributes displayed
	 * in this form.
	 */
	public final AttributeUpdateContainer getAttributeUpdateContainer() {
		return _updateContainer;
	}

	/**
	 * The current output media.
	 */
	public Media getOutputMedia() {
		return _media;
	}

	/**
	 * @see AttributeUpdateContainer#editObject(TLObject)
	 */
	public FormObjectOverlay editObject(TLObject object) {
		return _updateContainer.editObject(object);
	}

	/**
	 * @see AttributeUpdateContainer#createObject(TLStructuredType, String)
	 */
	public FormObjectOverlay createObject(TLStructuredType type, String domain) {
		return _updateContainer.createObject(type, domain);
	}

	/**
	 * @see AttributeUpdateContainer#createObject(TLStructuredType, String, TLObject)
	 */
	public FormObjectOverlay createObject(TLStructuredType type, String domain, TLObject container) {
		return _updateContainer.createObject(type, domain, container);
	}

	/**
	 * @see AttributeUpdateContainer#createObject(TLStructuredType, String, TLObject,
	 *      ObjectConstructor)
	 */
	public FormObjectOverlay createObject(TLStructuredType type, String domain, TLObject container,
			ObjectConstructor constructor) {
		return _updateContainer.createObject(type, domain, container, constructor);
	}

	@Override
	public void store() {
		super.store();
		_updateContainer.store();
	}

    /**
	 * The field displaying the value of the given attribute of the given object.
	 *
	 * @param attributeName
	 *        The name of the meta attribute to get the constraint for.
	 * @param object
	 *        The attributed to identify the constraint.
	 * @return The requested {@link FormField}.
	 */
	public FormField getField(String attributeName, TLObject object) throws NoSuchElementException {
		TLStructuredType type = object.tType();
		TLStructuredTypePart attribute = type.getPart(attributeName);
		if (attribute == null) {
			throw new NoSuchElementException("No such attribute '" + attributeName + "' in '" + type + "'.");
		}
		return getField(object, attribute);
	}

	private FormField getField(TLObject object, TLStructuredTypePart attribute) throws NoSuchElementException {
		try {
			return getField(getAttributeID(object, attribute));
		} catch (NoSuchElementException ex) {
			throw (NoSuchElementException) new NoSuchElementException("No field for attribute '" + attribute + "' "
				+ (object == null ? "" : "of object '" + object + "' ") + "in this form, existing members: "
				+ names(getMembers())).initCause(ex);
		}
	}

	private String names(Iterator<? extends FormMember> members) {
		StringBuilder result = new StringBuilder();
		while (members.hasNext()) {
			if (result.length() > 0) {
				result.append(", ");
			}
			FormMember member = members.next();
			AttributeUpdate update = AttributeFormFactory.getAttributeUpdate(member);
			if (update == null) {
				result.append("'");
				result.append(member.getName());
				result.append("'");
			} else {
				result.append(update.getAttribute());
				if (update.getObject() != null) {
					result.append(" of ");
					result.append(update.getObject());
				}
			}
		}
		return result.toString();
	}

	private String getAttributeID(TLObject attributed, String attributeName) {
		return getAttributeID(attributed, attributed.tType().getPart(attributeName));
	}

	private String getAttributeID(TLClass type, String attributeName) {
		return getAttributeID(null, type.getPart(attributeName));
	}

	private String getAttributeID(TLObject attributed, TLStructuredTypePart part) {
		if (part == null) {
			return null;
		}
		return MetaAttributeGUIHelper.getAttributeID(part, attributed);
	}

    /**
	 * Check if a field for the given attribute name exists in this context.
	 * 
	 * @param attributeName
	 *        name of an attribute
	 * @param object
	 *        an {@link TLObject}
	 */
	public boolean hasField(String attributeName, TLObject object) throws NoSuchAttributeException {
		String attributeID = getAttributeID(object, attributeName);
		if (attributeID != null) {
			return this.hasMember(attributeID);
		} else {
            return false;
        }
    }
    
    /**
     * Check if a field for the given attribute name exists in this context.
     * 
     * @param attributeName
     *      name of an attribute
     * @param meta
     *      an {@link TLClass}
     */
    public boolean hasField(String attributeName, TLClass meta) throws NoSuchAttributeException {
		String attributeID = getAttributeID(meta, attributeName);
		if (attributeID != null) {
			return this.hasMember(attributeID);
		} else {
			return false;
		}
    }
    
	/**
	 * Looks up the {@link FormMember} that holds input for the given {@link AttributeUpdate}.
	 */
	public FormField getField(AttributeUpdate update) {
		FormMember member = getMember(update);
		if (member instanceof FormField) {
			return (FormField) member;
		}
		return null;
	}

	/**
	 * Looks up the {@link FormMember} that holds input for the given {@link AttributeUpdate}.
	 */
	public FormMember getMember(AttributeUpdate update) {
		return FieldAttributeUpdate.fieldOf(update);
	}

    /**
	 * Variant of {@link #getField(String, TLObject)} if the object is <code>null</code> (to be
	 * created).
	 *
	 * @param attributeName
	 *        The name of the attribute to get the field for.
	 * @param type
	 *        The type to identify the field.
	 * @return The requested {@link FormField}.
	 */
	public FormField getField(String attributeName, TLClass type) throws NoSuchElementException {
		TLStructuredTypePart attribute = type.getPart(attributeName);
		if (attribute == null) {
			throw new NoSuchElementException("No such attribute '" + attributeName + "' in '" + type + "'.");
		}
		return getField((TLObject) null, attribute);
    }

    /**
	 * @param attributeName
	 *        The name of the attribute to get the field for.
	 * @param object
	 *        The object to identify the field.
	 * @return The requested {@link FormField}.
	 *
	 * @see FormContainer#getFirstMemberRecursively(String)
	 */
	public FormMember getFirstMemberRecursively(String attributeName, TLObject object) throws NoSuchAttributeException {
		return this.getFirstMemberRecursively(attributeName, object, object.tType());
    }

	/**
	 * Finds the first member displaying the given attribute of the given object.
	 *
	 * @param aKey
	 *        The name of the attribute.
	 * @param anAttr
	 *        The object whose attribute is displayed.
	 * @param type
	 *        The type in which the attribute is resolved.
	 * @return The requested member, or {@code null}, if the type has no such attribute.
	 *
	 * @see FormContainer#getFirstMemberRecursively(String)
	 */
	public FormMember getFirstMemberRecursively(String aKey, TLObject anAttr, TLStructuredType type)
			throws NoSuchAttributeException {
		TLStructuredTypePart attribute = type.getPart(aKey);
		if (attribute == null) {
			Logger.info("No such attribute '" + aKey + "' in '" + type + "'.", this);
			return null;
		}
		return getFirstMemberRecursively(getAttributeID(anAttr, attribute));
    }

    /**
     * The container holding the two fields of a range attribute (from - to).
     *
     * @param    aKey     The name of the meta attribute to get the constraint for.
     * @param    anAttr   The attributed to identify the constraint.
     * @return   The two element sized constraints.
     */
	public FormContainer getRangeContainer(String aKey, TLObject anAttr) throws NoSuchAttributeException {
    	return (FormContainer) getField(aKey, anAttr);
    }

    /**
	 * Get the map from {@link AttributeUpdate} to the {@link FormMember} displaying it.
	 *
	 * @return The map sorted by attribute order.
	 */
	protected Map getAttributeConstraintMap() {
		TreeMap result = new TreeMap(); // To sort the attributes according to attribute sort order

		for (AttributeUpdate update : _updateContainer.getAllUpdates()) {
			String name = MetaAttributeGUIHelper.getAttributeID(update.getAttribute(), update.getObject());
			if (hasMember(name)) {
				result.put(update, getMember(name));
			}
		}

		return result;
	}

	/**
	 * Get all {@link AttributeUpdate}s that have a {@link FormMember} in this context.
	 *
	 * @return The updates sorted by attribute order.
	 */
	public Collection getAllUpdatesWithFormConstraints() {
	    return this.getAttributeConstraintMap().keySet();
	}

	/**
	 * Creates the {@link FormMember} for the given update and adds it to this context.
	 *
	 * @return The created member, or {@code null}, if no member is created for the update.
	 *
	 * @see #createFormMemberForUpdate(AttributeUpdate)
	 */
	public FormMember addFormConstraintForUpdate(AttributeUpdate update) {
		FormMember theMember = this.createFormMemberForUpdate(update);
		if (theMember != null) {
            this.addMember(theMember);
		}
		return theMember;
	}

	/**
	 * Allocates the {@link FormMember} displaying and editing the model value represented by the
	 * given {@link AttributeUpdate}.
	 * 
	 * <p>
	 * Note: The resulting member is <b>not automatically added</b> to this {@link FormContext}. Use
	 * {@link #addFormConstraintForUpdate(AttributeUpdate)} to automatically add the new field
	 * directly to this {@link FormContext}. Alternatively, you can add the resulting field to a
	 * custom {@link FormContainer} created in this {@link FormContext}, or use
	 * {@link #addFormContainerForOverlay(TLFormObject)} to allocate one for an edited or created
	 * object and add the resulting field to this one.
	 * </p>
	 *
	 * @param update
	 *        The model value to edit.
	 * @return The field model to display at the UI, or <code>null</code>, if no field can be
	 *         allocated to display the given model value.
	 * 
	 * @see #addFormConstraintForUpdate(AttributeUpdate)
	 */
	public FormMember createFormMemberForUpdate(AttributeUpdate update) {
		// Check for null update
		if (update == null) {
			return null;
		}

		return AttributeFormFactory.getInstance().toFormMember(update, _updateContainer);
	}

	/**
	 * Creates a new {@link FormContainer} for the given {@link TLFormObject} and adds it directly
	 * to this {@link FormContext}.
	 * 
	 * @see #createFormContainerForOverlay(TLFormObject)
	 */
	public FormContainer addFormContainerForOverlay(TLFormObject overlay) {
		FormContainer result = createFormContainerForOverlay(overlay);
		addMember(result);
		return result;
	}

	/**
	 * Creates a {@link FormContainer} for displaying fields for the given overlay object.
	 * 
	 * <p>
	 * Note: The resulting {@link FormContainer} is not automatically added to this
	 * {@link FormContext}. Alternatively, {@link #addFormContainerForOverlay(TLFormObject)} can be
	 * used.
	 * </p>
	 *
	 * <p>
	 * Note: The resulting {@link FormContainer} is not automatically populated with fields for the
	 * given overlay, use {@link #createFormMemberForUpdate(AttributeUpdate)}.
	 * </p>
	 *
	 * @param overlay
	 *        The {@link TLFormObject} to be displayed.
	 * @return A new {@link FormContainer} for the given {@link TLFormObject}.
	 */
	public FormContainer createFormContainerForOverlay(TLFormObject overlay) {
		FormGroup result = new FormGroup(overlay.getFormId(), getResources());
		FormObjectOverlay formOverlay = FormObjectOverlay.of(overlay);
		formOverlay.initContainer(result);
		result.set(OVERLAY, formOverlay);
		return result;
	}

	/**
	 * Determines whether a special {@link FormContainer} was created for the given overlay.
	 * 
	 * @param overlay
	 *        The {@link TLFormObject} to check.
	 * @return Whether a {@link FormContainer} was created via
	 *         {@link #createFormContainerForOverlay(TLFormObject)}.
	 * 
	 * @see #createFormContainerForOverlay(TLFormObject)
	 * @see FormObjectOverlay#getFormContainer()
	 */
	public boolean hasOwnFormContainer(TLFormObject overlay) {
		return FormObjectOverlay.of(overlay).internalContainer() != null;
	}

	/**
	 * Finds the {@link FormContainer} associated with the given {@link TLFormObject}.
	 * 
	 * @see #createFormContainerForOverlay(TLFormObject)
	 */
	public FormContainer getFormContainerForOverlay(TLFormObject overlay) {
		return FormObjectOverlay.of(overlay).getFormContainer();
	}

	/**
	 * The {@link TLFormObject} the given {@link FormContainer} was
	 * {@link #createFormContainerForOverlay(TLFormObject) created} for.
	 * 
	 * @see #createFormContainerForOverlay(TLFormObject)
	 */
	public FormObjectOverlay getOverlay(FormContainer container) {
		return container.get(OVERLAY);
	}

	@Override
	public boolean checkAll() {
		if (!locallyCheckAll()) {
			return false;
		}

		_updateContainer.update();

		return _updateContainer.check();
	}

	/**
	 * Checks that all inputs in the fields are valid.
	 * 
	 * @return Whether all UI constraints are fulfilled.
	 */
	protected final boolean locallyCheckAll() {
		return super.checkAll();
	}

}