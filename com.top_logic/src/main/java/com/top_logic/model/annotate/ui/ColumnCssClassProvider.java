/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.layout.table.model.WithColumnCssClasses;

/**
 * Algorithm computing the CSS classes for the cells of a table column.
 * 
 * <p>
 * The interface only identifies the implementations that can be chosen. How such an implementation
 * is used is declared by the user interface displaying the table.
 * </p>
 * 
 * @see WithColumnCssClasses#getCssClassProvider()
 */
@NoScriptImplementation
public interface ColumnCssClassProvider {

	// Marker interface.

}
