/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.basic.DefaultPopupMenuModel;
import com.top_logic.layout.basic.PopupMenuModel;
import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.provider.MetaLabelProvider;

/**
 * {@link PopupMenuModel} of the context menu of a single element of a view, e.g. of a table row or a
 * tree node.
 * 
 * @see ElementContextMenuNaming
 */
public class ElementContextMenu extends DefaultPopupMenuModel {

	private final ElementContextMenuOwner _owner;

	private final Object _element;

	/**
	 * Creates an {@link ElementContextMenu}.
	 * 
	 * @param menu
	 *        See {@link #getMenu()}.
	 * @param owner
	 *        See {@link #getOwner()}.
	 * @param element
	 *        See {@link #getElement()}.
	 */
	public ElementContextMenu(Menu menu, ElementContextMenuOwner owner, Object element) {
		super(null, menu);
		_owner = owner;
		_element = element;
	}

	/**
	 * The view displaying the {@link #getElement()}.
	 */
	public ElementContextMenuOwner getOwner() {
		return _owner;
	}

	/**
	 * The element on which the context menu is opened.
	 */
	public Object getElement() {
		return _element;
	}

	/**
	 * Only entries displayed to the user are offered to a script.
	 */
	@Override
	public boolean isAddressable(CommandModel entry) {
		return entry.isVisible();
	}

	@Override
	public String toString() {
		return "context menu of " + MetaLabelProvider.INSTANCE.getLabel(_element);
	}

}
