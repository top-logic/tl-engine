/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.view.dnd.FileDropConfig;

/**
 * Configuration of one {@code <file-drop>} of a {@link PanelElement}: files can be dropped anywhere
 * on the panel, on its header and on its content.
 *
 * <p>
 * The drop has no target item. An element within the panel that takes the files at the pointer, or
 * refuses them with a reason, comes before the panel.
 * </p>
 */
@TagName(FileDropConfig.TAG_NAME)
public interface PanelFileDropConfig extends FileDropConfig, PanelDropOperationConfig {

	// Pure combination of a file drop and the drops of the element.

}
