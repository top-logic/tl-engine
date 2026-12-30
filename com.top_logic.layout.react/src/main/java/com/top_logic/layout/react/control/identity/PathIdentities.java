/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.identity;

import java.util.List;

import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.scripting.recorder.ref.ModelName;

/**
 * {@link ObjectIdentities} of a control whose items may form a tree, in which the same object can be
 * displayed at several places.
 *
 * <p>
 * An item is named by the key of its object, which designates the first item displaying that object.
 * An item displaying an object that another item displays before it is named by the key of its path
 * instead: the list of the objects from the topmost displayed item down to the item itself. So a
 * recorded command acts on the item the user operated, not on another one of the same object.
 * </p>
 */
public abstract class PathIdentities implements ObjectIdentities {

	/**
	 * The objects from the topmost displayed item down to the item with the given id.
	 *
	 * @param id
	 *        The id of a displayed item.
	 */
	protected abstract List<?> pathOf(String id);

	/**
	 * The id of the first displayed item with the given path, {@code null} if there is none.
	 *
	 * @see #pathOf(String)
	 */
	protected abstract String idOfPath(List<?> path);

	@Override
	public ModelName keyOf(String id) {
		Object object = objectOf(id);
		if (object != null && !id.equals(idOf(object))) {
			List<?> path = pathOf(id);
			if (path.size() > 1) {
				ModelName key = ScriptingModelKey.name(keyContext(), path);
				if (key != null) {
					return key;
				}
			}
		}
		return ObjectIdentities.super.keyOf(id);
	}

	@Override
	public String idOfKey(ModelName key) {
		Object located = ScriptingModelKey.locate(keyContext(), key);
		if (located == null) {
			return null;
		}
		String id = idOf(located);
		if (id == null && located instanceof List<?> path) {
			return idOfPath(path);
		}
		return id;
	}

}
