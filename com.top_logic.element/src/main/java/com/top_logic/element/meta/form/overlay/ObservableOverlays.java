/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.overlay;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.OverlayLookup;

/**
 * {@link OverlayLookup} that reports changes of the values a user enters in the form.
 */
public interface ObservableOverlays extends OverlayLookup {

	/**
	 * Calls the given listener, whenever the user changes the displayed value of the given attribute
	 * of the given object.
	 *
	 * @param object
	 *        The object whose attribute is observed. An overlay of this lookup, or the persistent
	 *        object being edited.
	 * @param attribute
	 *        The observed attribute. It may be displayed later than the listener is added.
	 * @param listener
	 *        Called after the change.
	 * @return Allows to remove the listener again.
	 */
	Handle addChangeListener(TLObject object, TLStructuredTypePart attribute, Runnable listener);

	/**
	 * Handle that allows to release a registration done before.
	 * 
	 * @see ObservableOverlays#addChangeListener(TLObject, TLStructuredTypePart, Runnable)
	 */
	interface Handle {
		/**
		 * Releases the former registration.
		 */
		void release();
	}

}
