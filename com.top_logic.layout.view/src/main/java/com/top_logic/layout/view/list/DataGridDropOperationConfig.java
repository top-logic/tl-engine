/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.layout.view.dnd.DropOperationConfig;

/**
 * Common configuration of the drops of a {@link DataGridElement}, each made onto a cell of the grid.
 *
 * @see DataGridDropConfig
 * @see DataGridFileDropConfig
 */
@Abstract
public interface DataGridDropOperationConfig extends DropOperationConfig {

	// A cell is the only place a grid takes a drop at, so there is no target to choose.

}
