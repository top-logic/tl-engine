/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

import com.top_logic.basic.sql.DBHelper;

/**
 * SQL functions that have implementations on all supported databases.
 * 
 * @see SQLFunction
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public enum SQLFun {

	/**
	 * 1-ary function fetching the minimum of all results of its argument.
	 * 
	 * <p>
	 * In contrast to {@link #least}, this function computes the minimum of all results of its
	 * argument in the result set.
	 * </p>
	 */
	min,

	/**
	 * 1-ary function fetching the minimum of all results of its argument.
	 * 
	 * <p>
	 * In contrast to {@link #greatest}, this function computes the max of all results of its
	 * argument in the result set.
	 * </p>
	 */
	max,

	/**
	 * 1-ary function counting the results of its argument in the result set.
	 * 
	 * <p>
	 * Rows in which the argument is <code>null</code> are not counted. Applied to a column that is
	 * declared not <code>null</code>, this counts all rows of the result set.
	 * </p>
	 */
	count,

	/**
	 * 1-ary function computing the sum of all results of its argument in the result set.
	 *
	 * <p>
	 * Rows in which the argument is <code>null</code> are ignored. The result is <code>null</code>,
	 * if there is no other row.
	 * </p>
	 *
	 * <p>
	 * Some databases compute the sum in the type of the argument and report an overflow, if it does
	 * not fit. An integer argument must therefore be converted to a type that is large enough.
	 * </p>
	 *
	 * @see SQLFactory#cast
	 */
	sum,

	/**
	 * 1-ary function computing the average of all results of its argument in the result set.
	 *
	 * <p>
	 * Rows in which the argument is <code>null</code> are ignored. The result is <code>null</code>,
	 * if there is no other row.
	 * </p>
	 *
	 * <p>
	 * Some databases compute the average of integers as integer, and the number of decimal places
	 * differs. A result that must be the same on all databases is computed from {@link #sum} and
	 * {@link #count}.
	 * </p>
	 */
	avg,

	/**
	 * N-ary function that returns the greatest of its arguments.
	 * 
	 * <p>
	 * In contrast to {@link #max}, this function computes the greatest of its argument in each
	 * result row.
	 * </p>
	 */
	greatest, 
	
	/**
	 * N-ary function that returns the least of its arguments.
	 * 
	 * <p>
	 * In contrast to {@link #min}, this function computes the least of its argument in each result
	 * row.
	 * </p>
	 */
	least,

	/**
	 * Function that returns <code>1</code>, if its argument is
	 * <code>true</code>, <code>0</code> otherwise.
	 */
	isTrue,

	/**
	 * 1-ary function returning the number of Java characters of its text argument.
	 * 
	 * @see DBHelper#fnStringLength(String)
	 */
	stringLength,

	/**
	 * 1-ary function transforming its text argument to a value for an exact test for equality.
	 * 
	 * @see DBHelper#fnExactText(String)
	 */
	exactText;
}
