/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Form model for editing a backwards {@link TLReference}.
 * 
 * @see TLStructuredTypePartEditModel
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
@Label("Edit model")
public interface TLBackReferenceEditModel extends TLReferenceEditModel {

	/**
	 * Configuration of the {@link TLStructuredTypePart} to edit.
	 */
	@Override
	@ItemDefault(TLBackReferenceModel.class)
	@DynamicMode(fun = GroupActiveIf.class, args = @Ref(CREATING))
	@Inline
	TLStructuredTypePartModel getPartModel();

}
