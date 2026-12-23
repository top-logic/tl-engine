/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.List;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.annotation.RegexpConstraint;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.CollapseEntries;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay.ItemDisplayType;
import com.top_logic.layout.form.values.edit.annotation.ItemDisplay;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.annotation.TitleProperty;
import com.top_logic.layout.form.values.edit.mode.ActiveIf;
import com.top_logic.layout.form.values.edit.mode.HideImmutableIf;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;
import com.top_logic.model.config.EnumConfig.ClassifierConfig;
import com.top_logic.model.config.EnumConfig;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.PartNameConstraints;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Model of the displayed enumeration.
 */
@DisplayOrder({
	TLEnumerationEditModel.MODULE,
	TLEnumerationEditModel.NAME,
	TLEnumerationEditModel.FULL_QUALIFIED_NAME,
	TLEnumerationEditModel.LABEL,
	TLEnumerationEditModel.DESCRIPTION,
	TLEnumerationEditModel.I18N_CLASSIFIERS_CONFIG,
	TLEnumerationEditModel.ANNOTATIONS
})
@Label("Edit model")
public interface TLEnumerationEditModel extends EnumConfig, Internationalized, FullQualifiedName, ValueTypeModel {

	/**
	 * Name for {@link #getI18NClassifiersConfig()}.
	 */
	public static final String I18N_CLASSIFIERS_CONFIG = "i18nClassifiersConfig";

	/**
	 * @see #getModule()
	 */
	String MODULE = "module";

	/**
	 * @see #isCreate()
	 */
	String CREATE = "create";

	/**
	 * Whether this editor is in create mode.
	 */
	@Name(CREATE)
	boolean isCreate();

	/**
	 * @see #isCreate()
	 */
	void setCreate(boolean value);

	@Override
	@Hidden
	List<ClassifierConfig> getClassifiers();

	/**
	 * Internationalized {@link ClassifierConfig}.
	 */
	@Name(I18N_CLASSIFIERS_CONFIG)
	@TitleProperty(name = TLClassifierModel.NAME)
	@CollapseEntries
	List<TLClassifierModel> getI18NClassifiersConfig();

	/**
	 * The owning module.
	 */
	@Name(MODULE)
	@InstanceFormat
	@ItemDisplay(ItemDisplayType.VALUE)
	@Options(fun = TLModelPartRef.AllModules.class)
	@OptionLabels(MetaResourceProvider.class)
	@Mandatory
	TLModule getModule();

	/**
	 * @see #getModule()
	 */
	void setModule(TLModule value);

	@Override
	@DynamicMode(fun = HideImmutableIf.class, args = @Ref(CREATE))
	String getFullQualifiedName();

	/**
	 * The edited type itself, resolved from its {@link #getFullQualifiedName() qualified name}.
	 */
	@Override
	@Name(RESOLVED_TYPE)
	@InstanceFormat
	@Hidden
	@Derived(fun = ResolveQualifiedType.class, args = @Ref(FULL_QUALIFIED_NAME))
	TLType getResolvedType();

	@DynamicMode(fun = ActiveIf.class, args = @Ref({ CREATE }))
	@RegexpConstraint(value = PartNameConstraints.RECOMMENDED_TYPE_NAME_PATTERN, errorKey = PartNameConstraints.RecommendedTypeNameKey.class, asWarning = true)
	@Constraint(value = TLStructuredTypeEditModel.TypeNotExistsConstraint.class, args = { @Ref(MODULE),
		@Ref(CREATE) })
	@Override
	String getName();
}
