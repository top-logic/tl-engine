/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.view.dnd.DropOperationConfig;

/**
 * Common configuration of the drops of a {@link TreeElement}: what the drop is made on.
 *
 * @see TreeDropConfig
 * @see TreeFileDropConfig
 */
@Abstract
public interface TreeDropOperationConfig extends DropOperationConfig {

	/** Configuration name for {@link #getTarget()}. */
	String TARGET = "target";

	/**
	 * Whether the tree as a whole, a single node, or a place among the nodes is the target of this
	 * drop.
	 */
	@Name(TARGET)
	TreeDropTargetMode getTarget();

}
