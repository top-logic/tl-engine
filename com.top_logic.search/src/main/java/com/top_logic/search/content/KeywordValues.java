/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.content;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.search.ObjectIds;

/**
 * The keyword values of a value, as the index stores them and a search filters by them.
 */
public final class KeywordValues {

	private KeywordValues() {
		// Static utility.
	}

	/**
	 * The keyword values of the given value: an object by its identifier, an enumeration value by
	 * its name, anything else by its text; nested collections are flattened.
	 */
	public static List<String> of(Object value) {
		Set<String> result = new LinkedHashSet<>();
		add(result, value);
		return List.copyOf(result);
	}

	private static void add(Set<String> result, Object value) {
		if (value == null) {
			return;
		}
		if (value instanceof Collection<?> many) {
			for (Object element : many) {
				add(result, element);
			}
		} else if (value instanceof TLClassifier classifier) {
			result.add(classifier.getName());
		} else if (value instanceof TLObject object) {
			String id = ObjectIds.idOf(object);
			if (id != null) {
				result.add(id);
			}
		} else {
			result.add(String.valueOf(value));
		}
	}

}
