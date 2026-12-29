/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table;

/**
 * The aggregation capability of a {@link Column}: compute a footer/group-total cell over a
 * {@link Group} of rows (sum, average, min, max, count, median, ...).
 *
 * @param <R>
 *        The row business object type.
 * @param <V>
 *        The cell value type.
 */
@FunctionalInterface
public interface Aggregator<R, V> {

	/**
	 * Computes the aggregate cell content for the given group.
	 */
	CellContent over(Group<R> group);

	/**
	 * The aggregate of the given group as an export writes it: a number as {@link Number}, a date as
	 * {@link java.util.Date}, {@code null} for no aggregate.
	 *
	 * <p>
	 * This is to {@link #over(Group)} what {@link Column#exportValue(Object)} is to
	 * {@link Column#renderCell(Object)}. The default is the {@link CellContent#plainText() text} the
	 * aggregate is displayed with. An aggregator whose content has no text or stands for a typed value
	 * overrides this method, otherwise an export leaves its cell empty or writes a number as text.
	 * </p>
	 */
	default Object exportValue(Group<R> group) {
		CellContent content = over(group);
		return content == null ? null : content.plainText();
	}

}
