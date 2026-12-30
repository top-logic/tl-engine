/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.MetaLabelProvider;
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
 * deleted meanwhile. The labels are those of the moment this is created, since a deleted object has
 * none.
 * </p>
 */
final class InvolvedObjects {

	private final Map<TLObject, String> _labels = new LinkedHashMap<>();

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
		if (value instanceof TLObject object && !_labels.containsKey(object)) {
			_labels.put(object, MetaLabelProvider.INSTANCE.getLabel(object));
		}
	}

	/**
	 * Why the drop cannot be made any more, {@code null} if none of the objects is deleted.
	 */
	ResKey deletedRefusal() {
		String deleted = _labels.entrySet().stream()
			.filter(entry -> DeletedObjects.isDeleted(entry.getKey()))
			.map(Map.Entry::getValue)
			.collect(Collectors.joining(", "));
		return deleted.isEmpty() ? null : I18NConstants.ERROR_DROP_UNRESOLVED__OBJECTS.fill(deleted);
	}

}
