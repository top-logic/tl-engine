/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.validation;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * What displays attributes of the objects a {@link FormValidationModel} checks, telling where the
 * user can enter a value.
 *
 * @see FormValidationModel#addInputs(AttributeInputs)
 */
public interface AttributeInputs {

	/**
	 * How an attribute of an object is displayed.
	 *
	 * <p>
	 * The constants are ordered: of several displays of the same attribute, the last one counts.
	 * </p>
	 */
	enum Display {

		/** The attribute is not displayed. */
		NONE,

		/** The value is displayed, but cannot be changed. */
		READ_ONLY,

		/** The user can enter a value. */
		EDITABLE;

		/**
		 * How an attribute is displayed that has this and the given display.
		 */
		public Display and(Display other) {
			return other.compareTo(this) > 0 ? other : this;
		}
	}

	/**
	 * How the given attribute of the given object is displayed here.
	 *
	 * @param object
	 *        The object as it is edited: its overlay.
	 * @param part
	 *        The attribute of the type of the object, or one it overrides.
	 */
	Display display(TLObject object, TLStructuredTypePart part);

	/**
	 * How the given attribute is displayed by the given displays together.
	 */
	static Display display(Iterable<? extends AttributeInputs> all, TLObject object, TLStructuredTypePart part) {
		Display result = Display.NONE;
		for (AttributeInputs inputs : all) {
			result = result.and(inputs.display(object, part));
			if (result == Display.EDITABLE) {
				break;
			}
		}
		return result;
	}

}
