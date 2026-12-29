/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.dnd.FileDropConfig;

/**
 * Configuration of one {@code <file-drop>} of a {@link DataListElement}: a drop made on the list as a
 * whole, or on a single row of it.
 *
 * <p>
 * The {@link #getTargetChannel() target channel}, the {@link #getTargetExecutability() target
 * executability} rules and the {@link #getRefuseIf() refusal function} get the row object dropped on
 * for a drop on a {@link DataListDropTargetMode#ROW row}; a drop on the
 * {@link DataListDropTargetMode#LIST list} has no target row.
 * </p>
 */
@TagName(FileDropConfig.TAG_NAME)
public interface DataListFileDropConfig extends FileDropConfig, DataListDropOperationConfig {

	// Pure combination of a file drop and the targets of the element.

}
