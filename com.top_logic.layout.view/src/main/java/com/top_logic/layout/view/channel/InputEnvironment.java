/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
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
		return InputRef.names(InputScript.inputs(holder, property));
	}

	@Override
	public List<String> parameterNames(ConfigurationItem holder, PropertyDescriptor property,
			List<String> declaredNames) {
		List<Supplies> supplies = InputScript.supplies(property);
		if (supplies.isEmpty()) {
			InputScript.checkInputNames(InputScript.inputs(holder, property), declaredNames);
			return declaredNames;
		}
		if (supplies.size() != declaredNames.size()) {
			throw new ConfigurationError("The property '" + property + "' names " + supplies.size()
				+ " supplied values, its function takes the arguments " + declaredNames + ".");
		}
		InputScript.checkNames(holder, property);
		List<String> result = new ArrayList<>(supplies.size());
		for (Supplies supplied : supplies) {
			result.add(InputScript.suppliedName(holder, supplied));
		}
		return result;
	}

	@Override
	public Object value(Object environment, String name) {
		return ((InputValues) environment).get(name);
	}

}
