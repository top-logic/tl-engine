/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.function.Function;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactMaximizeRootControl;
import com.top_logic.layout.view.ViewContext;

/**
 * Builds a content inside a {@link ReactMaximizeRootControl}: the area a
 * {@link PanelElement.Config#getMaximizable() maximizable} panel of the content covers when it is
 * maximized.
 *
 * <p>
 * The root is put into the {@link ViewContext#getScope(Class) scope} of the content, where the
 * panels find it. A root built inside the content of another one replaces it for its own content,
 * so a panel maximizes into the nearest area around it.
 * </p>
 */
public class MaximizeArea {

	private MaximizeArea() {
		// Static utility.
	}

	/**
	 * Builds the given content inside a maximize root.
	 *
	 * @param context
	 *        The context the area is built in.
	 * @param content
	 *        Builds the content from the context that offers the root to it; may answer
	 *        {@code null} for no content.
	 * @return The root around the content, {@code null} without content.
	 */
	public static ReactControl create(ViewContext context, Function<ViewContext, ReactControl> content) {
		ReactMaximizeRootControl root = new ReactMaximizeRootControl(context);
		ReactControl child = content.apply(context.withScope(ReactMaximizeRootControl.class, root));
		if (child == null) {
			return null;
		}
		root.setChild(child);
		return root;
	}

}
