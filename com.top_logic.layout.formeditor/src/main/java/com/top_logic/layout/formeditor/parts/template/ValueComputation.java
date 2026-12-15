/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts.template;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.form.implementation.FormEditorContext;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * {@link VariableDefinition} that computes the variable's value through a <i>TL-Script</i>
 * function.
 */
public class ValueComputation extends AbstractVariableDefinition<ValueComputation.Config> {

	/**
	 * Definition of a local template variable.
	 */
	@DisplayOrder({
		Config.NAME,
		Config.FUNCTION,
	})
	@TagName("value-computation")
	public interface Config extends VariableDefinition.Config<ValueComputation> {
		/**
		 * @see #getFunction()
		 */
		String FUNCTION = "function";

		/**
		 * Function computing the value of the variable from the currently rendered object.
		 * 
		 * <p>
		 * The value computed can be accessed from the template through the variable with the
		 * given {@link #getName()}.
		 * </p>
		 */
		@Name(FUNCTION)
		@Mandatory
		PolymorphicConfiguration<? extends ValueFunction> getFunction();

		/**
		 * Computation of the value of a template variable.
		 */
		interface ValueFunction {

			/**
			 * The value of the template variable.
			 *
			 * @param model
			 *        The currently rendered object.
			 * @return The value that is rendered when expanding the template variable.
			 */
			Object compute(Object model);

		}
	}

	private final Config.ValueFunction _function;

	/**
	 * Creates a {@link ValueComputation} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ValueComputation(InstantiationContext context, Config config) {
		super(context, config);

		_function = context.getInstance(config.getFunction());
	}

	/**
	 * Computes the variable's value.
	 *
	 * <p>
	 * If the function reads a value the user must not read ({@link ReadDenied}), the value is the
	 * {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	@Override
	public Object eval(LayoutComponent component, FormEditorContext editorContext, Object model) {
		return ReadDenied.orElseGet(() -> _function.compute(model), MaskedValues::placeholder);
	}
}
