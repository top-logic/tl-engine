/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeUpdate.DefaultStorageAlgorithm;
import com.top_logic.element.meta.AttributeUpdate.StoreAlgorithm;
import com.top_logic.element.meta.AttributeUpdate.UpdateCheck;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.kbbased.filtergen.AttributedValueFilter;
import com.top_logic.element.meta.kbbased.filtergen.Generator;
import com.top_logic.model.form.EditContextBase;

/**
 * Description of an atomic model edit operation such as editing a single attribute of some object.
 * 
 * <p>
 * A form presented to the user is composed of multiple edit contexts each of them representing a
 * single input field.
 * </p>
 * 
 * <p>
 * The value to edit is taken from {@link #getCorrectValues()}. Input is not written to the edited
 * object immediately: when the user saves the form, it is checked by the {@link UpdateCheck} of the
 * {@link AttributeUpdate}, and handed to the {@link StoreAlgorithm} of the edit context, which by
 * default calls {@link StorageImplementation#update(AttributeUpdate)} on the storage implementation
 * of the attribute.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface EditContext extends EditContextBase {

	/**
	 * Property holding the {@link EditContext} of a value that is edited in a form of its own, see
	 * {@link #editContext(TypedAnnotatable)}.
	 */
	Property<EditContext> EDIT_CONTEXT = TypedAnnotatable.property(EditContext.class, "editContext");

	/**
	 * The {@link EditContext} of the value a form is built for, e.g. a configuration that is the
	 * value of an attribute.
	 * 
	 * @param options
	 *        The settings of the form, e.g. the options passed to an option function of a
	 *        declarative form.
	 * @return The context, <code>null</code> if the form is not built for an attribute value.
	 */
	static EditContext editContext(TypedAnnotatable options) {
		return options.get(EDIT_CONTEXT);
	}

	/**
	 * The {@link TLFormObject} this {@link EditContext} stores an attribute value for.
	 */
	TLFormObject getOverlay();

	/**
	 * Option provider relevant for the current context.
	 */
	Generator getOptions();

	/**
	 * Sets the algorithm that persists the edited value.
	 * 
	 * @see DefaultStorageAlgorithm
	 */
	@FrameworkInternal
	void setStoreAlgorithm(StoreAlgorithm storeAlgorithm);

	/**
	 * {@link AttributedValueFilter} relevant for the current context.
	 */
	@FrameworkInternal
	@Deprecated
	default AttributedValueFilter getFilter() {
		return null;
	}

}
