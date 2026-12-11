/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call;

import java.util.List;

import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;

/**
 * The arguments of a {@link Call} of a TL-Script function calling an external API, by the names of
 * the {@link MethodDefinition#getParameters() parameters} of the function.
 *
 * <p>
 * This is the environment a {@link CallFunction} is evaluated in: a TL-Script sees each argument
 * as a variable named like its parameter, a Java implementation reads the arguments it needs with
 * {@link #getArgument(String)}.
 * </p>
 *
 * @see CallParameters
 */
public interface CallArguments {

	/**
	 * The names of the parameters of the called function, in the order of their declaration.
	 */
	List<String> getParameterNames();

	/**
	 * The argument passed for the parameter with the given name.
	 *
	 * @param parameterName
	 *        One of the {@link #getParameterNames()}.
	 * @return The argument, {@code null} if no value was passed.
	 * @throws IllegalArgumentException
	 *         If the called function has no parameter with the given name.
	 */
	Object getArgument(String parameterName);

	/**
	 * The arguments of the given call of the given method.
	 *
	 * @param method
	 *        The called method, which names the parameters.
	 * @param call
	 *        The call holding the arguments.
	 */
	static CallArguments of(MethodSpec method, Call call) {
		List<String> parameterNames = method.getParameterNames();
		return new CallArguments() {
			@Override
			public List<String> getParameterNames() {
				return parameterNames;
			}

			@Override
			public Object getArgument(String parameterName) {
				int index = parameterNames.indexOf(parameterName);
				if (index < 0) {
					throw new IllegalArgumentException("The method '" + method.getMethodName()
						+ "' has no parameter '" + parameterName + "', its parameters are: " + parameterNames);
				}
				return call.getArgument(index);
			}

			@Override
			public String toString() {
				StringBuilder result = new StringBuilder(method.getMethodName()).append('(');
				for (int n = 0; n < parameterNames.size(); n++) {
					if (n > 0) {
						result.append(", ");
					}
					result.append(parameterNames.get(n)).append(": ").append(call.getArgument(n));
				}
				return result.append(')').toString();
			}
		};
	}

}
