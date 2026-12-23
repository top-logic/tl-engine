/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.admin.component;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;

/**
 * Builds a form for the configuration of the given TL service.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLServiceConfigEditorFormBuilder
		extends
		DeclarativeFormBuilder<BasicRuntimeModule<?>, ServiceEditModel> {

	/**
	 * Creates a {@link TLServiceConfigEditorFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLServiceConfigEditorFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends ServiceEditModel> getFormType(Object contextModel) {
		return ServiceEditModel.class;
	}

	@Override
	protected void fillFormModel(ServiceEditModel formModel, BasicRuntimeModule<?> serviceModule) {
		formModel.setServiceConfiguration(TLServiceUtils.getServiceConfiguration(serviceModule));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	protected Class<? extends BasicRuntimeModule<?>> getModelType() {
		return (Class) BasicRuntimeModule.class;
	}

}
