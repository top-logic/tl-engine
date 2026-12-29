/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * {@link ColumnCssClassProvider} computing the CSS classes of a cell from its value, its row and the
 * object the table is displayed for.
 */
@NoScriptImplementation
public interface ContextCssClassProvider extends ColumnCssClassProvider {

	/**
	 * Computes the CSS class of a table cell.
	 *
	 * @param value
	 *        The value of the cell.
	 * @param row
	 *        The object displayed in the row of the cell.
	 * @param contextModel
	 *        The object the table is displayed for, <code>null</code> if it is not known.
	 * @return The CSS class for the cell, <code>null</code> for none.
	 */
	String getCssClass(Object value, Object row, Object contextModel);

}
