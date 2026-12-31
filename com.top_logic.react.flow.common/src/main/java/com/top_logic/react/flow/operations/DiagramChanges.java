/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.operations;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.top_logic.react.flow.data.Border;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.Fill;
import com.top_logic.react.flow.data.GraphEdge;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Widget;

/**
 * Decides how a change of a part of a displayed {@link Diagram} becomes visible.
 *
 * <p>
 * A part that is drawn as an element of its own (it has a {@link Widget#getClientId() client ID})
 * is drawn again, see {@link WidgetOperations#drawnTogether()}. This is sufficient if only its look
 * changes. For any other change, the diagram must be laid out and drawn again: the change may move
 * or resize other parts, or the part is drawn by another one that contains it, e.g. the connector
 * of a connection or the lines of a tree.
 * </p>
 */
public class DiagramChanges {

	/** Properties that affect only the look of the element they are set on, not the layout. */
	private static final Set<String> LOOK = new HashSet<>(Arrays.asList(
		Widget.CSS_CLASS__PROP,
		Border.STROKE_STYLE__PROP,
		Border.DASHES__PROP,
		Fill.FILL_STYLE__PROP,
		GraphEdge.SELECTABLE__PROP));

	/**
	 * Properties that are not visible, or only on elements that are drawn as an element of their
	 * own whenever they are displayed.
	 */
	private static final Set<String> STATE = new HashSet<>(Arrays.asList(
		Widget.DROP_TARGET__PROP,
		SelectableBox.SELECTED__PROP));

	/** Properties of a {@link Diagram} that affect the drawing of its contents. */
	private static final Set<String> DIAGRAM_CONTENT = new HashSet<>(Arrays.asList(
		Diagram.ROOT__PROP,
		Widget.CSS_CLASS__PROP));

	/**
	 * Whether the displayed diagram must be laid out and drawn again to show a change.
	 *
	 * @param part
	 *        The changed part of the diagram.
	 * @param property
	 *        The name of the changed property.
	 * @return <code>false</code>, if it is sufficient to draw the changed part again, or, for a
	 *         part that is not drawn as an element of its own, if there is nothing to draw.
	 */
	public static boolean needsLayout(Object part, String property) {
		if (part instanceof Diagram) {
			return DIAGRAM_CONTENT.contains(property);
		}
		if (STATE.contains(property)) {
			return false;
		}
		if (part instanceof ClickTarget && ClickTarget.ACTIVE__PROP.equals(property)) {
			// Whether an overlay lets the pointer pass through is part of the drawing around it.
			return Interactivity.isPartOfOverlay((ClickTarget) part);
		}
		boolean drawn = part instanceof Widget && ((Widget) part).getClientId() != null;
		return !(drawn && LOOK.contains(property));
	}

}
