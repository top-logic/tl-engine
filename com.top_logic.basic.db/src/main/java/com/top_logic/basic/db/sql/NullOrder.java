/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.db.sql;

/**
 * Position of the rows without a value in an {@link SQLOrder}.
 * 
 * @see SQLOrder#getNullOrder()
 */
public enum NullOrder {

	/**
	 * The database decides. The position differs between databases and depends on
	 * {@link SQLOrder#isDescending() the direction}.
	 */
	UNSPECIFIED,

	/**
	 * Rows without a value are before all others, regardless of
	 * {@link SQLOrder#isDescending() the direction}.
	 */
	FIRST,

	/**
	 * Rows without a value are after all others, regardless of
	 * {@link SQLOrder#isDescending() the direction}.
	 */
	LAST;

}
