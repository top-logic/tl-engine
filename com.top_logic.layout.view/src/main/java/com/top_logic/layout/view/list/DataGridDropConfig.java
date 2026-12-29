/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.dnd.DropConfig;

/**
 * Configuration of one {@code <drop>} of a {@link DataGridElement}: a drop made onto a cell of the
 * grid.
 *
 * <p>
 * The drop refers to the column value and the row value of the cell: the
 * {@link #getColumnChannel() column channel} and the {@link #getRowChannel() row channel} get them,
 * and the {@link #getRefuseIf() refusal function} and the actions see them as arguments. A drop onto
 * a cell has no target item.
 * </p>
 */
@TagName(DropConfig.TAG_NAME)
public interface DataGridDropConfig extends DropConfig, DataGridDropOperationConfig {

	// Pure combination of a drop and the drops of the element.

}
