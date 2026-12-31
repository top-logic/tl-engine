/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.view.channel.DeletedObjects;

/**
 * The objects a drop is about: the dragged ones with the {@link DraggedObject#path() paths} they
 * were dragged from, and those its location refers to, with its
 * {@link DropLocation#arguments() further values}.
 *
 * <p>
 * A drop that waits for an answer of the user remembers them to find out whether one of them is
 * deleted meanwhile.
 * </p>
 */
final class InvolvedObjects {

	/** The objects, and collections of them. */
	private final List<Object> _objects = new ArrayList<>();

	/**
	 * Creates the {@link InvolvedObjects} of a drop.
	 *
	 * @param items
	 *        The dragged objects.
	 * @param location
	 *        Where they are dropped.
	 */
	InvolvedObjects(List<DraggedObject> items, DropLocation location) {
		for (DraggedObject item : items) {
			_objects.addAll(item.path());
		}
		for (DropReference reference : DropReference.ALL) {
			_objects.add(reference.value().apply(location));
		}
		_objects.addAll(location.arguments().values());
	}

	/**
	 * Why the drop cannot be made any more, {@code null} if none of the objects is deleted.
	 */
	ResKey deletedRefusal() {
		return _objects.stream().anyMatch(value -> DeletedObjects.withoutDeleted(value) != value)
			? I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE
			: null;
	}

}
