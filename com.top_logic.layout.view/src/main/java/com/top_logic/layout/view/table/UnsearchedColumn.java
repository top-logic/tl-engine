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
 * A {@link Column} taking no part in the free-text {@link SearchSpec search} of its table.
 *
 * <p>
 * The column of a {@link ColumnProviderService#isComputedContent(ColumnType)
 * type whose cells show content computed per row}: the text of such a cell exists only once the
 * content is computed, and a search computes no content. The search asks the column for no value
 * and no text.
 * </p>
 *
 * @param <V>
 *        The type of the values of the wrapped column.
 */
final class UnsearchedColumn<V> extends DelegatingColumn<Object, V> {

	/**
	 * Creates an {@link UnsearchedColumn}.
	 *
	 * @param inner
	 *        The column deciding everything but the search.
	 */
	UnsearchedColumn(Column<Object, V> inner) {
		super(inner);
	}

	@Override
	public String searchText(Object row) {
		return null;
	}

}
