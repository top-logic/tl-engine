/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.layout.view.channel.WithParameters;
import com.top_logic.util.error.TopLogicException;

/**
 * The further values a script building a display attaches to one of its parts, for the
 * {@link WithParameters#getParameters() parameters} of what the part refers to.
 */
public class ElementArguments {

	private ElementArguments() {
		// Static utility.
	}

	/**
	 * Checks the arguments a script attached to a part.
	 *
	 * @param arguments
	 *        The map from the names of parameters to their values, {@code null} for no arguments.
	 * @param handlers
	 *        The names of the handlers the part refers to, for error messages.
	 * @param parameters
	 *        The parameters declared by any of these handlers.
	 * @return The values by name. A parameter the script gives no value is not contained.
	 * @throws TopLogicException
	 *         If the arguments are no map, or name a value none of the handlers declares.
	 */
	public static Map<String, Object> check(Object arguments, Collection<String> handlers,
			Collection<String> parameters) {
		if (arguments == null) {
			return Map.of();
		}
		if (!(arguments instanceof Map<?, ?> map)) {
			throw new TopLogicException(
				I18NConstants.ERROR_ARGUMENTS_NOT_A_MAP__HANDLERS_VALUE.fill(names(handlers), arguments));
		}
		Map<String, Object> result = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			String name = String.valueOf(entry.getKey());
			if (!parameters.contains(name)) {
				throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_ARGUMENT__NAME_HANDLERS_PARAMETERS
					.fill(name, names(handlers), names(parameters)));
			}
			result.put(name, entry.getValue());
		}
		return result;
	}

	private static String names(Collection<String> names) {
		return names.isEmpty() ? "-" : String.join(", ", names);
	}

}
