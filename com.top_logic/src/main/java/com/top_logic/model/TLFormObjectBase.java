/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model;

/**
 * Transient {@link TLObject} that represents an object being edited or created in a form.
 */
public interface TLFormObjectBase extends TLObject {

	/**
	 * Whether this is a create overlay for a new object.
	 */
	boolean isCreate();

	/**
	 * The underlying base object, if this is an edit overlay. <code>null</code> if this is
	 * {@link #isCreate() create} overlay.
	 * 
	 * @see #isCreate()
	 */
	TLObject getEditedObject();

	/**
	 * The name of the created object, if this is a {@link #isCreate() create overlay}.
	 * 
	 * <p>
	 * Legal values are <code>null</code> for the default/initial object creation, or any other
	 * string except the string value <code>"null"</code>.
	 * </p>
	 * 
	 * @see #isCreate()
	 */
	String getDomain();

	/**
	 * The value entered in the form field displayed for the given attribute.
	 *
	 * @param attribute
	 *        The attribute to access.
	 * @return The value directly displayed in the form for the given attribute. Note: In case of
	 *         attributes with fallback values, this may differ from the logical value of the given
	 *         attribute.
	 */
	Object getFieldValue(TLStructuredTypePart attribute);

	/**
	 * The value of the given attribute before the user started editing this object.
	 *
	 * @param attribute
	 *        The attribute to access.
	 * @return The value of the given attribute before editing has started.
	 */
	Object getBaseValue(TLStructuredTypePart attribute);

	/**
	 * Computes the value to use, if the form has no field for the given
	 * {@link TLStructuredTypePart} of this {@link TLObject}.
	 */
	Object defaultValue(TLStructuredTypePart part);

	/**
	 * The object a {@link TLFormObjectBase form object} editing an object stands for, the given
	 * object otherwise.
	 *
	 * <p>
	 * An edit overlay (one that is not {@link #isCreate() create}) is replaced by its
	 * {@link #getEditedObject() edited object}, repeatedly for nested overlays. A create overlay is
	 * returned as it is.
	 * </p>
	 *
	 * @param object
	 *        The object to unwrap, may be <code>null</code>.
	 * @return The edited object of the given edit overlay, the given object otherwise.
	 */
	static TLObject editedObject(TLObject object) {
		TLObject result = object;
		while (result instanceof TLFormObjectBase form && !form.isCreate() && form.getEditedObject() != null) {
			result = form.getEditedObject();
		}
		return result;
	}

	/**
	 * Whether the given overlay edits the given object, directly or through further overlays.
	 *
	 * <p>
	 * The objects are compared by identity: an overlay may be equal to the object it edits.
	 * </p>
	 *
	 * @param overlay
	 *        The overlay, may be <code>null</code>.
	 * @param object
	 *        The object, possibly an overlay itself.
	 * @return <code>false</code> for the object itself.
	 */
	static boolean isOverlayOf(TLObject overlay, TLObject object) {
		TLObject current = overlay;
		while (current instanceof TLFormObjectBase form && !form.isCreate() && form.getEditedObject() != null) {
			current = form.getEditedObject();
			if (current == object) {
				return true;
			}
		}
		return false;
	}

}
