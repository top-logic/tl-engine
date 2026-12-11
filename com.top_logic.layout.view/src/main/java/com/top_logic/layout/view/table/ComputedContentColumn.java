/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.table.Column;
import com.top_logic.table.SearchSpec;
import com.top_logic.table.impl.DelegatingColumn;

/**
 * A {@link Column} whose cells show content computed per row.
 *
 * <p>
 * The column of a {@link ColumnProviderService#isComputedContent(ColumnType) type whose cells show
 * content computed per row}: the value of a cell is only the recipe of what the cell shows, and the
 * content exists only once it is computed for the object of the row.
 * </p>
 *
 * <ul>
 * <li>The column takes no part in the free-text {@link SearchSpec search} of its table: a search
 * computes no content, so it asks the column for no value and no text.</li>
 * <li>The rows are not {@link Column#groupable() grouped} by the column: a group would collect the
 * rows sharing a recipe, headed by the recipe, not by anything a cell shows.</li>
 * </ul>
 *
 * @param <R>
 *        The type of the rows of the wrapped column.
 * @param <V>
 *        The type of the values of the wrapped column.
 */
public final class ComputedContentColumn<R, V> extends DelegatingColumn<R, V> {

	/**
	 * Creates a {@link ComputedContentColumn}.
	 *
	 * @param inner
	 *        The column deciding everything but the search and the grouping.
	 */
	public ComputedContentColumn(Column<R, V> inner) {
		super(inner);
	}

	@Override
	public String searchText(R row) {
		return null;
	}

	@Override
	public boolean groupable() {
		return false;
	}

}
