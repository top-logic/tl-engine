/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu;

import java.util.Set;

import com.top_logic.layout.basic.contextmenu.menu.Menu;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.tree.TreeData;
import com.top_logic.mig.html.SelectionModelOwner;

/**
 * Model of a view that offers a context menu for each of its elements, e.g. for the rows of a table
 * or the nodes of a tree.
 * 
 * @see TableData
 * @see TreeData
 */
public interface ElementContextMenuOwner extends SelectionModelOwner {

	/**
	 * The {@link ContextMenuProvider} creating the context menus of the elements.
	 */
	ContextMenuProvider getContextMenu();

	/**
	 * Whether the given object is an element of this view.
	 */
	boolean containsElement(Object element);

	/**
	 * Whether the given element offers a context menu.
	 * 
	 * @see ContextMenuProvider#hasContextMenu(Object)
	 */
	default boolean hasContextMenu(Object element) {
		return element != null && getContextMenu().hasContextMenu(element);
	}

	/**
	 * Creates the context menu of the given element.
	 * 
	 * <p>
	 * If the element is part of a multiple selection, the menu operates on all selected elements.
	 * </p>
	 * 
	 * @see ContextMenuProvider#getContextMenu(Object, Object)
	 */
	default Menu createContextMenu(Object element) {
		Set<?> selection = getSelectionModel().getSelection();
		Object target = ContextMenuProvider.getContextMenuTarget(element, selection);
		return getContextMenu().getContextMenu(element, target);
	}

}
