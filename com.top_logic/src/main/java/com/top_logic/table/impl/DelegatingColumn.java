/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.util.List;
import java.util.Optional;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.Aggregator;
import com.top_logic.table.CellContent;
import com.top_logic.table.CellExistence;
import com.top_logic.table.CellRenderer;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.Sort;

/**
 * A {@link Column} passing every aspect on to an inner column.
 *
 * <p>
 * The base class for a column that adopts another column and changes single aspects of it: a
 * subclass overrides the methods it wants to decide itself and inherits the rest from the column it
 * wraps. Every method of {@link Column} is delegated, the ones with a default implementation
 * included, so a wrapped column keeps whatever it implements itself.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 * @param <V>
 *        The cell value type.
 */
public class DelegatingColumn<R, V> implements Column<R, V> {

	private final Column<R, V> _inner;

	/**
	 * Creates a {@link DelegatingColumn} passing everything on to the given column.
	 *
	 * @param inner
	 *        The column this one takes its aspects from.
	 */
	public DelegatingColumn(Column<R, V> inner) {
		_inner = inner;
	}

	/**
	 * The column this one takes the aspects it does not decide itself from.
	 */
	protected final Column<R, V> inner() {
		return _inner;
	}

	@Override
	public String name() {
		return _inner.name();
	}

	@Override
	public ResKey label() {
		return _inner.label();
	}

	@Override
	public V value(R row) {
		return _inner.value(row);
	}

	@Override
	public Object exportValue(R row) {
		return _inner.exportValue(row);
	}

	@Override
	public CellRenderer<V> renderer() {
		return _inner.renderer();
	}

	@Override
	public CellContent renderCell(R row) {
		return _inner.renderCell(row);
	}

	@Override
	public boolean updateCell(R row, Object display) {
		return _inner.updateCell(row, display);
	}

	@Override
	public String searchText(R row) {
		return _inner.searchText(row);
	}

	@Override
	public Optional<Sort<V>> sort() {
		return _inner.sort();
	}

	@Override
	public List<ColumnFilter<V>> filters() {
		return _inner.filters();
	}

	@Override
	public Optional<ColumnFilter<V>> filter() {
		return _inner.filter();
	}

	@Override
	public Optional<Aggregator<R, V>> aggregate() {
		return _inner.aggregate();
	}

	@Override
	public int defaultWidth() {
		return _inner.defaultWidth();
	}

	@Override
	public boolean frozenEligible() {
		return _inner.frozenEligible();
	}

	@Override
	public boolean selectable() {
		return _inner.selectable();
	}

	@Override
	public boolean exportable() {
		return _inner.exportable();
	}

	@Override
	public boolean groupable() {
		return _inner.groupable();
	}

	@Override
	public boolean pinnedEnd() {
		return _inner.pinnedEnd();
	}

	@Override
	public boolean required() {
		return _inner.required();
	}

	@Override
	public ColumnAlignment alignment() {
		return _inner.alignment();
	}

	@Override
	public String cssClass() {
		return _inner.cssClass();
	}

	@Override
	public String headerClass() {
		return _inner.headerClass();
	}

	@Override
	public ValueColor headerRole() {
		return _inner.headerRole();
	}

	@Override
	public ResKey emptyGroupLabel() {
		return _inner.emptyGroupLabel();
	}

	@Override
	public String cssClass(R row) {
		return _inner.cssClass(row);
	}

	@Override
	public ValueColor color(R row) {
		return _inner.color(row);
	}

	@Override
	public Optional<CellExistence<R>> existence() {
		return _inner.existence();
	}

	/**
	 * The given column with another {@link Column#emptyGroupLabel() label of an empty group}.
	 *
	 * @param column
	 *        The column to label the empty group of.
	 * @param label
	 *        The text the header row of a group shows when its rows have no value in the column.
	 * @return A column identical to the given one, except for its
	 *         {@link Column#emptyGroupLabel() label of an empty group}.
	 */
	public static <R, V> Column<R, V> withEmptyGroupLabel(Column<R, V> column, ResKey label) {
		return new DelegatingColumn<>(column) {
			@Override
			public ResKey emptyGroupLabel() {
				return label;
			}
		};
	}

	/**
	 * The given column showing nothing for a row it has no cell for: no content, no search text, no
	 * class, no color role and no exported value.
	 *
	 * @param column
	 *        The column to display.
	 * @param exists
	 *        Whether the column has a cell for a row, see {@link Column#existence()}.
	 */
	public static <R, V> Column<R, V> withCellExistence(Column<R, V> column, CellExistence<R> exists) {
		return new DelegatingColumn<>(column) {
			@Override
			public CellContent renderCell(R row) {
				return exists.cellExists(row) ? super.renderCell(row) : CellContent.empty();
			}

			@Override
			public String searchText(R row) {
				return exists.cellExists(row) ? super.searchText(row) : "";
			}

			@Override
			public String cssClass(R row) {
				return exists.cellExists(row) ? super.cssClass(row) : null;
			}

			@Override
			public ValueColor color(R row) {
				return exists.cellExists(row) ? super.color(row) : null;
			}

			@Override
			public Object exportValue(R row) {
				return exists.cellExists(row) ? super.exportValue(row) : null;
			}

			@Override
			public Optional<CellExistence<R>> existence() {
				return Optional.of(exists);
			}
		};
	}

	/**
	 * The given column with another {@link Column#defaultWidth() default width}.
	 *
	 * @param column
	 *        The column to display in the given width.
	 * @param width
	 *        The default display width in pixels.
	 * @return A column identical to the given one, except for its
	 *         {@link Column#defaultWidth() default width}.
	 */
	public static <R, V> Column<R, V> withDefaultWidth(Column<R, V> column, int width) {
		return new DelegatingColumn<>(column) {
			@Override
			public int defaultWidth() {
				return width;
			}
		};
	}

	/**
	 * The given column with another {@link Column#alignment() alignment}.
	 *
	 * @param column
	 *        The column to align differently.
	 * @param alignment
	 *        The side of its cells the column puts its content on.
	 * @return A column identical to the given one, except for its {@link Column#alignment()
	 *         alignment}.
	 */
	public static <R, V> Column<R, V> withAlignment(Column<R, V> column, ColumnAlignment alignment) {
		return new DelegatingColumn<>(column) {
			@Override
			public ColumnAlignment alignment() {
				return alignment;
			}
		};
	}

	/**
	 * The given column, left out of every export of the table.
	 *
	 * @param column
	 *        The column to keep out of exports.
	 * @return A column identical to the given one, except that it is not
	 *         {@link Column#exportable() exportable}.
	 */
	public static <R, V> Column<R, V> notExportable(Column<R, V> column) {
		return new DelegatingColumn<>(column) {
			@Override
			public boolean exportable() {
				return false;
			}
		};
	}

	/**
	 * The given column, offering no sorting.
	 *
	 * <p>
	 * The table cannot be sorted by the column, and a table grouped by it keeps its groups in the
	 * order of the rows it is given, whatever it is sorted by; a sort orders the rows within each
	 * group.
	 * </p>
	 *
	 * @param column
	 *        The column to keep from sorting.
	 * @return A column identical to the given one, except that it has no {@link Column#sort()
	 *         sort capability}.
	 */
	public static <R, V> Column<R, V> notSortable(Column<R, V> column) {
		return new DelegatingColumn<>(column) {
			@Override
			public Optional<Sort<V>> sort() {
				return Optional.empty();
			}
		};
	}

}
