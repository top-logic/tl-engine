/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Keeps the selection of a table on its rows across an update replacing the row objects, by the
 * {@link RowKeyConfig#getRowKey() keys} of the rows.
 */
public final class RowKeys {

	private RowKeys() {
		// Static utilities only.
	}

	/**
	 * Replaces every selected row that is not among the given rows by the row of the same key.
	 *
	 * <p>
	 * To be called after the rows of the table were replaced and before the table takes up its new
	 * rows: the selection channel then names the new rows, which the table displays as selected.
	 * A selected row without a new row of the same key is left in the selection, so that the
	 * table's refresh drops it as a vanished row.
	 * </p>
	 *
	 * @param selection
	 *        The selection channel of the table: one row, a collection of rows, or
	 *        <code>null</code>.
	 * @param rows
	 *        The new rows of the table.
	 * @param rowKey
	 *        The function computing the key of a row.
	 */
	public static void follow(ViewChannel selection, Collection<?> rows, Function<Object, Object> rowKey) {
		Object value = selection.get();
		if (value == null) {
			return;
		}
		Collection<?> selected = value instanceof Collection<?> several ? several : List.of(value);
		Collection<Object> followed = followed(selected, rows, rowKey);
		if (followed == null) {
			return;
		}
		if (value instanceof Collection<?>) {
			selection.set(followed);
		} else {
			selection.set(followed.iterator().next());
		}
	}

	/**
	 * Same as {@link #follow(ViewChannel, Collection, Function)} for a table without a selection
	 * channel, whose selection is known to the table alone.
	 *
	 * @param table
	 *        The table, whose {@link TableViewControl#getSelectedKeys() selected keys} are the row
	 *        objects.
	 * @param rows
	 *        The new rows of the table.
	 * @param rowKey
	 *        The function computing the key of a row.
	 */
	public static void follow(TableViewControl<?> table, Collection<?> rows, Function<Object, Object> rowKey) {
		Collection<Object> followed = followed(table.getSelectedKeys(), rows, rowKey);
		if (followed != null) {
			table.selectRows(followed);
		}
	}

	/**
	 * The given selected rows, each one that is not among the given rows replaced by the row of the
	 * same key, if there is one.
	 *
	 * @return The rows to select in place of the given ones, or {@code null} if none is replaced.
	 */
	private static Collection<Object> followed(Collection<?> selected, Collection<?> rows,
			Function<Object, Object> rowKey) {
		if (selected.isEmpty()) {
			return null;
		}
		Set<Object> current = new HashSet<>(rows);
		Map<Object, Object> byKey = null;
		Set<Object> result = new LinkedHashSet<>();
		boolean replaced = false;
		for (Object row : selected) {
			if (current.contains(row)) {
				result.add(row);
				continue;
			}
			if (byKey == null) {
				byKey = new HashMap<>();
				for (Object candidate : rows) {
					Object key = rowKey.apply(candidate);
					if (key != null) {
						byKey.putIfAbsent(key, candidate);
					}
				}
			}
			Object key = rowKey.apply(row);
			Object fresh = key == null ? null : byKey.get(key);
			if (fresh != null) {
				result.add(fresh);
				replaced = true;
			} else {
				result.add(row);
			}
		}
		return replaced ? result : null;
	}

}
