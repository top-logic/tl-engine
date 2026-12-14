/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.util.List;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.util.ResKey;

/**
 * The variables a script sees in the {@link ScriptEnvironment environment} it is evaluated in.
 *
 * <p>
 * The binding connects the two sides of an environment: the configuration holding a script, which
 * names the values (e.g. by declaring the channels a view element reads), and the object passed as
 * environment on each call, which holds the current values. A binding has no state. It is shared by
 * all scripts with an environment of its kind.
 * </p>
 */
public interface EnvironmentBinding {

	/**
	 * The names of the values of the environment a script in the given property sees.
	 *
	 * @param holder
	 *        The configuration holding the script.
	 * @param property
	 *        The property of the given configuration holding the script.
	 * @return The names of the variables, in the order in which a script editor offers them. A later
	 *         name shadows an equal earlier one.
	 */
	List<String> environmentNames(ConfigurationItem holder, PropertyDescriptor property);

	/**
	 * The names of the values of the environment of a script that is being instantiated.
	 *
	 * <p>
	 * A binding whose names depend on where the script is instantiated reads them from the given
	 * context. They must be the names a script editor offers for the same configuration, see
	 * {@link #environmentNames(ConfigurationItem, PropertyDescriptor)}.
	 * </p>
	 *
	 * @param context
	 *        The context instantiating the script.
	 * @param holder
	 *        The configuration holding the script.
	 * @param property
	 *        The property of the given configuration holding the script.
	 */
	default List<String> environmentNames(InstantiationContext context, ConfigurationItem holder,
			PropertyDescriptor property) {
		return environmentNames(holder, property);
	}

	/**
	 * The names of the variables holding the arguments of the implemented method.
	 *
	 * @param holder
	 *        The configuration holding the script.
	 * @param property
	 *        The property of the given configuration holding the script.
	 * @param declaredNames
	 *        The names of the parameters of the implemented method without the environment, in
	 *        their order.
	 * @return The name of the variable for each of the given parameters. By default, a variable is
	 *         named like its parameter.
	 * @throws ConfigurationError
	 *         If the configuration names the variables inconsistently.
	 */
	default List<String> parameterNames(ConfigurationItem holder, PropertyDescriptor property,
			List<String> declaredNames) {
		return declaredNames;
	}

	/**
	 * What the author of a script does to make a missing value available as variable.
	 *
	 * @return A sentence added to the error reported for a script using an undefined variable,
	 *         {@code null} for an environment whose variables cannot be extended.
	 */
	default ResKey undefinedVariableHint() {
		return null;
	}

	/**
	 * The current value of a variable of the environment.
	 *
	 * @param environment
	 *        The argument of the {@link ScriptEnvironment} parameter of a call.
	 * @param name
	 *        One of the {@link #environmentNames(ConfigurationItem, PropertyDescriptor) names} the
	 *        script was compiled with.
	 * @return The value of the variable, {@code null} if the environment holds no such value.
	 */
	Object value(Object environment, String name);

}
