/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.layout.view.form.FunctionFieldModel.Rejection;

/**
 * The inputs rejected in the cells of a table edited in place.
 *
 * <p>
 * A cell lives only until the table builds it again: after a value of another cell was written,
 * after the rows changed, or when the row is scrolled back into view. The rejected input of a cell
 * is therefore remembered by its row and its column, and the next cell displaying the two
 * {@link #follow(String, Object, FunctionFieldModel) takes it up}, wherever the row is displayed
 * then.
 * </p>
 *
 * <p>
 * A rejected input is forgotten as soon as it is corrected or discarded in its cell, when the cell
 * is {@link #forget(String, Object) no longer edited}, and when its row is
 * {@link #retainRows(Function) gone}.
 * </p>
 */
public class CellRejections {

	private final Function<Object, Object> _rowKey;

	/** The rejected inputs by the names of their columns, by the keys of their rows. */
	private final Map<Object, Map<String, Rejection>> _rejections = new HashMap<>();

	/**
	 * Creates {@link CellRejections}.
	 *
	 * @param rowKey
	 *        Computes what identifies a row whose object is replaced when the rows are computed
	 *        again, see {@link RowKeyConfig#getRowKey()}; {@code null} for rows identified by their
	 *        objects. A row without a key is identified by its object as well.
	 */
	public CellRejections(Function<Object, Object> rowKey) {
		_rowKey = rowKey;
	}

	/**
	 * Makes the given field show the input rejected in the cell before, if any, and remembers what
	 * is rejected in the field from now on.
	 *
	 * @param column
	 *        The name of the column of the cell.
	 * @param row
	 *        The row of the cell.
	 * @param model
	 *        The field of the cell, which the user may edit.
	 */
	public void follow(String column, Object row, FunctionFieldModel model) {
		Object key = key(row);
		Rejection rejection = _rejections.getOrDefault(key, Collections.emptyMap()).get(column);
		if (rejection != null) {
			// Nothing can be displayed of a deleted object.
			if (DeletedObjects.withoutDeleted(rejection.value()) == rejection.value()) {
				model.restoreRejection(rejection);
			}
			// The object may hold the rejected value by now.
			update(column, key, model);
		}
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				update(column, key, model);
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// What is rejected stays the same.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				update(column, key, model);
			}
		});
	}

	/**
	 * Forgets the input rejected in the given cell, which the user may not edit any more.
	 *
	 * @param column
	 *        The name of the column of the cell.
	 * @param row
	 *        The row of the cell.
	 */
	public void forget(String column, Object row) {
		if (!_rejections.isEmpty()) {
			put(column, key(row), null);
		}
	}

	/**
	 * Forgets the inputs rejected in rows that are gone.
	 *
	 * <p>
	 * To be called when the rows of the table changed. A row that is only filtered out or out of
	 * view is not gone. The row of a deleted object always is.
	 * </p>
	 *
	 * @param existing
	 *        Computes which of the given {@link #key(Object) row keys} rows of the table have. Not
	 *        called while nothing is rejected.
	 */
	public void retainRows(Function<Set<Object>, Set<Object>> existing) {
		_rejections.keySet().removeIf(DeletedObjects::isDeleted);
		if (!_rejections.isEmpty()) {
			_rejections.keySet().retainAll(existing.apply(Set.copyOf(_rejections.keySet())));
		}
	}

	/**
	 * Whether no input is remembered.
	 */
	public boolean isEmpty() {
		return _rejections.isEmpty();
	}

	/**
	 * What identifies the given row.
	 */
	public Object key(Object row) {
		Object key = _rowKey == null ? null : _rowKey.apply(row);
		return key == null ? row : key;
	}

	private void update(String column, Object key, FunctionFieldModel model) {
		put(column, key, model.getRejection());
	}

	private void put(String column, Object key, Rejection rejection) {
		if (rejection != null) {
			_rejections.computeIfAbsent(key, x -> new HashMap<>()).put(column, rejection);
			return;
		}
		Map<String, Rejection> ofRow = _rejections.get(key);
		if (ofRow != null) {
			ofRow.remove(column);
			if (ofRow.isEmpty()) {
				_rejections.remove(key);
			}
		}
	}

}
