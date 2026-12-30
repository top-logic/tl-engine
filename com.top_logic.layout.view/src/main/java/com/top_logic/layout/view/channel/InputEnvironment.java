/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.script.EnvironmentBinding;
import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * The environment of a function of an element or channel: the {@link InputValues values} of the
 * {@link Inputs inputs} of its configuration.
 *
 * <p>
 * A TL-Script implementing such a function sees, in this order:
 * </p>
 *
 * <ol>
 * <li>the {@link Inputs#getInputs() inputs} (or the {@link SingleInput#getInput() single input}) of
 * the configuration holding the function, each named after its channel or by its
 * {@value CommaSeparatedInputRefs#AS} name. A configuration without inputs of its own, a part of an
 * element, sees the inputs of the element containing it, see
 * {@link InputScript#inputs(ConfigurationItem, PropertyDescriptor)} and {@link InputsOf},</li>
 * <li>the {@link WithParameters#getParameters() parameters} of the configuration holding the
 * function, if it has some,</li>
 * <li>the values the element supplies on each call, the other arguments of the function. Each is
 * named like its parameter, or as the {@link Supplies} annotations of the property declare, which
 * name the arguments in their order.</li>
 * </ol>
 *
 * <p>
 * The script uses the variables as <code>$name</code> without declaring them. An input named like a
 * supplied value, or two supplied values of the same name, are a configuration error: the script
 * could not tell them apart. The input is then renamed with {@value CommaSeparatedInputRefs#AS},
 * the supplied value with the property {@link Supplies#renamedBy()} of its supplier.
 * </p>
 *
 * @see ScriptEnvironment
 */
public class InputEnvironment implements EnvironmentBinding {

	@Override
	public List<String> environmentNames(ConfigurationItem holder, PropertyDescriptor property) {
		List<String> result = InputRef.names(InputScript.inputs(holder, property));
		result.addAll(InputScript.parameters(holder));
		return result;
	}

	@Override
	public List<String> parameterNames(ConfigurationItem holder, PropertyDescriptor property,
			List<String> declaredNames) {
		if (InputScript.supplies(property).isEmpty()) {
			InputScript.checkInputNames(InputScript.inputs(holder, property), declaredNames);
			InputScript.checkParameterNames(holder, property, declaredNames);
			return declaredNames;
		}
		List<String> result = InputScript.suppliedNames(holder, property, declaredNames);
		InputScript.checkNames(holder, property);
		InputScript.checkParameterNames(holder, property, result);
		return result;
	}

	@Override
	public ResKey undefinedVariableHint() {
		return I18NConstants.HINT_DECLARE_INPUT;
	}

	@Override
	public Object value(Object environment, String name) {
		return ((InputValues) environment).get(name);
	}

}
