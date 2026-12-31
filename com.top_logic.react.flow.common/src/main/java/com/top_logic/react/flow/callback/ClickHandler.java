/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.callback;

import java.util.Set;

import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.MouseButton;

/**
 * Callback interface to specify custom behavior for {@link ClickTarget} diagram elements.
 * 
 * @see ClickTarget#getClickHandler()
 */
public interface ClickHandler extends DiagramHandler {
	/**
	 * Server-callback invoked, if a user clicks on a {@link ClickTarget} diagram element.
	 *
	 * <p>
	 * The handler may change the diagram the target is part of, e.g. the look of its elements. The
	 * changes are displayed without rebuilding the diagram.
	 * </p>
	 *
	 * @param target
	 *        The diagram element that has been clicked.
	 * @param buttons
	 *        The mouse button that was used for the click (subset of
	 *        {@link ClickTarget#getButtons()}.
	 */
	void onClick(ClickTarget target, Set<MouseButton> buttons);

	/**
	 * Whether a click on the given element has an effect.
	 *
	 * <p>
	 * Asked whenever the diagram or a change of it is sent to the client. An element whose handler
	 * answers {@code false} cannot be clicked, see {@link ClickTarget#isActive()}.
	 * </p>
	 *
	 * @param target
	 *        The diagram element offering the click.
	 */
	default boolean isActive(ClickTarget target) {
		return true;
	}

	/**
	 * Checks the further values a script attaches to an element using this handler.
	 *
	 * @param arguments
	 *        The values to become the {@link ClickTarget#getArguments() arguments} of the element,
	 *        {@code null} for none.
	 * @return The values to attach.
	 * @throws RuntimeException
	 *         If the handler cannot use the values, e.g. since it knows no parameter with one of the
	 *         names.
	 */
	default Object checkArguments(Object arguments) {
		return arguments;
	}
}
