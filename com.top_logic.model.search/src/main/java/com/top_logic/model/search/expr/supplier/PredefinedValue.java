/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.supplier;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.model.TLType;
import com.top_logic.model.search.ModelBasedSearch;

/**
 * A value offered to the user in a model-based search, e.g. the current day.
 *
 * <p>
 * The label displayed to the user is the resource of the implementation class.
 * </p>
 *
 * @see ModelBasedSearch.Config#getPredefinedParameters()
 */
public abstract class PredefinedValue extends AbstractConfiguredInstance<PredefinedValue.Config> {

	/** Configuration of a {@link PredefinedValue}. */
	public interface Config extends PolymorphicConfiguration<PredefinedValue>, NamedConfigMandatory {
		// Nothing needed but the type itself.
	}

	/** Creates a {@link PredefinedValue}. */
	public PredefinedValue(InstantiationContext context, Config config) {
		super(context, config);
	}

	/** The represented value. */
	public abstract Object getValue();

	/** The {@link TLType} of the {@link #getValue()}. */
	public abstract TLType getType();

	/** Whether the {@link #getValue()} is a single value or a collection of values. */
	public abstract boolean isMultiple();

}
