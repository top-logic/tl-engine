/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * An item dragged out of a {@link DragSourceControl}: its business object together with the place it
 * was dragged from.
 *
 * <p>
 * A tree may display the same object at several places. The {@link #path() path} tells them apart: it
 * names the objects the user saw the dragged one below.
 * </p>
 *
 * @param path
 *        The business objects from the topmost displayed item down to the dragged one, which is the
 *        last element. Never empty. The path of an item of a control that displays no tree, and that
 *        of a file dragged from outside the browser, consists of the object alone. A root the control
 *        does not display is not part of the path.
 */
public record DraggedObject(List<?> path) {

	/**
	 * Creates a {@link DraggedObject}.
	 */
	public DraggedObject {
		if (path.isEmpty()) {
			throw new IllegalArgumentException("The path of a dragged object ends with that object.");
		}
		path = Collections.unmodifiableList(new ArrayList<>(path));
	}

	/**
	 * The given object dragged from a place without a tree: out of a control that displays none, or a
	 * file from outside the browser.
	 */
	public static DraggedObject withoutTree(Object object) {
		return new DraggedObject(Collections.singletonList(object));
	}

	/**
	 * The given objects dragged out of a control that displays no tree, in the given order.
	 */
	public static List<DraggedObject> allWithoutTree(Collection<?> objects) {
		List<DraggedObject> result = new ArrayList<>(objects.size());
		for (Object object : objects) {
			result.add(withoutTree(object));
		}
		return result;
	}

	/**
	 * The dragged business object.
	 */
	public Object object() {
		return path.get(path.size() - 1);
	}

	/**
	 * The {@link #object() objects} of the given items, in their order.
	 */
	public static List<?> objects(List<DraggedObject> dragged) {
		return dragged.stream().map(DraggedObject::object).toList();
	}

	/**
	 * The {@link #path() paths} of the given items, in their order.
	 */
	public static List<List<?>> paths(List<DraggedObject> dragged) {
		List<List<?>> result = new ArrayList<>(dragged.size());
		for (DraggedObject item : dragged) {
			result.add(item.path());
		}
		return result;
	}

}
