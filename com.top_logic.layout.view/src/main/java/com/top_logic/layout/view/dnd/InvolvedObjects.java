/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.model.TLObject;

/**
 * The objects a drop is about: the dragged ones with the {@link DraggedObject#path() paths} they
 * were dragged from, and those its location refers to.
 *
 * <p>
 * A drop that waits for an answer of the user remembers them to find out whether one of them is
 * deleted meanwhile.
 * </p>
 */
final class InvolvedObjects {

	private final Set<TLObject> _objects = new HashSet<>();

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
			item.path().forEach(this::add);
		}
		for (DropReference reference : DropReference.ALL) {
			add(reference.value().apply(location));
		}
	}

	private void add(Object value) {
		if (value instanceof TLObject object) {
			_objects.add(object);
		}
	}

	/**
	 * Why the drop cannot be made any more, {@code null} if none of the objects is deleted.
	 */
	ResKey deletedRefusal() {
		return _objects.stream().anyMatch(DeletedObjects::isDeleted) ? I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE
			: null;
	}

}
