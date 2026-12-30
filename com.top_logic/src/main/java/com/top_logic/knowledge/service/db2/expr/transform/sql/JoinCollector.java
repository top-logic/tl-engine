/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform.sql;

import java.util.function.Supplier;

import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLTableReference;

/**
 * Hook interface for splitting {@link SQLBuilder} and {@link ExpressionEvaluator}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
interface JoinCollector {

	/**
	 * Adds the given table to the tables of the currently built <code>SELECT</code>.
	 * 
	 * @param setJoin
	 *        The table to add.
	 * @param condition
	 *        The join condition.
	 */
	void addLeftJoin(SQLTableReference setJoin, SQLExpression condition);

	/**
	 * Builds a sub-query that starts with the given table.
	 * 
	 * @param setJoin
	 *        The initial table of the sub-query.
	 * @param conditionBuilder
	 *        Creates the condition of the sub-query. Tables added with
	 *        {@link #addLeftJoin(SQLTableReference, SQLExpression)} while the condition is created
	 *        belong to the sub-query.
	 * @return Test, whether the given table has a row that matches the created condition.
	 */
	SQLExpression createExists(SQLTableReference setJoin, Supplier<SQLExpression> conditionBuilder);

}
