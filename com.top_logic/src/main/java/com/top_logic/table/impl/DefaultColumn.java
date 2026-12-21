/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.Aggregator;
import com.top_logic.table.CellContent;
import com.top_logic.table.CellExistence;
import com.top_logic.table.CellRenderer;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterState;
import com.top_logic.table.Sort;

/**
 * A straightforward, immutable {@link Column} implementation built via a fluent
 * {@link Builder}.
 *
 * <p>
 * Required: a {@link #name()} and a value function. A text renderer and a label derived
 * from the name are used unless overridden. Capabilities (sort, filter, aggregate) are
 * optional and absent unless set.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 * @param <V>
 *        The cell value type.
 */
public final class DefaultColumn<R, V> implements Column<R, V> {

	private final String _name;

	private final ResKey _label;

	private final Function<? super R, ? extends V> _value;

	private final CellRenderer<V> _renderer;

	private final BiFunction<? super R, ? super V, CellContent> _rowRenderer;

	private final BiFunction<? super R, ? super V, String> _searchText;

	private final Function<? super V, ?> _exportValue;

	private final Sort<V> _sort;

	private final List<ColumnFilter<V>> _filters;

	private final Aggregator<R, V> _aggregate;

	private final int _width;

	private final boolean _frozenEligible;

	private final boolean _selectable;

	private final boolean _groupable;

	private final boolean _pinnedEnd;

	private final ColumnAlignment _alignment;

	private final String _cssClass;

	private final Function<? super R, String> _css;

	private final Function<? super R, ValueColor> _color;

	private final CellExistence<R> _existence;

	private DefaultColumn(Builder<R, V> builder) {
		_name = builder._name;
		_label = builder._label != null ? builder._label : ResKey.text(builder._name);
		_value = builder._value;
		_renderer = builder._renderer != null ? builder._renderer
			: value -> CellContent.text(String.valueOf(value));
		_rowRenderer = builder._rowRenderer;
		_searchText = builder._searchText;
		_exportValue = builder._exportValue;
		_sort = builder._sort;
		_filters = builder._filters;
		_aggregate = builder._aggregate;
		_width = builder._width;
		_pinnedEnd = builder._pinnedEnd;
		// A pinned column is the table's own: it sits at the end whatever the user arranges, and it
		// is visible there at every scroll position already.
		_frozenEligible = builder._frozenEligible && !_pinnedEnd;
		_selectable = builder._selectable && !_pinnedEnd;
		_groupable = builder._groupable && !_pinnedEnd;
		_alignment = builder._alignment;
		_cssClass = builder._cssClass;
		_css = builder._css;
		_color = builder._color;
		_existence = builder._existence;
	}

	@Override
	public String name() {
		return _name;
	}

	@Override
	public ResKey label() {
		return _label;
	}

	@Override
	public V value(R row) {
		return _value.apply(row);
	}

	@Override
	public CellRenderer<V> renderer() {
		return _renderer;
	}

	/**
	 * The content of the row's cell as the {@link Builder#rowRenderer(BiFunction) row renderer}
	 * renders it, or as the {@link #renderer()} renders the cell value where this column configures
	 * none.
	 */
	@Override
	public CellContent renderCell(R row) {
		return _rowRenderer != null ? _rowRenderer.apply(row, value(row)) : Column.super.renderCell(row);
	}

	/**
	 * The text of the cell value as {@link Builder#searchText(Function) configured}, or the text of
	 * the rendered cell content when this column configures none.
	 */
	@Override
	public String searchText(R row) {
		return _searchText != null ? _searchText.apply(row, value(row)) : Column.super.searchText(row);
	}

	/**
	 * The export value of the cell value as {@link Builder#exportValue(Function) configured}, or
	 * the cell value itself when this column configures none.
	 */
	@Override
	public Object exportValue(R row) {
		V value = value(row);
		return _exportValue != null ? _exportValue.apply(value) : value;
	}

	@Override
	public Optional<Sort<V>> sort() {
		return Optional.ofNullable(_sort);
	}

	@Override
	public List<ColumnFilter<V>> filters() {
		return _filters;
	}

	@Override
	public Optional<ColumnFilter<V>> filter() {
		return _filters.isEmpty() ? Optional.empty() : Optional.of(_filters.get(0));
	}

	@Override
	public Optional<Aggregator<R, V>> aggregate() {
		return Optional.ofNullable(_aggregate);
	}

