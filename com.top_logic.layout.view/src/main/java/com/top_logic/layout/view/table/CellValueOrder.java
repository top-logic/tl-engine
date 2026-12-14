/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Collection;
import java.util.Comparator;

import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.SelectControlProvider;

/**
 * Arranges the values of the cells of a column as the cell displays them, for everything that stands
 * for the cell: its text, by which the column is searched, sorted and filtered, its exported value,
 * and a display declared by the column.
 *
 * <p>
 * The order is the one of {@link FieldControlService#valueOrder(ColumnType)}, applied by
 * {@link ValueOrder#sorted(Collection, Comparator)}. It is determined when the first cell holding
 * several values is arranged.
 * </p>
 */
class CellValueOrder {

	private final ColumnType _type;

	private final LabelProvider _labels;

	private Comparator<?> _order;

	private boolean _orderKnown;

	/**
	 * Creates a {@link CellValueOrder}.
	 *
	 * @param type
	 *        What the column's values are.
	 * @param labels
	 *        The labels a display declared by the column shows the values with, {@code null} for a
	 *        column displaying its values as their type does.
	 */
	CellValueOrder(ColumnType type, LabelProvider labels) {
		_type = type;
		_labels = labels;
	}

	/**
	 * The given cell value, with the values of a cell holding several of them in the order they are
	 * displayed in.
	 *
	 * <p>
	 * A collection containing a value the user may not read is left as it is, as its cell displays
	 * it, see {@link ColumnProviderService#hasUnreadable(Object)}.
	 * </p>
	 */
	Object arranged(Object cellValue) {
		if (!_type.multiple() || !(cellValue instanceof Collection<?> values) || values.size() <= 1
			|| ColumnProviderService.hasUnreadable(values)) {
			return cellValue;
		}
		Comparator<?> order = order();
		return order == null ? cellValue : ValueOrder.sorted(values, order);
	}

	private Comparator<?> order() {
		if (_orderKnown) {
			return _order;
		}
		Comparator<?> order = FieldControlService.valueOrder(_type);
		if (_labels != null) {
			order = SelectControlProvider.withLabels(order, _labels);
		}
		if (!(order instanceof LabelComparator)) {
			// A LabelComparator may remember the labels it compared, which may change while the
			// column is displayed.
			_order = order;
			_orderKnown = true;
		}
		return order;
	}

}
