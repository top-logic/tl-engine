/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.model.search.script.ScriptEnvironment;

/**
 * A function of an element or channel computing a value for one item the element supplies, such as
 * the CSS class of a table row, the label of a tile or the children of a tree node.
 *
 * <p>
 * What the item is and what the function computes is described by the property the function is
 * configured for. Implemented by a TL-Script, the function is an expression using the item and the
 * {@link Inputs inputs} of the configuration as variables, e.g.
 * <code>$row.get(`my.module:MyType#state`)</code>, see {@link InputEnvironment}. The property names
 * the variable holding the item with its {@link Supplies} annotation.
 * </p>
 */
@FunctionalInterface
public interface ItemFunction {

	/**
	 * Computes the value for the given item.
	 *
	 * @param inputs
	 *        The current values of the inputs.
	 * @param item
	 *        The item the element supplies.
	 * @return The computed value.
	 */
	Object apply(@ScriptEnvironment(InputEnvironment.class) InputValues inputs, Object item);

}
