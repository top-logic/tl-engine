/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import com.top_logic.basic.shared.string.StringServicesShared;
import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.SvgWriter;
import com.top_logic.react.flow.data.SelectableBox;

/**
 * Operations for {@link SelectableBox} model.
 */
public interface SelectableBoxOperations extends DecorationOperations {

	/** CSS class for a selectable node which is currently not selected. */
	public static final String TL_CAN_SELECT = "tlCanSelect";

	/** CSS class for a selected node. */
	public static final String TL_SELECTED = "tlSelected";

	@Override
	SelectableBox self();

	@Override
	default void computeIntrinsicSize(RenderContext context, double offsetX, double offsetY,
			double availableWidth, double availableHeight) {
		DecorationOperations.super.computeIntrinsicSize(context, 0, 0, availableWidth, availableHeight);
	}

	@Override
	default void distributeSize(RenderContext context, double offsetX, double offsetY, double width, double height) {
		// No visible content.
		self().getContent().distributeSize(context, offsetX, offsetY, width, height);
		self().setX(offsetX);
		self().setY(offsetY);
		self().setWidth(width);
		self().setHeight(height);
	}

	@Override
	default void draw(SvgWriter out) {
		out.beginGroup();
		out.attachModel(self());
		String cssClass = self().isSelected() ? TL_SELECTED : TL_CAN_SELECT;
		if (!StringServicesShared.isEmpty(self().getCssClass())) {
			cssClass += " " + self().getCssClass();
		}
		out.writeCssClass(cssClass);

		drawContent(out);

		out.endGroup();
	}

}
