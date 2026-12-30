/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

/**
 * SQL test, if a sub-query has at least one result row.
 * 
 * <p>
 * The {@link #getSelect() sub-query} may refer to the tables of the surrounding statement. Therefore,
 * its table aliases must be different from those of the surrounding statement.
 * </p>
 * 
 * <p>
 * In contrast to other SQL tests, the result is never <code>null</code>. The negation is therefore
 * fulfilled, exactly if the sub-query has no result row.
 * </p>
 * 
 * @see SQLFactory#exists(SQLSelect)
 */
public class SQLExists extends AbstractSQLExpression {

	private SQLSelect _select;

	/**
	 * Creates a {@link SQLExists}.
	 * 
	 * @param select
	 *        See {@link #getSelect()}.
	 */
	SQLExists(SQLSelect select) {
		_select = select;
	}

	/**
	 * The sub-query to test for results.
	 */
	public SQLSelect getSelect() {
		return _select;
	}

	/** @see #getSelect() */
	public void setSelect(SQLSelect select) {
		_select = select;
	}

	@Override
	public <R, A> R visit(SQLVisitor<R, A> v, A arg) {
		return v.visitSQLExists(this, arg);
	}

}
