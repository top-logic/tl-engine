/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.query;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;

/**
 * The rights of the reader a search answers: which objects and which of their attributes the reader
 * may read.
 *
 * <p>
 * {@link #forAccount(Person)} answers the rights the application's model security grants an account.
 * A caller with a narrower notion of its reader passes its own implementation.
 * </p>
 */
public interface SearchSecurity {

	/**
	 * Whether the reader may read the given object.
	 */
	boolean canRead(TLObject object);

	/**
	 * Whether the reader may read the given attribute of the given object.
	 */
	boolean canRead(TLObject object, TLStructuredTypePart attribute);

	/**
	 * The objects of the given ones the reader may read, in their order.
	 */
	default <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
		List<T> result = new ArrayList<>(objects.size());
		for (T object : objects) {
			if (canRead(object)) {
				result.add(object);
			}
		}
		return result;
	}

	/**
	 * The rights the application's model security ({@link ModelAccessRights}) grants the given
	 * account.
	 *
	 * @param account
	 *        The reader. Without an account, nothing is readable.
	 */
	static SearchSecurity forAccount(Person account) {
		return new ModelAccessSearchSecurity(account, ModelAccessRights.getInstance());
	}

}
