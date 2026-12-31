/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import com.top_logic.knowledge.search.RevisionQuery;

/**
 * Objects of a query result that have the same value.
 *
 * @param first
 *        The object with the smallest identifier.
 * @param count
 *        The number of objects.
 *
 * @see DBKnowledgeBase#group(RevisionQuery)
 */
public record ResultGroup<E>(E first, long count) {
	// Pure value holder.
}
