/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.reveal;

import java.util.List;

import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;

/**
 * A control that addresses parts of its content by a key and can bring one of them into view.
 *
 * <p>
 * Implemented by the containers that display one of their children at a time - a sidebar (keyed by
 * item id), a tab bar (keyed by tab id), a master-detail element (keyed by side), a stack of
 * drilled-down views (keyed by frame position). Whoever wants to display something nested deeply
 * within the display asks each container on the way to reveal the child leading further down.
 * </p>
 */
public interface ChildRevealer {

	/**
	 * Displays the child addressed by the given key, creating it if the container has not displayed
	 * it yet.
	 *
	 * @param key
	 *        The key the container addresses the child by.
	 * @throws ChannelVetoException
	 *         If what is currently displayed holds unsaved changes. The caller asks the user how to
	 *         proceed and retries through
	 *         {@link ChannelVetoException#getContinuation() the veto's continuation}.
	 * @throws IllegalArgumentException
	 *         If the container addresses no child by that key.
	 * @throws com.top_logic.util.error.TopLogicException
	 *         If the container does not offer the child to the current user now, e.g. a navigation
	 *         item whose entry is not drawn; the message tells the user. Nothing is displayed then.
	 */
	void revealChild(String key) throws ChannelVetoException;

	/**
	 * The handlers of the unsaved changes that stand in the way of {@link #revealChild(String)
	 * revealing} the child addressed by the given key.
	 *
	 * <p>
	 * Answers without changing the display, so that whoever has to give up something else before the
	 * child can be revealed - a dialog covering this container - asks the user about everything at
	 * once.
	 * </p>
	 *
	 * @param key
	 *        The key the container addresses the child by.
	 * @return The handlers {@link #revealChild(String)} would refuse with, by default none for a
	 *         container that refuses for no unsaved changes.
	 * @throws com.top_logic.util.error.TopLogicException
	 *         If the container does not offer the child to the current user now, as
	 *         {@link #revealChild(String)} does.
	 */
	default List<? extends StateHandler> dirtyHandlers(String key) {
		return List.of();
	}
}
