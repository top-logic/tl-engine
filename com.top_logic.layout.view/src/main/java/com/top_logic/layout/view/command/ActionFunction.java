/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * A function of an action or command over the {@link ActionValues values} the action works on,
 * such as the script an action executes, the message it shows or the condition it branches on.
 *
 * <p>
 * What the function computes is described by the property it is configured for. Implemented by a
 * TL-Script, the function is an expression using the arguments of the chain and the inputs of the
 * action as variables, e.g. <code>$ticket.get(`my.module:MyType#name`)</code> in a command with the
 * input <code>ticket</code>, see {@link ActionEnvironment}.
 * </p>
 *
 * @see ActionScript#of(ActionFunction, java.util.List)
 */
@FunctionalInterface
public interface ActionFunction {

	/**
	 * Computes the value.
	 *
	 * @param values
	 *        The values the action works on.
	 * @return The computed value.
	 */
	Object execute(@ScriptEnvironment(ActionEnvironment.class) ActionValues values);

}
