/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.layout.table.model.ColumnBaseConfig;

/**
 * Algorithm creating the display of a cell or a header of a table column.
 * 
 * <p>
 * The interface only identifies the implementations that can be chosen. How such an implementation
 * is used is declared by the user interface displaying the table.
 * </p>
 * 
 * @see ColumnBaseConfig#getHeadControlProvider()
 * @see ColumnBaseConfig#getControlProvider()
 * @see ColumnBaseConfig#getEditControlProvider()
 */
@NoScriptImplementation
public interface ColumnControlProvider {

	// Marker interface.

}
