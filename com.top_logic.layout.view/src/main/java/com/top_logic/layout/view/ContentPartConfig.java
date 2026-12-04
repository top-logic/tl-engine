/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import com.top_logic.basic.config.ConfigurationItem;

/**
 * Configuration of a part of a container that displays content of its own and is addressed by an
 * id: a tab, a pane, a case of a {@code <switch>}, an item of a sidebar.
 *
 * <p>
 * The container builds the content of such a part through the {@link ViewContext}, naming the id
 * of the part, so that a {@link com.top_logic.layout.view.command.FocusAction &lt;focus&gt;} moves
 * the focus into the part by its id. An id of another kind of part - a menu group, a group of
 * sidebar items - names nothing that takes the focus.
 * </p>
 *
 * @implNote The container creates the content of the part with
 *           {@link ViewContext#createControl(UIElement, String)}.
 */
public interface ContentPartConfig extends ConfigurationItem {

	// Marker interface.

}
