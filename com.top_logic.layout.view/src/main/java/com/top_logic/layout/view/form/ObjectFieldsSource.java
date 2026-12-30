/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.form.definition.FormVisibility;

/**
 * Where an {@link ObjectFieldsControl} takes the object from whose fields it displays.
 *
 * <p>
 * The source tells the object, how it is displayed, and which type is to be observed for changes of
 * it. It calls {@link ObjectFieldsControl#onSourceChanged()} when one of them may have changed for a
 * reason the control does not know. A source belongs to a single control.
 * </p>
 *
 * @see ReferencedObjectSource
 * @see ComputedObjectSource
 */
public abstract class ObjectFieldsSource {

	/**
	 * The object whose fields are displayed.
	 *
	 * @param object
	 *        The object, {@code null} for none.
	 * @param mode
	 *        {@link FormVisibility#HIDDEN} to display nothing, {@link FormVisibility#READ_ONLY} to
	 *        display the object without editing it, or {@link FormVisibility#EDITABLE}.
	 * @param observedType
	 *        The type whose objects are observed to notice changes of the displayed object,
	 *        {@code null} to observe nothing.
	 */
	record Target(TLObject object, FormVisibility mode, TLStructuredType observedType) {

		/** Nothing to display. */
		static final Target NONE = new Target(null, FormVisibility.HIDDEN, null);
	}

	/**
	 * Connects this source to the control it belongs to, before anything else is asked.
	 */
	abstract void connect(ObjectFieldsControl control);

	/**
	 * Determines the object to display and its mode.
	 *
	 * @param owner
	 *        The current object of the form model containing the control, {@code null} for none.
	 * @param editMode
	 *        Whether the owner is edited.
	 */
	abstract Target resolve(TLObject owner, boolean editMode);

	/**
	 * The object to display according to what was {@link #resolve(TLObject, boolean) resolved} last,
	 * whether it is hidden or not.
	 *
	 * @param owner
	 *        The current object of the form model containing the control, {@code null} for none.
	 */
	abstract TLObject object(TLObject owner);

	/**
	 * Ends all observations.
	 */
	abstract void disconnect();

	/**
	 * The given object, {@code null} for one that does not exist any longer.
	 */
	static TLObject existing(TLObject object) {
		return object != null && object.tValid() ? object : null;
	}

}
