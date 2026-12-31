/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.util.Collections;
import java.util.List;

import com.top_logic.react.flow.model.Drawable;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.Widget;

/**
 * Custom operations defined for a {@link Widget}.
 */
public interface WidgetOperations extends Drawable, MapLike {

	@Override
	Widget self();

	/**
	 * Whether a drop on the diagram is made onto this element, as its definition says: whether it
	 * has a {@link Widget#getUserObject() user object}, which is then the object the drop is made
	 * onto.
	 *
	 * <p>
	 * The value the element transmits to the client as {@link Widget#isDropTarget()}.
	 * </p>
	 */
	default boolean isDropTargetByDefinition() {
		return self().getUserObject() != null;
	}

	/**
	 * The element this one is directly contained in, {@code null} for a {@link Diagram} and for an
	 * element that is not part of any other.
	 */
	default Widget container() {
		return null;
	}

	/**
	 * The {@link Diagram} this element is part of, {@code null} if it is part of none.
	 */
	default Diagram getDiagram() {
		Widget ancestor = self();
		while (ancestor != null && !(ancestor instanceof Diagram)) {
			ancestor = ancestor.container();
		}
		return (Diagram) ancestor;
	}

	/**
	 * The elements to draw again when this element has changed: the element itself and those whose
	 * drawing depends on it.
	 */
	default List<? extends Widget> drawnTogether() {
		return Collections.singletonList(self());
	}

}
