/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call;

import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.search.script.EnvironmentBinding;
import com.top_logic.service.openapi.client.registry.impl.I18NConstants;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;
import com.top_logic.service.openapi.client.registry.conf.ParameterContext;

/**
 * {@link EnvironmentBinding} of a {@link CallFunction}: a script sees the arguments of the call as
 * variables named like the {@link MethodDefinition#getParameters() parameters} of the
 * {@link MethodDefinition} it is configured in.
 *
 * <p>
 * The parameters are those of the closest {@link ParameterContext} the configuration holding the
 * script is (a part of): the configuration of a request body is such a context itself, a part of a
 * multi-part request body finds it in the body configuration {@link ConfigPart#container()
 * containing} it. Both name the parameters of their {@link MethodDefinition}.
 * </p>
 */
public class CallParameters implements EnvironmentBinding {

	@Override
	public List<String> environmentNames(ConfigurationItem holder, PropertyDescriptor property) {
		return parameterNames(holder);
	}

	/**
	 * The names of the parameters defined for the given configuration.
	 *
	 * @param config
	 *        A {@link ParameterContext} or a configuration (indirectly) contained in one.
	 * @return The {@link ParameterContext#getParameterNames() parameter names} of the closest
	 *         {@link ParameterContext}, starting with the given configuration. Empty, if the given
	 *         configuration is not part of a {@link ParameterContext}.
	 */
	public static List<String> parameterNames(ConfigurationItem config) {
		ConfigurationItem current = config;
		while (current != null) {
			if (current instanceof ParameterContext context) {
				List<String> names = context.getParameterNames();
				return names == null ? List.of() : List.copyOf(names);
			}
			current = current instanceof ConfigPart part ? part.container() : null;
		}
		return List.of();
	}

	@Override
	public ResKey undefinedVariableHint() {
		return I18NConstants.HINT_DECLARE_PARAMETER;
	}

	@Override
	public Object value(Object environment, String name) {
		return ((CallArguments) environment).getArgument(name);
	}

}
