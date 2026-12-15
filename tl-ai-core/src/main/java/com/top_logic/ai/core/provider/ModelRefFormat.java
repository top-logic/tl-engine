/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;

/**
 * Configuration format of a {@link ModelRef}: {@code provider/model} or only {@code model}.
 *
 * <p>
 * An empty value is no reference.
 * </p>
 */
public class ModelRefFormat extends AbstractConfigurationValueProvider<ModelRef> {

	/** The {@link ModelRefFormat} instance. */
	public static final ModelRefFormat INSTANCE = new ModelRefFormat();

	private ModelRefFormat() {
		super(ModelRef.class);
	}

	@Override
	protected ModelRef getValueNonEmpty(String propertyName, CharSequence propertyValue) {
		return ModelRef.parse(propertyValue.toString());
	}

	@Override
	protected String getSpecificationNonNull(ModelRef configValue) {
		return configValue.toString();
	}

}
