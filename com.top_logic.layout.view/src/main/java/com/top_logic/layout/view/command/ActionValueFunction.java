/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * A function of an action or command over the {@link ActionValues values} the action works on and
 * one value the action supplies on each call, such as the value a switch decides on in the
 * condition of one of its cases.
 *
 * <p>
 * What the supplied value is and what the function computes is described by the property the
 * function is configured for. Implemented by a TL-Script, the function is an expression using the
 * supplied value, the arguments of the chain and the inputs of the action as variables, see
 * {@link ActionEnvironment}. The property names the variable holding the supplied value with its
 * {@link Supplies} annotation.
 * </p>
 *
 * @see ActionScript#withValue(ActionValueFunction, java.util.List)
 */
@FunctionalInterface
public interface ActionValueFunction {

	/**
	 * Computes the value.
	 *
	 * @param values
	 *        The values the action works on.
	 * @param supplied
	 *        The value the action supplies.
	 * @return The computed value.
	 */
	Object execute(@ScriptEnvironment(ActionEnvironment.class) ActionValues values, Object supplied);

}
