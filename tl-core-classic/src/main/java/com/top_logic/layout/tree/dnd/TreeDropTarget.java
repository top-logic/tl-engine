/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.tree.dnd;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import com.top_logic.layout.tree.TreeData;
import com.top_logic.layout.tree.dnd.TreeDropEvent.Position;
import com.top_logic.mig.html.HTMLConstants;

/**
 * Behavior that implements reactions on a drop operation over a tree.
 * 
 * @see TreeData#getDropTargets()
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface TreeDropTarget {

	/**
	 * Kind of drop operation possible in a {@link TreeDropTarget}.
	 * 
	 * @see TreeDropTarget#getDropType()
	 */
	enum DropType {
		/**
		 * A drop is specified as "before", "after", or "within" a {@link TreeDropEvent#getRefNode()
		 * reference node}.
		 * 
		 * @see TreeDropEvent#getPos()
		 */
		ORDERED {
			@Override
			public boolean accepts(TreeDropEvent event) {
				return event.getPos() != Position.ONTO;
			}
		},

		/**
		 * A drop is only possible "within" a {@link TreeDropEvent#getRefNode() reference node}.
		 */
		CHILD {
			@Override
			public boolean accepts(TreeDropEvent event) {
				Position pos = event.getPos();
				return pos == Position.ONTO || pos == Position.WITHIN;
			}
		},

		;

		/**
		 * Whether the position of the given event describes a drop of this type.
		 * 
		 * <p>
		 * A tree may have {@link TreeDropTarget}s of different types. A drop event is only passed
		 * to those targets, whose type accepts the event's position.
		 * </p>
		 */
		public abstract boolean accepts(TreeDropEvent event);
	}

	/**
	 * HTML data attribute that transports the {@link #getDropType()}s of all drop targets of a
	 * tree to the client.
	 * 
	 * <p>
	 * The value is a space separated list of {@link DropType} names.
	 * </p>
	 */
	String TL_DROPTYPE_ATTR = HTMLConstants.DATA_ATTRIBUTE_PREFIX + "droptype";

	/**
	 * The {@link DropType}, this {@link TreeDropTarget} can interpret.
	 * 
	 * @see #TL_DROPTYPE_ATTR
	 */
	default DropType getDropType() {
		return DropType.ORDERED;
	}

	/**
	 * Whether drop is possible over the given target.
	 * 
	 * @param model
	 *        The potential target {@link TreeData}.
	 */
	default boolean dropEnabled(TreeData model) {
		return true;
	}

	/**
	 * Announces a drop operation on a tree.
	 * 
	 * @param event
	 *        Information further describing the drop details.
	 * 
	 * @see TreeDropEvent#getTarget()
	 */
	void handleDrop(TreeDropEvent event);

	/**
	 * Checking if a drop at the current position can be performed.
	 * 
	 * @param event
	 *        Information further describing the drop details.
	 * 
	 * @see TreeDropEvent#getTarget()
	 */
	default boolean canDrop(TreeDropEvent event) {
		return true;
	}

	/**
	 * The target that handles the given drop: the first one whose {@link #getDropType() type}
	 * accepts the position of the drop and that {@link #canDrop(TreeDropEvent) can perform} it.
	 *
	 * @param targets
	 *        The drop targets of the tree in which the drop happens.
	 * @return The target, or empty if the drop is not possible.
	 */
	static Optional<TreeDropTarget> select(List<TreeDropTarget> targets, TreeDropEvent event) {
		return select(targets, type -> type.accepts(event), target -> target.canDrop(event));
	}

	/**
	 * The first of the given targets that has an accepted type and can perform the drop.
	 *
	 * @param targets
	 *        The drop targets of the tree in which the drop happens.
	 * @param acceptedType
	 *        Whether the drop is a drop of the given type.
	 * @param canDrop
	 *        Whether a target of an accepted type can perform the drop.
	 * @return The target, or empty if the drop is not possible.
	 */
	static Optional<TreeDropTarget> select(List<TreeDropTarget> targets, Predicate<DropType> acceptedType,
			Predicate<? super TreeDropTarget> canDrop) {
		return targets.stream()
			.filter(target -> acceptedType.test(target.getDropType()))
			.filter(canDrop)
			.findFirst();
	}

}
