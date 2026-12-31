/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import java.util.Collections;
import java.util.List;

import com.top_logic.basic.sql.ConnectionPool;

/**
 * SQL SELECT statement.
 * 
 * @see SQLQuery
 * 
 * @author <a href=mailto:bhu@top-logic.com>bhu</a>
 */
public class SQLSelect extends AbstractSQLStatement implements SQLSelectionStatement {

	private boolean distinct;
	
	private SQLTableReference tableReference;

	private List<SQLColumnDefinition> columns;

	private SQLExpression where;

	private List<SQLExpression> _groupBy = Collections.emptyList();

	private List<SQLOrder> orderBy;

	private SQLLimit _limit;

	private boolean _forUpdate;

	SQLSelect(boolean distinct, List<SQLColumnDefinition> columns, SQLTableReference tableReference, SQLExpression where, List<SQLOrder> orderBy, SQLLimit limit) {
		assert columns != null;
		assert tableReference != null;
		assert where != null;
		assert orderBy != null;
		
		this.distinct = distinct;
		this.columns = columns;
		this.tableReference = tableReference;
		this.where = where;
		this.orderBy = orderBy;
		this._limit = limit;
	}

	/**
	 * Whether duplicate result rows are eliminated.
	 */
	public boolean isDistinct() {
		return distinct;
	}
	
	/** @see #isDistinct() */
	public void setDistinct(boolean distinct) {
		this.distinct = distinct;
	}

	/**
	 * The table to select from.
	 */
	public SQLTableReference getTableReference() {
		return tableReference;
	}
	
	@Override
	public SQLTable getInitialTable() {
		return getTableReference().getInitialTable();
	}

	/**
	 * Setter for {@link #getTableReference()}.
	 */
	public void setTableReference(SQLTableReference tableReference) {
		assert tableReference != null;
		this.tableReference = tableReference;
	}
	
	/**
	 * The condition the selected rows must match.
	 */
	public SQLExpression getWhere() {
		return where;
	}

	/**
	 * Setter for {@link #getWhere()}.
	 */
	public void setWhere(SQLExpression where) {
		assert where != null;
		this.where = where;
	}

	/**
	 * The expressions whose values form the groups of the selected rows.
	 *
	 * <p>
	 * If the list is not empty, the statement has one result row for each combination of values of
	 * these expressions. An aggregation in {@link #getColumns()}, e.g. {@link SQLFun#count}, is
	 * computed for each group. All other columns must be one of these expressions. The value
	 * <code>null</code> forms a group of its own.
	 * </p>
	 */
	public List<SQLExpression> getGroupBy() {
		return _groupBy;
	}

	/** @see #getGroupBy() */
	public void setGroupBy(List<SQLExpression> groupBy) {
		assert groupBy != null;
		_groupBy = groupBy;
	}

	/**
	 * The order of the result rows.
	 */
	public List<SQLOrder> getOrderBy() {
		return orderBy;
	}

	/** @see #getOrderBy() */
	public void setOrderBy(List<SQLOrder> orderBy) {
		assert orderBy != null;
		this.orderBy = orderBy;
	}

	/**
	 * Returns the limitation of the result of this select.
	 */
	public SQLLimit getLimit() {
		return _limit;
	}

	/**
	 * Sets {@link #getLimit()}
	 */
	public void setLimit(SQLLimit limit) {
		this._limit = limit;
	}

	/**
	 * The columns of the result.
	 */
	public List<SQLColumnDefinition> getColumns() {
		return columns;
	}
	
	/** @see #getColumns() */
	public void setColumns(List<SQLColumnDefinition> columns) {
		assert columns != null;
		this.columns = columns;
	}

	/**
	 * Whether the selected rows are locked until the end of the transaction.
	 * 
	 * <p>
	 * Another transaction that selects one of these rows for update waits until the lock is released.
	 * Transactions that only read the rows do not wait.
	 * </p>
	 * 
	 * <p>
	 * The statement must select from a single table and must be executed on a
	 * {@link ConnectionPool#borrowWriteConnection() write connection}.
	 * </p>
	 */
	public boolean isForUpdate() {
		return _forUpdate;
	}

	/**
	 * @see #isForUpdate()
	 */
	public void setForUpdate(boolean value) {
		_forUpdate = value;
	}

	/**
	 * Call-chaining variant of {@link #setForUpdate(boolean)}
	 */
	public SQLStatement forUpdate() {
		setForUpdate(true);
		return this;
	}

	@Override
	public <R, A> R visit(SQLVisitor<R,A> v, A arg) {
		return v.visitSQLSelect(this, arg);
	}

}
