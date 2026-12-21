/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.field.FieldSpec;

/**
 * A control whose display depends on the object the value of its field belongs to, not only on
 * the value: HTML computed by the value for that object, for instance.
 *
 * <p>
 * The control learns the object it is created for from the {@link FieldSpec#getOwner() owner of
 * its field}. A field that keeps its control tells the control through
 * {@link #ownerChanged(Object)} whenever what the control displays may depend on another state of
 * that object: after the field was bound to another object, and after the object changed in a way
 * the value of the field does not show - a stored change of another of its attributes, for
 * instance. The value itself announces its own changes through the field model.
 * </p>
 *
 * <p>
 * A control composed of other controls forwards the call to those of them that display the value,
 * see {@link #notifyOwner(ReactControl, Object)}.
 * </p>
 */
public interface OwnerDependentDisplay {

	/**
	 * Displays the value of the field for the given object.
	 *
	 * <p>
	 * Called with the object the field is bound to now, also when it is the same object as before
	 * that has changed. The call neither reveals nor changes the validation state of the field.
	 * </p>
	 *
	 * @param owner
	 *        The object the value of the field belongs to, {@code null} for none.
	 */
	void ownerChanged(Object owner);

	/**
	 * Tells the given control the object the value of its field belongs to, if its display
	 * depends on it.
	 *
	 * @param control
	 *        The control displaying the value, {@code null} for none.
	 * @param owner
	 *        The object the value belongs to, see {@link #ownerChanged(Object)}.
	 */
	static void notifyOwner(ReactControl control, Object owner) {
		if (control instanceof OwnerDependentDisplay display) {
			display.ownerChanged(owner);
		}
	}

}
