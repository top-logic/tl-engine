/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DerivedRef;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.editor.config.ButtonTemplateParameters;
import com.top_logic.layout.editor.config.TypeTemplateParameters;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType;
import com.top_logic.layout.form.values.edit.mode.HideActiveIf;
import com.top_logic.model.TLObject;
import com.top_logic.model.form.definition.FormContextDefinition;
import com.top_logic.model.form.definition.FormDefinition;
import com.top_logic.model.form.definition.FormElement;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandler.ConfigBase;

/**
 * {@link FormElement} to display a form for each of a list of foreign objects.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@DisplayOrder({
	ForeignObjects.TYPE,
	ForeignObjects.ITEMS,
	ForeignObjects.LABEL,
	ForeignObjects.READ_ONLY,
	ForeignObjects.NO_SEPARATE_GROUP,
	ForeignObjects.LAYOUT,
	ForeignObjects.BUTTONS,
})
@TagName("foreign-objects")
public interface ForeignObjects
		extends FormElement<ForeignObjectsTemplateProvider>, TypeTemplateParameters, ButtonTemplateParameters,
		FormContextDefinition {

	/** Configuration name for {@link #getItems()}. */
	String ITEMS = "items";

	/** Configuration name for {@link #getLayout()}. */
	String LAYOUT = "layout";

	/** Configuration name for {@link #getLabel()}. */
	String LABEL = "label";

	/** Configuration name for {@link #getReadOnly()}. */
	String READ_ONLY = "read-only";

	/** Configuration name for {@link #isNoSeparateGroup()}. */
	String NO_SEPARATE_GROUP = "no-separate-group";

	/**
	 * The items to display forms for.
	 */
	@Name(ITEMS)
	@Mandatory
	PolymorphicConfiguration<? extends ItemsProvider> getItems();

	/**
	 * The label of the form group of an item.
	 *
	 * <p>
	 * When nothing is configured, the group is labeled with the label of its item.
	 * </p>
	 */
	@Name(LABEL)
	@DynamicMode(fun = HideActiveIf.class, args = @Ref(NO_SEPARATE_GROUP))
	PolymorphicConfiguration<? extends LabelProvider> getLabel();

	/**
	 * Definition of the layout that is used to display the single objects.
	 */
	@Name(LAYOUT)
	@ItemDisplay(ItemDisplayType.VALUE)
	FormDefinition getLayout();

	@Override
	@DerivedRef(TYPE)
	TLModelPartRef getFormContextType();

	/**
	 * Whether the form elements of an item are displayed read-only instead of editable.
	 *
	 * <p>
	 * When nothing is configured, no attribute is explicitly set to read-only.
	 * </p>
	 */
	@Name(READ_ONLY)
	@Label("Display item attributes read-only")
	PolymorphicConfiguration<? extends ReadOnlyCondition> getReadOnly();

	/**
	 * Commands that can be executed on the individual objects.
	 * 
	 * @see com.top_logic.layout.editor.config.ButtonTemplateParameters#getButtons()
	 */
	@Override
	List<ConfigBase<? extends CommandHandler>> getButtons();

	/**
	 * Defines that no separate groups should be displayed for the individual objects. In this case
	 * the elements are displayed inline in the outer form.
	 */
	@Name(NO_SEPARATE_GROUP)
	boolean isNoSeparateGroup();

	/**
	 * Computation of the items a {@link ForeignObjects} element displays forms for.
	 */
	interface ItemsProvider {

		/**
		 * The items to display a form for each.
		 *
		 * @param model
		 *        The object the form containing the {@link ForeignObjects} element is displayed
		 *        for.
		 * @return The items to display forms for, in the order of their forms. An empty
		 *         collection, if there is nothing to display.
		 */
		Collection<? extends TLObject> getItems(TLObject model);

	}

	/**
	 * Decision whether the form of an item of a {@link ForeignObjects} element is displayed
	 * read-only.
	 */
	interface ReadOnlyCondition {

		/**
		 * Whether the form elements of the given item are displayed read-only instead of
		 * editable.
		 *
		 * @param item
		 *        The item whose form is displayed.
		 * @param model
		 *        The object the form containing the {@link ForeignObjects} element is displayed
		 *        for.
		 * @return <code>true</code> to display all attributes of the item read-only,
		 *         <code>false</code> to display them as defined by the form of the item.
		 */
		boolean isReadOnly(TLObject item, TLObject model);

	}

}
