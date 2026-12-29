/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.dnd.FileDropConfig;

/**
 * Configuration of one {@code <file-drop>} of a {@link DataGridElement}: a drop made onto a cell of the
 * grid.
 *
 * <p>
 * The drop refers to the column value and the row value of the cell: the
 * {@link #getColumnChannel() column channel} and the {@link #getRowChannel() row channel} get them,
 * and the {@link #getRefuseIf() refusal function} and the actions see them as arguments. A drop onto
 * a cell has no target item.
 * </p>
 */
@TagName(FileDropConfig.TAG_NAME)
public interface DataGridFileDropConfig extends FileDropConfig, DataGridDropOperationConfig {

	// Pure combination of a file drop and the drops of the element.

}
