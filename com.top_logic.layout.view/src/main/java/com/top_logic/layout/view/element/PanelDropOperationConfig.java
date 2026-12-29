/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.layout.view.dnd.DropOperationConfig;

/**
 * Common configuration of the drops of a {@link PanelElement}, each made on the panel as a whole.
 *
 * @see PanelFileDropConfig
 */
@Abstract
public interface PanelDropOperationConfig extends DropOperationConfig {

	// A panel has no items, so there is no target to choose.

}
