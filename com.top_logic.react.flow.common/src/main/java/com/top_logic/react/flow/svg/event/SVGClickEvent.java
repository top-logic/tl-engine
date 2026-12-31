/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.svg.event;

import java.util.List;

import com.top_logic.react.flow.data.Widget;

/**
 * Event that announces a click on a SVG drawing.
 */
public interface SVGClickEvent extends SVGEvent {

	/**
	 * The diagram elements at the clicked position that contain each other, the innermost one first.
	 */
	List<Widget> getElements();

	/**
	 * Whether the given {@link MouseButton} was pressed.
	 */
	boolean getButton(MouseButton button);

	/**
	 * Whether the meta key was pressed.
	 */
	boolean isMetaKey();

	/**
	 * Whether the shift key was pressed.
	 */
	boolean isShiftKey();

	/**
	 * Whether the alt key was pressed.
	 */
	boolean isAltKey();

	/**
	 * Whether the ctrl key was pressed.
	 */
	boolean isCtrlKey();

	/**
	 * The X coordinate of the mouse pointer in the coordinate space of the SVG root.
	 */
	double getOffsetX();

	/**
	 * The Y coordinate of the mouse pointer in the coordinate space of the SVG root.
	 */
	double getOffsetY();

}
