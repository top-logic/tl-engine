/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.dnd.FileDropConfig;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;

/**
 * Configuration of one {@code <file-drop>} of a {@link TableElement} or a {@link TreeTableElement}: a
 * drop made on the table as a whole, on a single row of it, or between two rows.
 *
 * <p>
 * The {@link #getTargetChannel() target channel}, the {@link #getTargetExecutability() target
 * executability} rules and the {@link #getRefuseIf() refusal function} get the row dropped on for a
 * drop on a {@link DropTargetMode#ROW row}; a drop on the {@link DropTargetMode#TABLE table} has no
 * target row. An {@link DropTargetMode#ORDERED insertion} has the row it inserts before instead,
 * which the {@link #getBeforeChannel() before channel} and the refusal function get; in a tree
 * table also the row it inserts under, which the {@link #getParentChannel() parent channel} gets.
 * </p>
 */
@TagName(FileDropConfig.TAG_NAME)
public interface TableFileDropConfig extends FileDropConfig, TableDropOperationConfig {

	// Pure combination of a file drop and the targets of the element.

}