	@Override
	public int defaultWidth() {
		return _width;
	}

	@Override
	public boolean frozenEligible() {
		return _frozenEligible;
	}

	@Override
	public boolean selectable() {
		return _selectable;
	}

	@Override
	public boolean groupable() {
		return _groupable;
	}

	@Override
	public boolean pinnedEnd() {
		return _pinnedEnd;
	}

	@Override
	public ColumnAlignment alignment() {
		return _alignment;
	}

	@Override
	public String cssClass() {
		return _cssClass;
	}

	@Override
	public String cssClass(R row) {
		return _css == null ? null : _css.apply(row);
	}

	@Override
	public ValueColor color(R row) {
		return _color == null ? null : _color.apply(row);
	}

	@Override
	public Optional<CellExistence<R>> existence() {
		return Optional.ofNullable(_existence);
	}

	/**
	 * Starts building a {@link DefaultColumn}.
	 *
	 * @param name
	 *        The unique column name.
	 * @param value
	 *        Extracts the cell value from a row.
	 */
	public static <R, V> Builder<R, V> builder(String name, Function<? super R, ? extends V> value) {
		return new Builder<>(name, value);
	}

	/**
	 * Fluent builder for {@link DefaultColumn}.
	 *
	 * @param <R>
	 *        The row business object type.
	 * @param <V>
	 *        The cell value type.
	 */
	public static final class Builder<R, V> {

		final String _name;

		final Function<? super R, ? extends V> _value;

		ResKey _label;

		CellRenderer<V> _renderer;

		BiFunction<? super R, ? super V, CellContent> _rowRenderer;

		BiFunction<? super R, ? super V, String> _searchText;

		Function<? super V, ?> _exportValue;

		Sort<V> _sort;

		List<ColumnFilter<V>> _filters = List.of();

		Aggregator<R, V> _aggregate;

		int _width = 150;

		ColumnAlignment _alignment = ColumnAlignment.START;

		String _cssClass;

		boolean _frozenEligible = true;

		boolean _selectable = true;

		boolean _groupable = true;

		boolean _pinnedEnd;

		Function<? super R, String> _css;

		Function<? super R, ValueColor> _color;

		CellExistence<R> _existence;

		Builder(String name, Function<? super R, ? extends V> value) {
			_name = name;
			_value = value;
		}

		/**
		 * Sets the column header label.
		 */
		public Builder<R, V> label(ResKey label) {
			_label = label;
			return this;
		}

		/**
		 * Sets the cell renderer.
		 */
		public Builder<R, V> renderer(CellRenderer<V> renderer) {
			_renderer = renderer;
			return this;
		}

		/**
		 * Sets the renderer of a data cell, computing its content from the row and the cell value.
		 *
		 * <p>
		 * For a column whose display depends on the row beyond the cell value. The
		 * {@link #renderer(CellRenderer) renderer} still renders a value without a row, such as
		 * the value a group of rows is formed by.
		 * </p>
		 */
		public Builder<R, V> rowRenderer(BiFunction<? super R, ? super V, CellContent> renderer) {
			_rowRenderer = renderer;
			return this;
		}

		/**
		 * Sets the text of a cell value the free-text {@link com.top_logic.table.SearchSpec search}
		 * examines.
		 *
		 * <p>
		 * A column whose {@link #renderer(CellRenderer) renderer} produces a control instead of
		 * text ({@link com.top_logic.table.CellContent.Raw}) takes part in a search only through
		 * this text: the rendered content carries none. Set it to the same text the column
		 * displays, so that the search finds what the user reads.
		 * </p>
		 */
		public Builder<R, V> searchText(Function<? super V, String> searchText) {
			return rowSearchText(searchText == null ? null : (row, value) -> searchText.apply(value));
		}

		/**
		 * Sets the text of a row's cell the free-text {@link com.top_logic.table.SearchSpec search}
		 * examines, computed from the row and the cell value.
		 *
		 * <p>
		 * For a column whose text depends on more than the cell value, as its
		 * {@link #rowRenderer(BiFunction) row renderer} does, see {@link #searchText(Function)}.
		 * </p>
		 */
		public Builder<R, V> rowSearchText(BiFunction<? super R, ? super V, String> searchText) {
			_searchText = searchText;
			return this;
		}

