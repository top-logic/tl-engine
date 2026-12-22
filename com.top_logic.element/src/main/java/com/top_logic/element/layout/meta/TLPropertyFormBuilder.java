/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLProperty;

/**
 * Editor for {@link TLProperty}s.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class TLPropertyFormBuilder extends TLStructuredTypePartFormBuilder {

	/**
	 * Creates a {@link TLPropertyFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public TLPropertyFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		return TLProperty.class;
	}

	@Override
	protected Class<? extends TLPropertyEditModel> getFormType(Object contextModel) {
		return TLPropertyEditModel.class;
	}

	/**
	 * Initialisation of the {@link TLPropertyModel} with the help of the given {@link TLProperty}.
	 */
	public static void initWithProperty(TLStructuredTypePartEditModel formModel, TLProperty property) {
		TLStructuredTypePartModel partModel = TypedConfiguration.newConfigItem(TLPropertyModel.class);
		initWithPart(formModel, partModel, property);
	}

}
