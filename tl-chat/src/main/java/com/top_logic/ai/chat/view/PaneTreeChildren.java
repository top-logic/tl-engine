/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;

import com.top_logic.ai.core.tools.present.PresentAs;
import com.top_logic.ai.core.tools.present.Presentation;
import com.top_logic.basic.Logger;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * The children function of the {@code <tree-table>} a {@link PresentationPane} shows a
 * {@link PresentAs#TREE_TABLE tree table} in.
 *
 * <p>
 * The tree is built from the {@link Presentation} itself, which stands in the input
 * {@value #PRESENTATION}: its children are the top-level objects, and the children of an object are
 * what {@link Presentation#children(TLObject)} computes - with the rights of the user the tree table
 * was presented for. A function failing on a row leaves that row without children rather than the
 * pane without its tree.
 * </p>
 */
@ScriptPrefix("chatPane")
public class PaneTreeChildren extends TLScriptFunctions {

	/** The name of the input holding the {@link Presentation}. */
	public static final String PRESENTATION = "presentation";

	/**
	 * The children of a node of the tree table of a chat pane.
	 *
	 * @param presentation
	 *        The {@link Presentation} the tree table shows.
	 * @param node
	 *        The node whose children are requested: the presentation itself for the top-level
	 *        objects, or one of its objects.
	 * @return The objects below the given node.
	 */
	public static List<?> treeChildren(Object presentation, Object node) {
		if (!(presentation instanceof Presentation pane)) {
			return List.of();
		}
		if (node == pane) {
			return pane.objects();
		}
		if (!(node instanceof TLObject object)) {
			return List.of();
		}
		try {
			return pane.children(object);
		} catch (IllegalArgumentException ex) {
			Logger.warn("The chat pane could not compute the children of a tree table row: " + ex.getMessage(), ex,
				PaneTreeChildren.class);
			return List.of();
		}
	}

}
