/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.view.dnd.DropOperationConfig;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.element.TreeTableElement;

/**
 * Common configuration of the drops of a {@link TableElement} or a {@link TreeTableElement}: what
 * the drop is made on.
 *
 * @see TableDropConfig
 * @see TableFileDropConfig
 */
@Abstract
public interface TableDropOperationConfig extends DropOperationConfig {

	/** Configuration name for {@link #getTarget()}. */
	String TARGET = "target";

	/**
	 * Whether the table as a whole, a single row, or a place between two rows is the target of this
	 * drop.
	 */
	@Name(TARGET)
	DropTargetMode getTarget();

}
