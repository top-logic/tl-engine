/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations.tree;

import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.EdgeDecoration;
import com.top_logic.react.flow.operations.WidgetOperations;
import com.top_logic.react.flow.data.Widget;

/**
 * Custom operations for {@link EdgeDecoration}s.
 */
public interface EdgeDecorationOperations extends WidgetOperations {

	@Override
	EdgeDecoration self();

	@Override
	default Widget container() {
		return self().getOwner();
	}

	/**
	 * Layouts the contents.
	 */
	default void layout(RenderContext context) {
		Box content = self().getContent();
		content.computeIntrinsicSize(context, 0, 0,
				Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
		content.distributeSize(context, 0, 0, content.getWidth(), content.getHeight());
	}

	@Override
	default void draw(SvgWriter out) {
		out.write(self().getContent());
	}
}
