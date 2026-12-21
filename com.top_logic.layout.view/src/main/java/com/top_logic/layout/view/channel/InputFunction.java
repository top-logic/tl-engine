/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * A function of an element or channel computing a value from the {@link Inputs inputs} of its
 * configuration, such as the value of a derived channel, the rows of a table or the condition
 * showing an element.
 *
 * <p>
 * What the function computes is described by the property it is configured for. Implemented by a
 * TL-Script, the function is an expression using the inputs as variables, e.g.
 * <code>$a + $b</code> with the inputs <code>a, b</code>, see {@link InputEnvironment}.
 * </p>
 */
@FunctionalInterface
public interface InputFunction {

	/**
	 * Computes the value.
	 *
	 * @param inputs
	 *        The current values of the inputs.
	 * @return The computed value.
	 */
	Object compute(@ScriptEnvironment(InputEnvironment.class) InputValues inputs);

}
