/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.identity.DisplayedObjectId;

/**
 * Typed arguments naming the place within the receiving control a drop is made at: the item of the
 * control, the {@link DropZone zone} of it, and the {@link DropPoint point}.
 *
 * <p>
 * The receiving control resolves them into a {@link DropPlace}. What is dropped there is told by the
 * drop itself: dragged objects by the {@link DropArguments}, files by the content of the upload, see
 * {@link FileDropEvent}.
 * </p>
 */
public interface DropPlaceArguments extends ReactCommand {

	/** @see #getTargetKey() */
	String TARGET_KEY = "targetKey";

	/** @see #getZone() */
	String ZONE = "zone";

	/** @see #getRegion() */
	String REGION = "region";

	/** @see #getX() */
	String X = "x";

	/** @see #getY() */
	String Y = "y";

	/**
	 * The id of the item of the receiving control the drop was made on - a row of a table, a node
	 * of a tree, a card or a column of a data grid -, absent when it was made beside the items.
	 */
	@Name(TARGET_KEY)
	@Nullable
	@DisplayedObjectId
	String getTargetKey();

	/**
	 * Where within the target row the drop was made, absent for a drop beside the rows.
	 *
	 * @implNote One of the names {@link DropZone#wireName()} transmits a zone under.
	 */
	@Name(ZONE)
	String getZone();

	/**
	 * The id of the part of the control's surface a drop beside the items was made on, absent where
	 * the control tells no parts apart.
	 *
	 * <p>
	 * The drop is made on the control as a whole; the part only contributes the
	 * {@link DropLocation#arguments() further values} the control attaches to it.
	 * </p>
	 */
	@Name(REGION)
	@Nullable
	@DisplayedObjectId
	String getRegion();

	/**
	 * The horizontal coordinate of the point the drop was made at, absent where the receiving
	 * control reports no point.
	 *
	 * <p>
	 * A control displaying its items on a surface reports the point in the coordinate system of the
	 * target: relative to the upper left corner of the item dropped on, or to the origin of the
	 * surface for a drop beside the items, in the units of the surface. A point is reported with
	 * both coordinates or not at all.
	 * </p>
	 *
	 * @see DropPoint
	 */
	@Name(X)
	@Nullable
	Double getX();

	/**
	 * The vertical coordinate of the point the drop was made at, absent where the receiving control
	 * reports no point.
	 *
	 * @see #getX()
	 */
	@Name(Y)
	@Nullable
	Double getY();

}
