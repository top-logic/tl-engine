/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.basic.config.annotation.DerivedRef;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.Step;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.TypeRef;

/**
 * Model of the {@link TLStructuredTypePart} editor.
 */
@Label("Edit model")
public interface TLStructuredTypePartEditModel extends TypeRef, FullQualifiedName {
	
	/**
	 * @see #getPartModel()
	 */
	String PART_MODEL = "part-model";

	/**
	 * @see #isCreating()
	 */
	String CREATING = "creating";

	/**
	 * @see #getContextType()
	 */
	String CONTEXT_TYPE = "context-type";

	/**
	 * Whether a new attribute is created (not a previously existing one is edited).
	 */
	@Name(CREATING)
	@Hidden
	boolean isCreating();

	/**
	 * @see #isCreating()
	 */
	void setCreating(boolean value);

	/**
	 * The type in which the attribute is defined.
	 */
	@InstanceFormat
	@Hidden
	@Name(CONTEXT_TYPE)
	TLStructuredType getContextType();

	/**
	 * @see #getContextType()
	 */
	void setContextType(TLStructuredType tlStructuredType);

	/**
	 * Configuration of the {@link TLStructuredTypePart} to edit.
	 */
	@Name(PART_MODEL)
	@DynamicMode(fun = GroupActiveIf.class, args = @Ref(CREATING))
	@Inline
	TLStructuredTypePartModel getPartModel();

	/**
	 * @see #getPartModel()
	 */
	void setPartModel(TLStructuredTypePartModel partModel);

	@Override
	@Hidden
	@DerivedRef(steps = { @Step(PART_MODEL), @Step(value = TYPE_SPEC, type = TLStructuredTypePartModel.class) })
	String getTypeSpec();

	@Override
	@Hidden
	@DerivedRef(steps = { @Step(PART_MODEL), @Step(value = FULL_QUALIFIED_NAME, type = TLStructuredTypePartModel.class) })
	String getFullQualifiedName();

}
