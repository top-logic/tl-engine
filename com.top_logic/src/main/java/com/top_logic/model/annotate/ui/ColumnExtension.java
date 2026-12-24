/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.layout.table.model.ColumnBaseConfig;

/**
 * Additional aspect of a table column that is plugged into the
 * {@link ColumnBaseConfig#getConfigurators() column settings}.
 * 
 * <p>
 * The interface only identifies the implementations that can be chosen. How an extension is applied
 * to a column is declared by the user interface displaying the table.
 * </p>
 */
@NoScriptImplementation
public interface ColumnExtension {

	// Marker interface.

}
