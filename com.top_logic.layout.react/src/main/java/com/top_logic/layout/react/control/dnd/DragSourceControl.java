/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.List;

import com.top_logic.layout.react.control.ReactControl;

/**
 * A {@link ReactControl} whose rows can be dragged out of it.
 *
 * <p>
 * A drag payload carries the id of the control the drag started in plus the client-side keys of the
 * dragged rows — never the objects themselves. The control the drag started in is therefore the
 * only one that can say what was dragged, and it says it here: the receiving {@link DropTarget}
 * gets {@link DraggedObject}s - business objects and the paths they were displayed at -, and the wire
 * stays free of anything a client could forge into a different object.
 * </p>
 *
 * @see DropTarget
 */
public interface DragSourceControl {

	/**
	 * Whether objects may be dragged out of this control at all.
	 *
	 * <p>
	 * A drop from a control that has dragging switched off is refused, whatever it names.
	 * </p>
	 */
	boolean isDragEnabled();

	/**
	 * The kind of the drags out of this control, {@code null} for a drag without a kind.
	 *
	 * <p>
	 * The kind classifies what a drag carries, and a {@link DropTarget} accepts a drop by it (see
	 * {@link DropTarget#acceptedKinds()}). It is an application-level name, compared literally, so a
	 * source and a target must agree on its spelling. A drag without a kind is accepted only by a
	 * target accepting {@link AcceptedKinds#ANY any} drag.
	 * </p>
	 */
	String dragKind();

	/**
	 * Whether the given object may be dragged out of this control.
	 *
	 * <p>
	 * A drag that includes an object refused here is refused as a whole: the drop is answered with
	 * an error rather than applied to the remaining objects, so the user never sees a drop that
	 * silently did only part of what was dragged.
	 * </p>
	 *
	 * @param object
	 *        The {@link DraggedObject#object() object} of an item {@link #dragObjects(List)} or
	 *        {@link #dragSelection()} resolved.
	 * @return Whether the object may be dragged; every object may be by default.
	 */
	default boolean isDraggable(Object object) {
		return true;
	}

	/**
	 * The items the given row keys designate.
	 *
	 * @param keys
	 *        The client-side row keys of the drag payload.
	 * @return The designated items, in the order the keys were given. A key designating
	 *         no row contributes nothing, so the result is shorter than {@code keys} when the
	 *         control has moved on since the drag started.
	 */
	List<DraggedObject> dragObjects(List<String> keys);

	/**
	 * The items of this control's current selection.
	 *
	 * <p>
	 * Dragging a selected row drags the whole selection. The selection is read here rather than
	 * taken from the payload: a virtualized control renders only a window of its rows, so the client
	 * cannot enumerate a selection reaching beyond it.
	 * </p>
	 *
	 * @return The selected items, in display order.
	 */
	List<DraggedObject> dragSelection();

}
