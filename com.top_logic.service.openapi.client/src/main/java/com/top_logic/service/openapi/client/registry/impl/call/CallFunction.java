/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call;

import com.top_logic.basic.config.script.ScriptIntermediateResult;
import com.top_logic.model.search.script.ScriptEnvironment;
import com.top_logic.service.openapi.client.registry.conf.MethodDefinition;

/**
 * Computation of a value sent to an external API from the arguments of the call of the TL-Script
 * function calling that API.
 *
 * <p>
 * A TL-Script implementing this function is an expression (no function) that sees the argument of
 * each {@link MethodDefinition#getParameters() parameter} of the {@link MethodDefinition} it is
 * configured in as a variable named like the parameter, e.g. <code>{"id": $id, "name": $name}</code>
 * for a function with the parameters <code>id</code> and <code>name</code>.
 * </p>
 *
 * <p>
 * The external API is called during the evaluation of the script calling the function, so the
 * result is an intermediate value of that script: its access checks apply, but the result is not
 * filtered for the objects the current user may discover.
 * </p>
 *
 * @see CallParameters
 */
public interface CallFunction {

	/**
	 * Computes the value.
	 *
	 * @param arguments
	 *        The arguments of the call.
	 * @return The value to send.
	 */
	@ScriptIntermediateResult
	Object compute(@ScriptEnvironment(CallParameters.class) CallArguments arguments);

}
