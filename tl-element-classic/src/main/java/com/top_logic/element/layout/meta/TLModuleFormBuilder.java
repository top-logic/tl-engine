/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.config.TLModuleAnnotation;
import com.top_logic.model.util.TLModelNamingConvention;

/**
 * {@link DeclarativeFormBuilder} for a {@link TLModule}.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLModuleFormBuilder extends DeclarativeFormBuilder<TLModule, TLModuleEditModel> {

	/**
	 * Creates a {@link TLModuleFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLModuleFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModule> getModelType() {
		return TLModule.class;
	}

	@Override
	protected Class<? extends TLModuleEditModel> getFormType(Object contextModel) {
		return TLModuleEditModel.class;
	}

	@Override
	protected void initFormModel(TLModuleEditModel formModel, Object contextModel) {
		super.initFormModel(formModel, contextModel);
		formModel.setCreate(getConfig().isCreate());
	}

	@Override
	protected void fillFormModel(TLModuleEditModel formModel, TLModule businessModel) {
		formModel.setName(businessModel.getName());

		ResKey key = TLModelNamingConvention.getModuleLabelKey(businessModel);
		formModel.setLabel(key);
		formModel.setDescription(new DefaultHtmlResKey(key.tooltip()));
		formModel.setCreate(getConfig().isCreate());

		for (TLAnnotation annotation : businessModel.getAnnotations()) {
			TLModuleAnnotation moduleAnnotation = (TLModuleAnnotation) annotation;
			TLModuleAnnotation copy = TypedConfiguration.copy(moduleAnnotation);
			formModel.getAnnotations().add(copy);
		}
	}

}
