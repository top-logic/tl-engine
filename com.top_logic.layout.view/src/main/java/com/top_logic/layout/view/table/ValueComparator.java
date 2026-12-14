/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.layout.view.channel.InputEnvironment;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * A function of a table column deciding the order of two values of the column.
 *
 * <p>
 * How the result is read as an order is described by the property the function is configured for.
 * Implemented by a TL-Script, the function is an expression using the two values and the
 * {@link Inputs inputs} of the table as variables, see {@link InputEnvironment}. The property names
 * the variables holding the values with its {@link Supplies} annotations.
 * </p>
 */
@FunctionalInterface
public interface ValueComparator {

	/**
	 * Compares the given values.
	 *
	 * @param inputs
	 *        The current values of the inputs.
	 * @param left
	 *        The first value.
	 * @param right
	 *        The second value.
	 * @return The order of the two values.
	 */
	Object compare(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object left, Object right);

}
