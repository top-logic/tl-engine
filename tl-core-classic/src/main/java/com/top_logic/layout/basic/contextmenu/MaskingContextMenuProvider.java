/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.model.security.DiscoverRight;

/**
 * {@link ContextMenuProvider} offering no menu for a value the current user may not discover.
 * 
 * @see MaskedValues
 */
public final class MaskingContextMenuProvider implements ContextMenuProvider {

	private final ContextMenuProvider _contextMenu;

	private MaskingContextMenuProvider(ContextMenuProvider contextMenu) {
		_contextMenu = contextMenu;
	}

	/**
	 * The given context menus without a context menu for a masked value.
	 *
	 * @param contextMenu
	 *        The context menus of all other values.
	 * @return A {@link ContextMenuProvider} offering no menu for an undiscoverable value.
	 */
	public static ContextMenuProvider masked(ContextMenuProvider contextMenu) {
		if (contextMenu instanceof MaskingContextMenuProvider) {
			return contextMenu;
		}
		return new MaskingContextMenuProvider(contextMenu);
	}

	@Override
	public boolean hasContextMenu(Object obj) {
		return !DiscoverRight.isMasked(obj) && _contextMenu.hasContextMenu(obj);
	}

	@Override
	public Menu getContextMenu(Object directTarget, Object model) {
		if (DiscoverRight.isMasked(directTarget)) {
			return null;
		}
		return _contextMenu.getContextMenu(directTarget, model);
	}

}
