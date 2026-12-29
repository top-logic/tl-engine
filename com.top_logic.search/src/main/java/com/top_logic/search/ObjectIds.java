/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.model.TLObject;

/**
 * The identifiers the index stores for the application's objects, and the way back to the object.
 */
public final class ObjectIds {

	private ObjectIds() {
		// Static utility.
	}

	/**
	 * The identifier of the given object, or <code>null</code> for an object that has none.
	 *
	 * @param object
	 *        Any object, including <code>null</code>.
	 * @return The external form of the object's key, e.g. {@code "GenericObject:5371"}.
	 */
	public static String idOf(TLObject object) {
		ObjectKey key = object == null ? null : object.tId();
		return key == null ? null : key.asString();
	}

	/**
	 * The object with the given identifier.
	 *
	 * @param kb
	 *        The knowledge base the object lives in.
	 * @param id
	 *        An identifier as {@link #idOf(TLObject)} answers it.
	 * @return The object, or <code>null</code> when the identifier names none.
	 */
	public static TLObject resolve(KnowledgeBase kb, String id) {
		if (id == null) {
			return null;
		}
		ObjectKey key;
		try {
			key = ObjectKey.fromStringObjectKey(kb.getMORepository(), id);
		} catch (UnknownTypeException | IllegalArgumentException ex) {
			return null;
		}
		KnowledgeItem item = kb.resolveObjectKey(key);
		return item == null || !item.isAlive() ? null : item.getWrapper();
	}

}
