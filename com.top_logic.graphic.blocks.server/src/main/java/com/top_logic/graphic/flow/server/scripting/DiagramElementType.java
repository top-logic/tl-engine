/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.scripting;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.graphic.flow.callback.DiagramHandler;
import com.top_logic.graphic.flow.data.ClickTarget;
import com.top_logic.graphic.flow.data.DropRegion;
import com.top_logic.graphic.flow.data.Widget;
import com.top_logic.graphic.flow.server.ui.handler.ServerDropHandler;

/**
 * Kind of a diagram element a user can interact with.
 */
public enum DiagramElementType implements ExternallyNamed {

	/**
	 * A {@link DropRegion} that accepts dragged objects.
	 */
	DROP_REGION("drop-region") {
		@Override
		public DiagramHandler getHandler(Widget element) {
			return element instanceof DropRegion region
				&& region.getDropHandler() instanceof ServerDropHandler handler ? handler : null;
		}
	},

	/**
	 * A {@link ClickTarget} that reacts on mouse clicks.
	 */
	CLICK_TARGET("click-target") {
		@Override
		public DiagramHandler getHandler(Widget element) {
			return element instanceof ClickTarget target ? target.getClickHandler() : null;
		}
	};

	private final String _externalName;

	private DiagramElementType(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The handler that processes the interaction with the given element.
	 * 
	 * @param element
	 *        The diagram element to get the handler from.
	 * @return The handler, or <code>null</code> if the given element is not of this type or has no
	 *         handler.
	 */
	public abstract DiagramHandler getHandler(Widget element);

	/**
	 * The {@link DiagramElementType} of the given element.
	 * 
	 * @return The type of the given element, or <code>null</code> if a user cannot interact with the
	 *         element.
	 */
	public static DiagramElementType of(Widget element) {
		for (DiagramElementType type : values()) {
			if (type.getHandler(element) != null) {
				return type;
			}
		}
		return null;
	}

}
