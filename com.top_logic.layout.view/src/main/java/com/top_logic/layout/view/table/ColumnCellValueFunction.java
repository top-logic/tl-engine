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
 * A function of a set of computed columns computing something for one cell from the row, the object
 * its column stands for and the value of the cell, such as the tooltip or the CSS class of the
 * cell, or writing a value entered into the cell.
 *
 * <p>
 * What the function computes is described by the property it is configured for. Implemented by a
 * TL-Script, the function is an expression using the row, the column object, the value and the
 * {@link Inputs inputs} of the table as variables, see {@link InputEnvironment}. The property names
 * the variables holding the row, the column object and the value with its {@link Supplies}
 * annotations.
 * </p>
 *
 * @see DynamicColumns
 */
@FunctionalInterface
public interface ColumnCellValueFunction {

	/**
	 * Computes the result for the cell of the given row in the given column.
	 *
	 * @param inputs
	 *        The current values of the inputs.
	 * @param row
	 *        The object of the row of the cell.
	 * @param column
	 *        The object the column of the cell stands for.
	 * @param value
	 *        The value of the cell.
	 * @return The computed result.
	 */
	Object apply(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object row, Object column,
			Object value);

}
