/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.tree;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;

/**
 * Typed arguments of the {@link ReactTreeControl} select command: which tree node to select and the
 * modifier keys that turn the gesture into a toggle or range selection.
 *
 * <p>
 * The {@link Label} doubles as the {@link com.top_logic.layout.form.values.edit.ConfigLabelProvider}
 * template that renders a recorded step for humans. The node is given by the id the tree displays
 * it under, which a recorded step carries as the business key of the node's object, see
 * {@link DisplayedObjectId}.
 * </p>
 */
@Label("Select node '{nodeId}'")
public interface SelectNodeArguments extends ReactCommand {

	/** @see #getNodeId() */
	String NODE_ID = "nodeId";

	/** @see #isCtrlKey() */
	String CTRL_KEY = "ctrlKey";

	/** @see #isShiftKey() */
	String SHIFT_KEY = "shiftKey";

	/** @see #isCursorMove() */
	String CURSOR_MOVE = "cursorMove";

	/**
	 * The id of the tree node to select, as the tree published it in its
	 * {@link ReactTreeControl#NODES}.
	 */
	@Name(NODE_ID)
	@Mandatory
	@DisplayedObjectId
	String getNodeId();

	/**
	 * Whether to toggle the node's selection (multi-select), as a {@code Ctrl}-click does.
	 */
	@Name(CTRL_KEY)
	boolean isCtrlKey();

	/**
	 * Whether to extend the selection as a range from the anchor (multi-select), as a
	 * {@code Shift}-click does.
	 */
	@Name(SHIFT_KEY)
	boolean isShiftKey();

	/**
	 * Whether the selection follows the keyboard cursor that moved to the node, instead of a click.
	 *
	 * <p>
	 * It makes a difference for a node that cannot be selected: a click on it leaves the selection as
	 * it is, while the selection following the cursor there becomes empty - or, with
	 * {@link #isShiftKey()}, the range up to the node without the node itself.
	 * </p>
	 *
	 * <p>
	 * With {@link #isShiftKey()}, the range from the anchor up to the node becomes the whole
	 * selection, so it grows and shrinks with the cursor, while a click adds its range to the
	 * selection.
	 * </p>
	 */
	@Name(CURSOR_MOVE)
	boolean isCursorMove();

}
