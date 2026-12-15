/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DerivedRef;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.editor.config.TypeTemplateParameters;
import com.top_logic.model.form.definition.AttributeDefinition;
import com.top_logic.model.form.definition.FormElement;
import com.top_logic.model.form.definition.VisibilityConfig;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelPartRef;

/**
 * {@link AttributeDefinition} for an attribute of an given
 * {@link ForeignAttributeDefinition#getItem()}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@TagName("attribute-reference")
@DisplayOrder({
	ForeignAttributeDefinition.TYPE,
	ForeignAttributeDefinition.NAME_ATTRIBUTE,
	ForeignAttributeDefinition.ITEM,
	ForeignAttributeDefinition.VISIBILITY,
})
public interface ForeignAttributeDefinition extends FormElement<ForeignAttributeTemplateProvider>,
		AttributeDefinition, VisibilityConfig, TypeTemplateParameters {

	/**
	 * Configuration option of {@link #getItem()}.
	 */
	String ITEM = "item";

	/**
	 * The object of the configured {@link #getType() type} whose attribute is displayed.
	 */
	@Name(ITEM)
	@Mandatory
	PolymorphicConfiguration<? extends ItemProvider> getItem();

	@DerivedRef(TYPE)
	@Override
	TLModelPartRef getOwner();

	/**
	 * Computation of the object whose attribute a {@link ForeignAttributeDefinition} displays.
	 */
	interface ItemProvider {

		/**
		 * The object whose attribute is displayed.
		 *
		 * @param model
		 *        The object the form containing the attribute is displayed for.
		 * @return The object of the configured {@link ForeignAttributeDefinition#getType() type}
		 *         whose attribute is displayed, or <code>null</code>, if there is none. Without
		 *         an object, the attribute is not editable.
		 */
		TLObject getItem(TLObject model);

	}

}
