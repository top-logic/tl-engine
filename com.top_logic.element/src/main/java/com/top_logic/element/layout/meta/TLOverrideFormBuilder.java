/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;


import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLProperty;

/**
 * Editor for overriding {@link TLProperty}s.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLOverrideFormBuilder extends TLStructuredTypePartFormBuilder {

	/**
	 * Creates a {@link TLOverrideFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLOverrideFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		return TLProperty.class;
	}

	@Override
	protected Class<? extends TLOverrideEditModel> getFormType(Object contextModel) {
		return TLOverrideEditModel.class;
	}

}
