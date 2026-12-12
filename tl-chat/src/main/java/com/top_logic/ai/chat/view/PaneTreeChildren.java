/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.tools.present.PresentAs;
import com.top_logic.ai.core.tools.present.Presentation;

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
public class PaneTreeChildren implements ItemFunction {

	/** The name of the input holding the {@link Presentation}. */
	public static final String PRESENTATION = "presentation";

	@Override
	public Object apply(InputValues inputs, Object item) {
		if (!(inputs.get(PRESENTATION) instanceof Presentation presentation)) {
			return List.of();
		}
		if (item == presentation) {
			return presentation.objects();
		}
		if (!(item instanceof TLObject object)) {
			return List.of();
		}
		try {
			return presentation.children(object);
		} catch (IllegalArgumentException ex) {
			Logger.warn("The chat pane could not compute the children of a tree table row: " + ex.getMessage(), ex,
				PaneTreeChildren.class);
			return List.of();
		}
	}

}
