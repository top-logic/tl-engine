/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.knowledge.service.db2.ResultGroup;
import com.top_logic.model.TLObject;

/**
 * Counts the results of database queries with the same key, without building the results.
 *
 * @see KBQuery#group(Access, EvalContext)
 */
public final class ResultGroups {

	private ResultGroups() {
		// Only static utility methods.
	}

	/**
	 * Groups objects by a key, where the value of a group is its size.
	 *
	 * <p>
	 * The database groups by the content of a column. The key of a group is computed by the key function
	 * from one of its objects. Therefore, it is the same as in memory, including a value that the user must
	 * not see, and groups with the same key are joined.
	 * </p>
	 *
	 * @param objects
	 *        The objects to group.
	 * @param key
	 *        The function computing the key of an object.
	 * @param value
	 *        The function computing the value of a group.
	 * @return The value of each group indexed by its key, in the order of the first objects of the groups.
	 *         <code>null</code>, if the groups must be built instead. Nothing has been evaluated in this
	 *         case.
	 */
	public static Map<Object, Object> sizes(SearchExpression objects, SearchExpression key, SearchExpression value,
			EvalContext definitions) {
		Access attribute = BoundExpression.accessOf(key);
		if (attribute == null || !BoundExpression.isSize(value)) {
			return null;
		}
		List<KBQuery> queries = TableQueries.of(objects);
		if (queries == null) {
			return null;
		}
		SearchExpression keyFunction = key.evalFunction(definitions);
		Map<Object, Long> sizes = new LinkedHashMap<>();
		for (KBQuery query : queries) {
			for (ResultGroup<TLObject> group : query.group(attribute, definitions)) {
				Object groupKey;
				try {
					groupKey = keyFunction.eval(definitions, group.first());
				} catch (ReadDenied ex) {
					// The key depends on a value the user must not read.
					continue;
				}
				sizes.merge(groupKey, Long.valueOf(group.count()), Long::sum);
			}
		}
		Map<Object, Object> result = new LinkedHashMap<>();
		sizes.forEach((groupKey, size) -> result.put(groupKey, SearchExpression.toNumber(size.longValue())));
		return result;
	}

}
