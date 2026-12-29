/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model;

import java.util.List;

import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.check.InstanceCheck;

/**
 * Methods from <code>com.top_logic.element.meta.StorageImplementation</code> that are needed in
 * "com.top_logic".
 * <p>
 * These methods are used by the transient {@link TLModel} which is used by the
 * <code>com.top_logic.element.model.generate.WrapperGenerator</code>.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public interface StorageDetail {

	/**
	 * Whether the attribute is read-only and therefore does not support storing values.
	 */
	boolean isReadOnly();

	/**
	 * Whether a change of a value stored by this storage can be detected from the changes of a
	 * commit.
	 * 
	 * <p>
	 * This is the case for a storage that keeps its values in database rows (or derives them from
	 * rows that store the values of another attribute), so that the changed rows of a transaction
	 * lead to the objects whose value has changed. Values that are computed, transient, or kept
	 * outside the database cannot be observed this way.
	 * </p>
	 */
	default boolean canDetectValueChanges() {
		return false;
	}

	/**
	 * Whether the given attribute can be empty, so that "no value" is distinguishable from each
	 * value.
	 *
	 * <p>
	 * This is not the case for a single-valued attribute whose {@link StorageMapping} reads an empty
	 * value back as some other value, see {@link StorageMapping#canHoldNoValue()}.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute with this storage.
	 */
	default boolean canHoldNoValue(TLStructuredTypePart attribute) {
		if (attribute.isMultiple()) {
			return true;
		}
		StorageMapping<?> mapping = getValueMapping(attribute);
		return mapping == null || mapping.canHoldNoValue();
	}

	/**
	 * The {@link StorageMapping} converting the values of the given attribute, for an attribute with
	 * multiple values each of its elements.
	 *
	 * <p>
	 * This is the mapping of the {@link TLPrimitive} type of the attribute, unless the storage
	 * defines one of its own.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute with this storage.
	 * @return <code>null</code>, if the values are not converted.
	 */
	default StorageMapping<?> getValueMapping(TLStructuredTypePart attribute) {
		return attribute.getType() instanceof TLPrimitive primitive ? primitive.getStorageMapping() : null;
	}

	/**
	 * Retrieves the actual value for the given attribute of the given object.
	 * 
	 * @param object
	 *        The object to take the value from.
	 * @param attribute
	 *        The attribute to access.
	 * @return the values. May be empty but not <code>null</code>.
	 */
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute);

	/**
	 * Replace the current value of the given attribute with the given new value.
	 * 
	 * @param object
	 *        The object to modify.
	 * @param attribute
	 *        The attribute to access.
	 * @param newValue
	 *        The new value to set, may be <code>null</code> to clear the current value.
	 * @throws NoSuchAttributeException
	 *         if this is not an attribute of aMetaAttributed
	 * @throws IllegalArgumentException
	 *         if some of the values do not match constraints
	 */
	public void setAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newValue)
			throws NoSuchAttributeException, IllegalArgumentException;

	/**
	 * Adds a value to the a collection of values.
	 * 
	 * <p>
	 * Must only be called for an attribute that supports multiple values.
	 * </p>
	 * 
	 * @param object
	 *        The object to modify.
	 * @param attribute
	 *        The attribute to access.
	 * @param newEntry
	 *        The new entry to add to the current values of the given attribute.
	 * @throws NoSuchAttributeException
	 *         if this is not an attribute of aMetaAttributed
	 * @throws IllegalArgumentException
	 *         if the argument does not match constraints
	 */
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newEntry)
			throws NoSuchAttributeException, IllegalArgumentException;

	/**
	 * Remove a value from the collection of values for a given attribute.
	 * 
	 * <p>
	 * Must only be called for an attribute that supports multiple values.
	 * </p>
	 * 
	 * @param object
	 *        The object to modify.
	 * @param attribute
	 *        The attribute to access.
	 * @param oldEntry
	 *        The entry to remove from the collection of values for the given attribute.
	 * @throws NoSuchAttributeException
	 *         if this is not an attribute of aMetaAttributed
	 */
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object oldEntry)
			throws NoSuchAttributeException;

	/**
	 * Whether the values of the given attribute contain the given entry.
	 *
	 * <p>
	 * The default implementation reads the {@link #getAttributeValue(TLObject, TLStructuredTypePart)
	 * value} of the attribute (see {@link TLModelUtil#containsValue(Object, Object)}). A storage
	 * that can look up a single entry without reading the whole value overrides it.
	 * </p>
	 *
	 * @param object
	 *        The object to look up the entry in.
	 * @param attribute
	 *        The attribute to access.
	 * @param entry
	 *        The entry to look up.
	 *
	 * @see TLObject#tContains(TLStructuredTypePart, Object)
	 */
	default boolean containsAttributeValue(TLObject object, TLStructuredTypePart attribute, Object entry) {
		return TLModelUtil.containsValue(getAttributeValue(object, attribute), entry);
	}

	/**
	 * Retrieves constraints for the given attribute.
	 * 
	 * @param attribute
	 *        The attribute to create checks for.
	 * @param checks
	 *        List to which the implementation can add checks to.
	 */
	void addConstraints(TLStructuredTypePart attribute, List<InstanceCheck> checks);

	/**
	 * The value for this attribute in the given (transient) form object.
	 */
	Object getFormValue(TLFormObjectBase formObject, TLStructuredTypePart part);

}
