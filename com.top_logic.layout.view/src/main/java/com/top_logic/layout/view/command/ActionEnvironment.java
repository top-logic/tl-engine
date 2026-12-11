/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.InputsOf;
import com.top_logic.layout.view.channel.NamedInputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.model.search.script.EnvironmentBinding;
import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * The environment of a function of an action or command: the {@link ActionValues values} the
 * action works on.
 *
 * <p>
 * A TL-Script implementing such a function sees, in this order:
 * </p>
 *
 * <ol>
 * <li>the arguments defined at the position of the configuration holding the function, the names
 * of its {@link ActionScope},</li>
 * <li>the {@link NamedInputs#getInputs() inputs} of the configuration holding the function, each
 * named after its channel or by its {@value com.top_logic.layout.view.channel.CommaSeparatedInputRefs#AS}
 * name. With an {@link InputsOf} annotation on the property, the function sees the inputs of the
 * containing configuration of the declared type instead, e.g. a case of a switch those of the
 * switch,</li>
 * <li>the values the action supplies on each call, the other arguments of the function. Each is
 * named like its parameter, or as the {@link Supplies} annotations of the property declare, which
 * name the arguments in their order.</li>
 * </ol>
 *
 * <p>
 * The script uses the variables as <code>$name</code> without declaring them. Each name is a
 * variable once: an input hides an argument of the same name, and a supplied value hides both.
 * </p>
 *
 * @see ScriptEnvironment
 * @see ActionValues#get(String)
 */
public class ActionEnvironment implements EnvironmentBinding {

	/**
	 * The names of the scope a script editor derives from the configuration tree, see
	 * {@link ActionScopes#scopeOf(ConfigurationItem, PropertyDescriptor)}, followed by the names of
	 * the inputs.
	 */
	@Override
	public List<String> environmentNames(ConfigurationItem holder, PropertyDescriptor property) {
		return names(ActionScopes.scopeOf(holder, property), holder, property);
	}

	/**
	 * The names of the scope {@link ActionScope#bind(InstantiationContext) bound} to the given
	 * context, followed by the names of the inputs.
	 */
	@Override
	public List<String> environmentNames(InstantiationContext context, ConfigurationItem holder,
			PropertyDescriptor property) {
		return names(ActionScope.of(context), holder, property);
	}

	/**
	 * The names of the given scope and of the inputs, each once, without the names of the values
	 * the action supplies.
	 */
	private static List<String> names(ActionScope scope, ConfigurationItem holder, PropertyDescriptor property) {
		Set<String> result = new LinkedHashSet<>(scope.names());
		result.addAll(InputRef.names(inputs(holder, property)));
		for (Supplies supplied : InputScript.supplies(property)) {
			result.remove(InputScript.suppliedName(holder, supplied));
		}
		return List.copyOf(result);
	}

	@Override
	public List<String> parameterNames(ConfigurationItem holder, PropertyDescriptor property,
			List<String> declaredNames) {
		return InputScript.suppliedNames(holder, property, declaredNames);
	}

	@Override
	public ResKey undefinedVariableHint() {
		return com.top_logic.layout.view.channel.I18NConstants.HINT_DECLARE_INPUT;
	}

	@Override
	public Object value(Object environment, String name) {
		return ((ActionValues) environment).get(name);
	}

	/**
	 * The inputs a function in the given property sees.
	 *
	 * @param holder
	 *        The configuration holding the function.
	 * @param property
	 *        The property of the given configuration holding the function.
	 * @return The inputs of the given configuration, if it is a {@link NamedInputs}; with an
	 *         {@link InputsOf} annotation on the property, those of the nearest containing
	 *         configuration of the declared type. Empty otherwise.
	 */
	public static List<InputRef> inputs(ConfigurationItem holder, PropertyDescriptor property) {
		if (property.getAnnotation(InputsOf.class) != null) {
			return InputScript.inputs(holder, property);
		}
		return holder instanceof NamedInputs named ? named.getInputs() : List.of();
	}

}
