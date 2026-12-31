/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Set;

import com.top_logic.dob.meta.MOClass;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.model.TLClass;

/**
 * The instances of a type stored in a single table.
 *
 * @param classType
 *        The type all instances are compatible with.
 * @param table
 *        The table storing the instances.
 * @param types
 *        The concrete types of the instances in the table.
 *
 * @see KBQuery#getInstances()
 */
public record TableInstances(TLClass classType, MOClass table, Set<TLClass> types) {

	/**
	 * The database query for these instances.
	 */
	public SetExpression query() {
		return AttributeOperations.tableQuery(table, types);
	}

}