		/**
		 * Sets the value an export of the table writes for a cell value.
		 *
		 * <p>
		 * For a column whose cell value is no value of its own - a carrier pairing the displayed
		 * value with its row, for a filter that needs both - this unwraps the displayed value, so
		 * that an export writes that one.
		 * </p>
		 *
		 * @see Column#exportValue(Object)
		 */
		public Builder<R, V> exportValue(Function<? super V, ?> exportValue) {
			_exportValue = exportValue;
			return this;
		}

		/**
		 * Makes the column sortable with the given sort capability.
		 */
		public Builder<R, V> sort(Sort<V> sort) {
			_sort = sort;
			return this;
		}

		/**
		 * Makes the column filterable with the given filter capability as its only kind of
		 * filter, or not filterable for {@code null}.
		 */
		public Builder<R, V> filter(ColumnFilter<V> filter) {
			return filters(filter == null ? List.of() : List.of(filter));
		}

		/**
		 * Makes the column filterable with the given kinds of filter, see {@link Column#filters()}.
		 *
		 * @param filters
		 *        The kinds of filter, the first being the one a plain {@link FilterState} applies
		 *        to; their {@link ColumnFilter#kind() kinds} must be unique.
		 */
		public Builder<R, V> filters(List<? extends ColumnFilter<V>> filters) {
			Set<String> kinds = new HashSet<>();
			for (ColumnFilter<V> filter : filters) {
				if (!kinds.add(filter.kind())) {
					throw new IllegalArgumentException(
						"Two filters of the kind '" + filter.kind() + "' for column '" + _name + "'.");
				}
			}
			_filters = List.copyOf(filters);
			return this;
		}

		/**
		 * Adds an aggregation (footer/group total) capability.
		 */
		public Builder<R, V> aggregate(Aggregator<R, V> aggregate) {
			_aggregate = aggregate;
			return this;
		}

		/**
		 * Sets the default display width in pixels.
		 */
		public Builder<R, V> width(int width) {
			_width = width;
			return this;
		}

		/**
		 * Sets whether the column may be frozen.
		 */
		public Builder<R, V> frozenEligible(boolean frozenEligible) {
			_frozenEligible = frozenEligible;
			return this;
		}

		/**
		 * Sets whether the user may show, hide and move the column.
		 *
		 * @see Column#selectable()
		 */
		public Builder<R, V> selectable(boolean selectable) {
			_selectable = selectable;
			return this;
		}

		/**
		 * Sets whether the rows may be grouped by the column.
		 *
		 * @see Column#groupable()
		 */
		public Builder<R, V> groupable(boolean groupable) {
			_groupable = groupable;
			return this;
		}

		/**
		 * Sets whether the column keeps its place at the end of the table.
		 *
		 * <p>
		 * A pinned column is neither {@link #frozenEligible(boolean) frozen},
		 * {@link #selectable(boolean) selectable} nor {@link #groupable(boolean) groupable}, whatever
		 * those are set to.
		 * </p>
		 *
		 * @see Column#pinnedEnd()
		 */
		public Builder<R, V> pinnedEnd(boolean pinnedEnd) {
			_pinnedEnd = pinnedEnd;
			return this;
		}

		/**
		 * Sets the side of its cells the column puts its content on.
		 *
		 * @see Column#alignment()
		 */
		public Builder<R, V> alignment(ColumnAlignment alignment) {
			_alignment = alignment;
			return this;
		}

		/**
		 * Sets the CSS class every cell of the column carries.
		 *
		 * @see Column#cssClass()
		 */
		public Builder<R, V> cssClass(String cssClass) {
			_cssClass = cssClass;
			return this;
		}

		/**
		 * Sets a per-row CSS class provider.
		 *
		 * @see Column#cssClass(Object)
		 */
		public Builder<R, V> css(Function<? super R, String> css) {
			_css = css;
			return this;
		}

		/**
		 * Sets a per-row color role provider.
		 *
		 * @see Column#color(Object)
		 */
		public Builder<R, V> color(Function<? super R, ValueColor> color) {
			_color = color;
			return this;
		}

		/**
		 * Sets a cell-existence test gating filter visibility.
		 */
		public Builder<R, V> existence(CellExistence<R> existence) {
			_existence = existence;
			return this;
		}

		/**
		 * Builds the immutable {@link DefaultColumn}.
		 */
		public DefaultColumn<R, V> build() {
			return new DefaultColumn<>(this);
		}

	}

}
