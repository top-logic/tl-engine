/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.constraint.annotation.RegexpConstraint;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.mode.ActiveIf;
import com.top_logic.layout.form.values.edit.mode.HideImmutableIf;
import com.top_logic.model.config.EnumConfig.ClassifierConfig;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.PartNameConstraints;

/**
 * Model of the displayed classifier.
 */
@DisplayOrder({
	TLEnumerationEditModel.NAME,
	TLClassifierModel.FULL_QUALIFIED_NAME,
	ClassifierConfig.DEFAULT,
	TLEnumerationEditModel.LABEL,
	TLEnumerationEditModel.DESCRIPTION,
	TLEnumerationEditModel.ANNOTATIONS
})
@Label("Classifier")
public interface TLClassifierModel extends ClassifierConfig, ConfigPart, Internationalized, FullQualifiedName {

	/** Configuration name for the value of {@link #isCreate()} */
	String CREATE = "create";

	@Override
	@DynamicMode(fun = HideImmutableIf.class, args = @Ref({ CREATE }))
	String getFullQualifiedName();

	@Override
	@DynamicMode(fun = ActiveIf.class, args = @Ref({ CREATE }))
	@RegexpConstraint(value = PartNameConstraints.RECOMMENDED_CLASSIFIER_NAME_PATTERN, errorKey = PartNameConstraints.RecommendedClassifierNameKey.class, asWarning = true)
	String getName();

	/**
	 * Whether the {@link TLClassifierModel} is currently created.
	 */
	@Hidden
	@Name(CREATE)
	@BooleanDefault(true)
	boolean isCreate();

	/**
	 * Setter for {@link #isCreate()}.
	 */
	void setCreate(boolean b);

}
