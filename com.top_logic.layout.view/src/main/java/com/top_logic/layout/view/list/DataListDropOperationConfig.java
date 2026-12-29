/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.view.dnd.DropOperationConfig;

/**
 * Common configuration of the drops of a {@link DataListElement}: what the drop is made on.
 *
 * @see DataListFileDropConfig
 */
@Abstract
public interface DataListDropOperationConfig extends DropOperationConfig {

	/** Configuration name for {@link #getTarget()}. */
	String TARGET = "target";

	/**
	 * Whether the list as a whole or a single row is the target of this drop.
	 */
	@Name(TARGET)
	DataListDropTargetMode getTarget();

}
