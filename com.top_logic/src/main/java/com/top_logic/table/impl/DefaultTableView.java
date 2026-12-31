/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.ColumnOption;
import com.top_logic.table.ColumnView;
import com.top_logic.table.FilterCodec;
import com.top_logic.table.FilterSpec;
import com.top_logic.table.FilterState;
import com.top_logic.table.Group;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.NamedFilter;
import com.top_logic.table.NamedFilterStore;
import com.top_logic.table.Row;
import com.top_logic.table.RowHierarchy;
import com.top_logic.table.RowKind;
import com.top_logic.table.RowSource;
import com.top_logic.table.RowSourceListener;
import com.top_logic.table.SearchSpec;
import com.top_logic.table.Selection;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortDirection;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TableId;
import com.top_logic.table.TableView;
import com.top_logic.table.TableViewListener;
import com.top_logic.table.TableViewState;
import com.top_logic.table.ViewStateStore;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.util.Resources;

/**
 * Default {@link TableView}: composes a column model, a {@link RowSource} and a
 * {@link TableViewState}, turning UI commands into view-state mutations and re-derivations
 * of the row source, and translating row-source changes into {@link TableViewListener}
 * events.
 *
 * @param <R>
 *        The row business object type.
 */
public class DefaultTableView<R> implements TableView<R> {

	/** JSON key of a column's inner {@link FilterState}, see {@link #filterCodec()}. */
	private static final String STATE = "state";

	/** JSON key of the {@link ColumnFilterState#kind() kind of filter} a column's filter state is of. */
	private static final String KIND = "kind";

	/** JSON key marking a column's filter as {@link ColumnFilterState#inverted() inverted}. */
	private static final String INVERTED = "inverted";

	private final Map<String, Column<R, ?>> _columns = new LinkedHashMap<>();

	private final RowSource<R> _source;

	private final TableViewState _state;

	/**
	 * The state this table is defined with, before a personalization is restored onto it.
	 *
	 * @see #resetToDefaults()
	 */
	private final TableViewState _defaults;

	private final List<TableViewListener> _listeners = new ArrayList<>();

	private final RowSourceListener _sourceListener = this::onRowsInvalidated;

	private final ViewStateStore _store;

	private final TableId _id;

	/** @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection) */
	private final Set<String> _hiddenByDefault;

	private List<NamedFilter> _declaredFilters;

	private final NamedFilterStore _filterStore;

	private List<NamedFilter> _savedFilters = new ArrayList<>();

	/**
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection,
	 *      List, NamedFilterStore, String)
	 */
	private final String _initialFilter;

	/**
	 * The order last handed to the {@link RowSource}, see {@link #pushOrder()}.
	 */
	private SortSpec _pushedOrder = SortSpec.NONE;

	/** @see #setRowCssClass(Function) */
	private Function<? super R, String> _rowCssClass;

	/** @see #setRowColor(Function) */
	private Function<? super R, ValueColor> _rowColor;

	/** @see #setAbsentColumns(Set) */
	private Set<String> _absentColumns = Set.of();

	/**
	 * Creates a {@link DefaultTableView} without personalization persistence.
	 *
	 * @param columns
	 *        All column definitions (visibility/order is taken from {@code state}).
	 * @param source
	 *        The row source.
	 * @param state
	 *        The (mutable) view state.
	 */
	public DefaultTableView(List<Column<R, ?>> columns, RowSource<R> source, TableViewState state) {
		this(columns, source, state, null, null);
	}

	/**
	 * Creates a {@link DefaultTableView}, optionally restoring and persisting personalization.
	 *
	 * @param columns
	 *        All column definitions (visibility/order is taken from {@code state}).
	 * @param source
	 *        The row source.
	 * @param state
	 *        The (mutable) view state. A sort or grouping column it names that is not among the
	 *        given columns - or a sort column that cannot be sorted by - is dropped from it, so
	 *        that a column withheld from the user takes no effect.
	 * @param store
	 *        Where personalization (column order/widths/frozen/sort/grouping) is persisted, or
	 *        {@code null} to disable persistence.
	 * @param id
	 *        The stable identity under which the personalization is stored (required when
	 *        {@code store} is given).
	 */
	public DefaultTableView(List<Column<R, ?>> columns, RowSource<R> source, TableViewState state,
			ViewStateStore store, TableId id) {
		this(columns, source, state, store, id, Set.of());
	}

	/**
	 * Creates a {@link DefaultTableView} that offers columns the user has to switch on first.
	 *
	 * @param hiddenByDefault
	 *        The columns not displayed until the user selects them - offered by the column
	 *        selection, and kept hidden when a personalization that predates them is restored.
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId)
	 */
	public DefaultTableView(List<Column<R, ?>> columns, RowSource<R> source, TableViewState state,
			ViewStateStore store, TableId id, Collection<String> hiddenByDefault) {
		this(columns, source, state, store, id, hiddenByDefault, List.of(), null);
	}

	/**
	 * Creates a {@link DefaultTableView} offering named filters.
	 *
	 * @param declaredFilters
	 *        The criteria this table offers under a name as part of its definition -
	 *        {@link com.top_logic.table.NamedFilter.Origin#DECLARED} filters, which the user
	 *        cannot delete.
	 * @param filterStore
	 *        Where the filters the user {@link #saveNamedFilter(String) saves} themselves are
	 *        persisted, or {@code null} to offer only the declared ones (then saving and deleting
	 *        are unavailable).
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection)
	 */
	public DefaultTableView(List<Column<R, ?>> columns, RowSource<R> source, TableViewState state,
			ViewStateStore store, TableId id, Collection<String> hiddenByDefault,
			List<NamedFilter> declaredFilters, NamedFilterStore filterStore) {
		this(columns, source, state, store, id, hiddenByDefault, declaredFilters, filterStore, null);
	}

	/**
	 * Creates a {@link DefaultTableView} that starts out filtered by one of its named filters.
	 *
	 * @param initialFilter
	 *        The {@link NamedFilter#id() identifier} of the filter this table is filtered by until
	 *        the user filters it themselves, or {@code null} to start unfiltered. It takes effect
	 *        only as long as no personalization is stored for this table, so a user who chose
	 *        other criteria - or cleared the filter - keeps their choice. An identifier no
	 *        {@link #namedFilters() named filter} carries leaves the table unfiltered, which is
	 *        what a declared filter withheld at runtime amounts to.
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection,
	 *      List, NamedFilterStore)
	 */
	public DefaultTableView(List<Column<R, ?>> columns, RowSource<R> source, TableViewState state,
			ViewStateStore store, TableId id, Collection<String> hiddenByDefault,
			List<NamedFilter> declaredFilters, NamedFilterStore filterStore, String initialFilter) {
		for (Column<R, ?> column : columns) {
			_columns.put(column.name(), column);
		}
		_source = source;
		// A sort or grouping of the given state naming a column this table does not have - one
		// withheld from the user, for instance - has no effect, neither now nor after a reset.
		state.setSort(knownSort(state.getSort()));
		state.setGrouping(knownGrouping(state.getGrouping()));
		_state = state;
		_defaults = state.copy();
		_store = store;
		_id = id;
		_hiddenByDefault = new LinkedHashSet<>(hiddenByDefault);
		_hiddenByDefault.retainAll(_columns.keySet());
		_declaredFilters = List.copyOf(declaredFilters);
		_filterStore = filterStore;
		_initialFilter = initialFilter;
		_source.addListener(_sourceListener);
		// The filters the user saved are offered before the state is restored, so that the initial
		// filter can name one of them just as well as a declared one.
		if (_filterStore != null && _id != null) {
			_savedFilters.addAll(_filterStore.load(_id, filterCodec()));
		}
		restore();
		fitArrangement();
		// Whatever the order and the grouping end up being - the initial default or the user's
		// persisted choice - the row source has to be told about them.
		pushOrder();
		GroupSpec grouping = effectiveGrouping();
		if (!grouping.columns().isEmpty()) {
			_source.withGrouping(grouping);
		}
	}

	/**
	 * Creates a {@link DefaultTableView} with an initial state showing all columns in
	 * declaration order.
	 *
	 * @param columns
	 *        All column definitions, in initial display order.
	 * @param source
	 *        The row source.
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source) {
		return create(columns, source, null, null);
	}

	/**
	 * Creates a {@link DefaultTableView} with an initial state showing all columns in
	 * declaration order, restoring and persisting personalization through the given store.
	 *
	 * @param columns
	 *        All column definitions, in initial display order.
	 * @param source
	 *        The row source.
	 * @param store
	 *        Where personalization is persisted, or {@code null} to disable persistence.
	 * @param id
	 *        The stable identity under which the personalization is stored.
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source,
			ViewStateStore store, TableId id) {
		return create(columns, source, store, id, SortSpec.NONE);
	}

	/**
	 * Creates a {@link DefaultTableView} with an initial state showing all columns in declaration
	 * order and sorted by the given order, restoring and persisting personalization through the
	 * given store.
	 *
	 * @param columns
	 *        All column definitions, in initial display order.
	 * @param source
	 *        The row source.
	 * @param store
	 *        Where personalization is persisted, or {@code null} to disable persistence.
	 * @param id
	 *        The stable identity under which the personalization is stored.
	 * @param defaultSort
	 *        The order to display until the user sorts the table themselves,
	 *        {@link SortSpec#NONE} for none.
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source,
			ViewStateStore store, TableId id, SortSpec defaultSort) {
		return create(columns, source, store, id, defaultSort, Set.of());
	}

	/**
	 * Creates a {@link DefaultTableView} whose initial state displays all columns but the ones
	 * hidden by default, in declaration order, sorted by the given order.
	 *
	 * @param hiddenByDefault
	 *        The columns offered but not displayed until the user selects them - e.g. the further
	 *        attributes of the row type, next to the columns a table configures explicitly.
	 * @see #create(List, RowSource, ViewStateStore, TableId, SortSpec)
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source,
			ViewStateStore store, TableId id, SortSpec defaultSort, Collection<String> hiddenByDefault) {
		return create(columns, source, store, id, defaultSort, hiddenByDefault, List.of(), null);
	}

	/**
	 * Creates a {@link DefaultTableView} offering named filters, whose initial state displays all
	 * columns but the ones hidden by default, in declaration order, sorted by the given order.
	 *
	 * @see #create(List, RowSource, ViewStateStore, TableId, SortSpec, Collection)
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection,
	 *      List, NamedFilterStore)
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source,
			ViewStateStore store, TableId id, SortSpec defaultSort, Collection<String> hiddenByDefault,
			List<NamedFilter> declaredFilters, NamedFilterStore filterStore) {
		return create(columns, source, store, id, defaultSort, hiddenByDefault, declaredFilters, filterStore, null);
	}

	/**
	 * Creates a {@link DefaultTableView} that starts out filtered by one of its named filters,
	 * whose initial state displays all columns but the ones hidden by default, in declaration
	 * order, sorted by the given order.
	 *
	 * @see #create(List, RowSource, ViewStateStore, TableId, SortSpec, Collection, List,
	 *      NamedFilterStore)
	 * @see #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection,
	 *      List, NamedFilterStore, String)
	 */
	public static <R> DefaultTableView<R> create(List<Column<R, ?>> columns, RowSource<R> source,
			ViewStateStore store, TableId id, SortSpec defaultSort, Collection<String> hiddenByDefault,
			List<NamedFilter> declaredFilters, NamedFilterStore filterStore, String initialFilter) {
		return new DefaultTableView<>(columns, source, initialState(columns, defaultSort, hiddenByDefault),
			store, id, hiddenByDefault, declaredFilters, filterStore, initialFilter);
	}

	/**
	 * The view state a table starts from: all columns but the ones hidden by default, in declaration
	 * order, sorted by the given order.
	 *
	 * <p>
	 * The state has no {@link TableViewState#getWidths() widths}: a column the user has not resized is
	 * shown in its {@link Column#defaultWidth() default width}, whatever that is at the time.
	 * </p>
	 *
	 * <p>
	 * A caller that wants more of the initial state than the {@code create} methods offer - a number
	 * of frozen columns, for instance - fills it in here and passes the result to
	 * {@link #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection)}.
	 * A persisted personalization still wins over it, exactly as it does over the default sort.
	 * </p>
	 */
	public static <R> TableViewState initialState(List<Column<R, ?>> columns, SortSpec defaultSort,
			Collection<String> hiddenByDefault) {
		TableViewState state = new TableViewState();
		state.setSort(new ArrayList<>(defaultSort.columns()));
		List<String> order = new ArrayList<>(columns.size());
		Set<String> hidden = new LinkedHashSet<>();
		for (Column<R, ?> column : columns) {
			if (hiddenByDefault.contains(column.name())) {
				hidden.add(column.name());
			} else {
				order.add(column.name());
			}
		}
		state.setColumnOrder(order);
		state.setHiddenColumns(hidden);
		return state;
	}

	// ---- structure ----

	@Override
	public List<ColumnView> columns() {
		List<String> displayed = displayedOrder();
		List<SortColumn> sort = effectiveSort();
		int frozenCount = frozenColumnCount();
		List<ColumnView> result = new ArrayList<>(displayed.size());
		int index = 0;
		for (String name : displayed) {
			Column<R, ?> column = _columns.get(name);
			if (column == null) {
				continue;
			}
			Integer width = _state.getWidths().get(name);
			boolean frozen = index < frozenCount;
			result.add(new ColumnView(
				name,
				column.label(),
				width != null ? width : column.defaultWidth(),
				column.sort().isPresent(),
				column.filter().isPresent(),
				frozen,
				column.pinnedEnd(),
				column.required(),
				column.alignment(),
				column.cssClass(),
				column.aggregate().isPresent(),
				column.headerClass(),
				column.headerRole(),
				sortDirection(sort, name),
				sortPriority(sort, name)));
			index++;
		}
		return result;
	}

	/**
	 * Puts the columns {@link Column#pinnedEnd() pinned} to the end of the table behind all others,
	 * keeping the order of the rest.
	 *
	 * <p>
	 * Called whenever the column order is set from outside - by the caller, by a restored
	 * personalization, by a column selection, by a reset - so that the displayed order it
	 * establishes holds for every consumer: {@link #columns()} lists a pinned column last, and the
	 * {@link #frozenColumnCount() frozen prefix} counts none of them. A pinned column is always
	 * displayed; a state hiding it shows it again.
	 * </p>
	 */
	private void pinColumns() {
		List<String> pinned = new ArrayList<>();
		for (Map.Entry<String, Column<R, ?>> entry : _columns.entrySet()) {
			if (entry.getValue().pinnedEnd()) {
				pinned.add(entry.getKey());
			}
		}
		if (pinned.isEmpty()) {
			return;
		}
		List<String> order = _state.getColumnOrder();
		order.removeAll(pinned);
		_state.getHiddenColumns().removeAll(pinned);
		order.addAll(pinned);
	}

	/**
	 * Brings a column arrangement set from outside into the shape {@link #columns()} relies on: the
	 * {@link #pinColumns() pinned columns} trail the order, and the frozen prefix ends behind a
	 * column that {@link #frozenPrefix(List, int) may be frozen} - a column that was frozen may have
	 * been hidden or moved out of the frozen range, and the frozen prefix can never reach beyond the
	 * columns that are left.
	 */
	private void fitArrangement() {
		pinColumns();
		_state.setFrozenCount(frozenPrefix(_state.getColumnOrder(), _state.getFrozenCount()));
	}

	/** Whether the column with the given name keeps its place at the end of the table. */
	private boolean isPinnedEnd(String column) {
		Column<R, ?> definition = _columns.get(column);
		return definition != null && definition.pinnedEnd();
	}

	/** The number of displayed columns that are not pinned to the end of the table. */
	private int unpinnedCount() {
		int result = 0;
		for (String name : _state.getColumnOrder()) {
			if (!isPinnedEnd(name)) {
				result++;
			}
		}
		return result;
	}

	/**
	 * The columns of the state's order that exist for this table, in display order - the ones not
	 * {@link #setAbsentColumns(Set) absent}.
	 *
	 * <p>
	 * Without absent columns, this is the state's order itself, which the caller must not modify.
	 * </p>
	 */
	private List<String> displayedOrder() {
		List<String> order = _state.getColumnOrder();
		if (_absentColumns.isEmpty()) {
			return order;
		}
		List<String> result = new ArrayList<>(order.size());
		for (String name : order) {
			if (!isAbsent(name)) {
				result.add(name);
			}
		}
		return result;
	}

	/** Whether the column with the given name currently does not exist for this table. */
	private boolean isAbsent(String column) {
		return _absentColumns.contains(column);
	}

	/**
	 * Whether a caller arranging the displayed columns decides about the column with the given
	 * name: it is {@link Column#selectable() selectable} and not {@link #isAbsent(String) absent}.
	 */
	private boolean decidesAbout(String column) {
		Column<R, ?> definition = _columns.get(column);
		return definition != null && definition.selectable() && !isAbsent(column);
	}

	/**
	 * The user's {@link TableViewState#getSort() sort} without the columns that are
	 * {@link #isAbsent(String) absent}, the sort that takes effect.
	 */
	private List<SortColumn> effectiveSort() {
		List<SortColumn> sort = _state.getSort();
		if (_absentColumns.isEmpty()) {
			return sort;
		}
		List<SortColumn> result = new ArrayList<>(sort.size());
		for (SortColumn sortColumn : sort) {
			if (!isAbsent(sortColumn.column())) {
				result.add(sortColumn);
			}
		}
		return result;
	}

	/**
	 * The {@link TableViewState#getGrouping() grouping} without the columns that are
	 * {@link #isAbsent(String) absent}, the grouping that takes effect.
	 */
	private GroupSpec effectiveGrouping() {
		GroupSpec grouping = _state.getGrouping();
		if (_absentColumns.isEmpty()) {
			return grouping;
		}
		List<String> result = new ArrayList<>(grouping.columns().size());
		for (String name : grouping.columns()) {
			if (!isAbsent(name)) {
				result.add(name);
			}
		}
		return result.size() == grouping.columns().size() ? grouping : new GroupSpec(result);
	}

	/**
	 * The given column filters without the ones of columns that are {@link #isAbsent(String)
	 * absent}, the filters that take effect.
	 */
	private Map<String, FilterState> effectiveFilters(Map<String, FilterState> filters) {
		if (_absentColumns.isEmpty()) {
			return filters;
		}
		Map<String, FilterState> result = new LinkedHashMap<>();
		for (Map.Entry<String, FilterState> entry : filters.entrySet()) {
			if (!isAbsent(entry.getKey())) {
				result.put(entry.getKey(), entry.getValue());
			}
		}
		return result;
	}

	private static SortDirection sortDirection(List<SortColumn> sort, String name) {
		for (SortColumn sortColumn : sort) {
			if (sortColumn.column().equals(name)) {
				return sortColumn.ascending() ? SortDirection.ASC : SortDirection.DESC;
			}
		}
		return null;
	}

	private static int sortPriority(List<SortColumn> sort, String name) {
		for (int n = 0; n < sort.size(); n++) {
			if (sort.get(n).column().equals(name)) {
				return n + 1;
			}
		}
		return 0;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The state keeps the frozen prefix of the whole column order, the {@link #isAbsent(String)
	 * absent} columns included, so that a frozen column that is absent for a while is frozen again
	 * when it returns. The displayed frozen prefix consists of the displayed columns within it.
	 * </p>
	 */
	@Override
	public int frozenColumnCount() {
		if (_absentColumns.isEmpty()) {
			return _state.getFrozenCount();
		}
		List<String> order = _state.getColumnOrder();
		int count = 0;
		for (int n = 0, cnt = Math.min(_state.getFrozenCount(), order.size()); n < cnt; n++) {
			if (!isAbsent(order.get(n))) {
				count++;
			}
		}
		return frozenPrefix(displayedOrder(), count);
	}

	@Override
	public Set<String> absentColumns() {
		return _absentColumns;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The rows are derived again only as far as the change affects them: the sort, the column
	 * filters, the search and the grouping that take effect.
	 * </p>
	 */
	@Override
	public void setAbsentColumns(Set<String> columns) {
		Set<String> absent = Set.copyOf(columns);
		if (absent.equals(_absentColumns)) {
			return;
		}
		Map<String, FilterState> filtersBefore = effectiveFilters(_state.getFilters());
		GroupSpec groupingBefore = effectiveGrouping();

		_absentColumns = absent;

		// The search examines the displayed columns, which have changed.
		if (_state.getSearch() != null || !effectiveFilters(_state.getFilters()).equals(filtersBefore)) {
			applyFilter();
		}
		pushOrder();
		GroupSpec grouping = effectiveGrouping();
		if (!grouping.equals(groupingBefore)) {
			_source.withGrouping(grouping);
		}
		fireColumnsChanged();
	}

	@Override
	public List<ColumnOption> columnOptions() {
		List<ColumnOption> result = new ArrayList<>(_columns.size());
		for (String name : _state.getColumnOrder()) {
			Column<R, ?> column = _columns.get(name);
			if (column != null && column.selectable() && !isAbsent(name)) {
				result.add(new ColumnOption(name, column.label(), true, column.groupable()));
			}
		}
		for (Map.Entry<String, Column<R, ?>> entry : _columns.entrySet()) {
			if (entry.getValue().selectable() && !isAbsent(entry.getKey())
				&& !_state.getColumnOrder().contains(entry.getKey())) {
				result.add(new ColumnOption(entry.getKey(), entry.getValue().label(), false,
					entry.getValue().groupable()));
			}
		}
		return result;
	}

	// ---- data window ----

	@Override
	public int rowCount() {
		return _source.size();
	}

	@Override
	public int matchCount() {
		return _source.matchCount();
	}

	@Override
	public int dataCount() {
		return _source.dataCount();
	}

	@Override
	public List<Object> matchingKeys() {
		return _source.matchingKeys();
	}

	@Override
	public Set<Object> matchingKeys(Collection<?> keys) {
		return _source.matchingKeys(keys);
	}

	@Override
	public List<Row<R>> rows(int from, int to) {
		return _source.window(from, to);
	}

	@Override
	public List<Row<R>> allRows() {
		return _source.allRows();
	}

	@Override
	public Set<Object> containedKeys(Collection<?> keys) {
		return _source.containedKeys(keys);
	}

	@Override
	public Map<Object, R> containedData(Collection<?> keys) {
		return _source.containedData(keys);
	}

	@Override
	public RowHierarchy<R> hierarchy() {
		return _source.hierarchy();
	}

	@Override
	public CellContent cell(Row<R> row, String column) {
		Column<R, ?> definition = _columns.get(column);
		if (definition == null) {
			return CellContent.empty();
		}
		switch (row.kind()) {
			case DATA:
				return definition.renderRowCell(row);
			case GROUP_HEADER:
				// The header doubles as the subtotal row: the group's value in the first column,
				// per-column aggregates in the rest.
				return isFirstColumn(column)
					? groupValue(row.group())
					: aggregate(definition, row.group());
			case AGGREGATE:
				return aggregate(definition, row.group());
			default:
				return CellContent.empty();
		}
	}

	@Override
	public boolean updateCell(Row<R> row, String column, Object display) {
		Column<R, ?> definition = _columns.get(column);
		return definition != null && row.kind() == RowKind.DATA && definition.updateCell(row.data(), display);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A {@link RowKind#DATA data row} answers the function set with
	 * {@link #setRowCssClass(Function)}, a group header or aggregate row none.
	 * </p>
	 */
	@Override
	public String rowCssClass(Row<R> row) {
		if (_rowCssClass == null || row.kind() != RowKind.DATA) {
			return null;
		}
		return _rowCssClass.apply(row.data());
	}

	/**
	 * Sets the function computing the CSS class of a {@link RowKind#DATA data row} from its row
	 * object.
	 *
	 * <p>
	 * The function is evaluated whenever a UI tier fetches the row, so the class follows the row
	 * object's state.
	 * </p>
	 *
	 * @param rowCssClass
	 *        The function answering the class for a row object, or {@code null} for none. The
	 *        function may answer {@code null} for a row object that gets no class.
	 *
	 * @see #rowCssClass(Row)
	 */
	public void setRowCssClass(Function<? super R, String> rowCssClass) {
		_rowCssClass = rowCssClass;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A {@link RowKind#DATA data row} answers the column's {@link Column#cssClass(Object)} for
	 * its row object, a group header or aggregate row none.
	 * </p>
	 */
	@Override
	public String cellCssClass(Row<R> row, String column) {
		if (row.kind() != RowKind.DATA) {
			return null;
		}
		Column<R, ?> definition = _columns.get(column);
		if (definition == null) {
			return null;
		}
		return definition.cssClass(row.data());
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A {@link RowKind#DATA data row} answers the function set with {@link #setRowColor(Function)},
	 * a group header or aggregate row none.
	 * </p>
	 */
	@Override
	public ValueColor rowColor(Row<R> row) {
		if (_rowColor == null || row.kind() != RowKind.DATA) {
			return null;
		}
		return _rowColor.apply(row.data());
	}

	/**
	 * Sets the function computing the color role of a {@link RowKind#DATA data row} from its row
	 * object.
	 *
	 * <p>
	 * The function is evaluated whenever a UI tier fetches the row, so the role follows the row
	 * object's state.
	 * </p>
	 *
	 * @param rowColor
	 *        The function answering the role for a row object, or {@code null} for none. The
	 *        function may answer {@code null} for a row object that gets no role.
	 *
	 * @see #rowColor(Row)
	 */
	public void setRowColor(Function<? super R, ValueColor> rowColor) {
		_rowColor = rowColor;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A {@link RowKind#DATA data row} answers the column's {@link Column#color(Object)} for its row
	 * object, a group header or aggregate row none.
	 * </p>
	 */
	@Override
	public ValueColor cellColor(Row<R> row, String column) {
		if (row.kind() != RowKind.DATA) {
			return null;
		}
		Column<R, ?> definition = _columns.get(column);
		if (definition == null) {
			return null;
		}
		return definition.color(row.data());
	}

	private <V> CellContent aggregate(Column<R, V> column, Group<R> group) {
		return column.aggregate().map(aggregator -> aggregator.over(group)).orElse(CellContent.empty());
	}

	/**
	 * The content displaying what a group stands for: its value, rendered by the column the rows
	 * are grouped by, so that the header shows the value exactly as that column's cells show it -
	 * a classifier by its label, a date by its format. A group of the rows that have
	 * {@link Column#isNoValue(Object) no value} in the grouping column shows the column's
	 * {@link Column#emptyGroupLabel() label of an empty group} as a {@link CellContent.Placeholder
	 * placeholder}.
	 */
	private CellContent groupValue(Group<R> group) {
		List<Object> values = group.key().values();
		if (values.isEmpty()) {
			return CellContent.empty();
		}
		// A nested group is identified by the whole tuple of the values above it; the value it adds
		// belongs to the grouping column of its own level.
		int level = values.size() - 1;
		List<String> grouping = effectiveGrouping().columns();
		Column<R, ?> groupColumn = level < grouping.size() ? _columns.get(grouping.get(level)) : null;
		if (groupColumn == null) {
			return CellContent.empty();
		}
		Object value = values.get(level);
		if (Column.isNoValue(value)) {
			return CellContent.placeholder(Resources.getInstance().getString(groupColumn.emptyGroupLabel()));
		}
		return renderValue(groupColumn, value);
	}

	/**
	 * Renders a value of the given column's value type through that column's renderer.
	 *
	 * @implNote The value comes from {@link Column#value(Object)} of this very column, hence it is
	 *           of the column's value type.
	 */
	@SuppressWarnings("unchecked")
	private static <R, V> CellContent renderValue(Column<R, V> column, Object value) {
		return column.renderer().render((V) value);
	}

	@Override
	public Column<R, ?> column(String column) {
		return _columns.get(column);
	}

	@Override
	public List<? extends ColumnFilter<?>> columnFilters(String column) {
		Column<R, ?> definition = _columns.get(column);
		return definition == null ? List.of() : definition.filters();
	}

	@Override
	public MatchCounts columnMatchCounts(String column) {
		return _source.matchCounts(column);
	}

	@Override
	public MatchCounts columnMatchCounts(String column, String kind) {
		return _source.matchCounts(column, kind);
	}

	/**
	 * Hands the {@link #effectiveOrder() effective order} to the {@link RowSource}, unless it is
	 * the order the source already has.
	 */
	private void pushOrder() {
		SortSpec order = effectiveOrder();
		if (order.equals(_pushedOrder)) {
			return;
		}
		_pushedOrder = order;
		_source.withOrder(order);
	}

	/**
	 * The order the {@link RowSource} applies: the user's {@link TableViewState#getSort() sort},
	 * extended by the direction of the group order in a grouped table.
	 *
	 * <p>
	 * A grouped table shows the group values in the header rows in its first displayed column,
	 * and usually hides the grouping columns themselves. Sorting that first column therefore orders
	 * the groups of every level in the same direction: when the first displayed column is sorted,
	 * each grouping column that is sortable and not sorted itself is put in front of the user's
	 * sort, in grouping order, with the direction of the first displayed column. This decides the
	 * direction of the group order of its level and leaves the order within a group as it is,
	 * since all members of a group share the grouping value. A grouping column the user sorts
	 * itself orders its level in its own direction. The {@link TableViewState#getSort() sort of the state} stays the
	 * user's sort.
	 * </p>
	 *
	 * <p>
	 * Sort and grouping columns that are {@link #isAbsent(String) absent} take no effect.
	 * </p>
	 */
	private SortSpec effectiveOrder() {
		List<SortColumn> sort = effectiveSort();
		List<String> grouping = effectiveGrouping().columns();
		List<String> order = displayedOrder();
		if (grouping.isEmpty() || order.isEmpty()) {
			return new SortSpec(sort);
		}
		SortColumn firstColumnSort = sortEntry(sort, order.get(0));
		if (firstColumnSort == null) {
			return new SortSpec(sort);
		}
		List<SortColumn> result = new ArrayList<>(grouping.size() + sort.size());
		for (String groupColumn : grouping) {
			Column<R, ?> definition = _columns.get(groupColumn);
			if (definition == null || definition.sort().isEmpty() || sortEntry(sort, groupColumn) != null) {
				continue;
			}
			result.add(new SortColumn(groupColumn, firstColumnSort.ascending()));
		}
		if (result.isEmpty()) {
			return new SortSpec(sort);
		}
		result.addAll(sort);
		return new SortSpec(result);
	}

	/**
	 * The entry of the given sort for the given column, or {@code null} if the sort does not
	 * order that column.
	 */
	private static SortColumn sortEntry(List<SortColumn> sort, String column) {
		for (SortColumn sortColumn : sort) {
			if (sortColumn.column().equals(column)) {
				return sortColumn;
			}
		}
		return null;
	}

	private boolean isFirstColumn(String column) {
		List<String> order = displayedOrder();
		return !order.isEmpty() && order.get(0).equals(column);
	}

	// ---- commands ----

	/**
	 * {@inheritDoc}
	 *
	 * @throws IllegalArgumentException
	 *         If the given order names a column this table does not have. The table then keeps its
	 *         order.
	 */
	@Override
	public void sort(SortSpec spec) {
		for (SortColumn sortColumn : spec.columns()) {
			ColumnLogic.require(_columns, sortColumn.column());
		}
		_state.setSort(new ArrayList<>(spec.columns()));
		pushOrder();
		persist();
		fireColumnsChanged();
	}

	@Override
	public void filter(String column, FilterState state) {
		changeFilter(() -> {
			if (state == null || state.isEmpty()) {
				_state.getFilters().remove(column);
			} else {
				_state.getFilters().put(column, state);
			}
		});
	}

	@Override
	public void search(TextFilterState term) {
		changeFilter(() -> _state.setSearch(term == null || term.isEmpty() ? null : term));
	}

	@Override
	public void clearFilter() {
		changeFilter(() -> setCriteria(Map.of(), null));
	}

	/**
	 * Changes what the table filters by, and announces the change.
	 *
	 * <p>
	 * A {@link TableViewListener} may refuse the change with an exception, e.g. because unsaved input
	 * elsewhere depends on the filtering. The table then filters by the former criteria again, before
	 * the exception is passed on.
	 * </p>
	 */
	private void changeFilter(Runnable change) {
		Map<String, FilterState> formerFilters = new LinkedHashMap<>(_state.getFilters());
		TextFilterState formerSearch = _state.getSearch();
		orUndo(() -> {
			change.run();
			filterChanged();
		}, () -> {
			setCriteria(formerFilters, formerSearch);
			filterChanged();
		});
	}

	/** Filters the rows by the criteria of the state, and tells everybody. */
	private void filterChanged() {
		applyFilter();
		persist();
		fireColumnsChanged();
		fireFilterChanged();
	}

	private void setCriteria(Map<String, FilterState> filters, TextFilterState search) {
		Map<String, FilterState> current = _state.getFilters();
		current.clear();
		current.putAll(filters);
		_state.setSearch(search);
	}

	/**
	 * Performs the given change. If it fails, the given undo is performed before the failure is passed
	 * on.
	 */
	private static void orUndo(Runnable change, Runnable undo) {
		try {
			change.run();
		} catch (RuntimeException ex) {
			try {
				undo.run();
			} catch (RuntimeException undoFailure) {
				ex.addSuppressed(undoFailure);
			}
			throw ex;
		}
	}

	/**
	 * Pushes the complete filter - the column filters and the search - into the row source.
	 *
	 * <p>
	 * The {@link FilterSpec} is built by {@link #filterSpec(Map, TextFilterState)}, the single
	 * place it is built, so that changing one of its parts cannot drop the other, and a filter
	 * {@link #matchCount(NamedFilter) counted} without being applied is counted as applying it
	 * filters.
	 * </p>
	 */
	private void applyFilter() {
		_source.withFilter(filterSpec(_state.getFilters(), _state.getSearch()));
	}

	/**
	 * The complete filter - the given column filters and the given search - as the row source
	 * receives it.
	 *
	 * <p>
	 * The searched columns are derived from {@link TableViewState#getColumnOrder()}, the columns
	 * currently displayed, so the search always examines what the user sees. Neither the search
	 * nor a column filter takes effect for a column that is {@link #isAbsent(String) absent}.
	 * </p>
	 *
	 * @param filters
	 *        The criterion per column.
	 * @param search
	 *        The search term, {@code null} for none.
	 */
	private FilterSpec filterSpec(Map<String, FilterState> filters, TextFilterState search) {
		return new FilterSpec(effectiveFilters(filters), new SearchSpec(search, displayedOrder()));
	}

	/**
	 * Re-applies the filter after a change to the displayed columns, which are the columns an
	 * active search examines: a column the user hides is no longer searched, one they show is.
	 */
	private void searchScopeChanged() {
		if (_state.getSearch() != null) {
			applyFilter();
		}
	}

	// ---- named filters ----

	@Override
	public List<NamedFilter> namedFilters() {
		List<NamedFilter> result = new ArrayList<>(_declaredFilters.size() + _savedFilters.size());
		result.addAll(_declaredFilters);
		result.addAll(_savedFilters);
		return result;
	}

	/**
	 * Replaces the filters this table declares.
	 *
	 * <p>
	 * The criteria a table declares can depend on what is displayed elsewhere, so they are computed
	 * again whenever that changes. A declared filter the user has applied goes on being the active
	 * one and filters by what it now means; a declared filter that is no longer offered leaves the
	 * table filtering by the criteria it last applied, which then match no named filter.
	 * </p>
	 *
	 * @param declaredFilters
	 *        The criteria this table offers under a name, replacing the ones it offered so far. The
	 *        filters the user saved themselves are untouched.
	 */
	public void setDeclaredFilters(List<NamedFilter> declaredFilters) {
		NamedFilter active = activeNamedFilter();
		String activeId =
			active != null && active.origin() == NamedFilter.Origin.DECLARED ? active.id() : null;
		_declaredFilters = List.copyOf(declaredFilters);
		if (activeId != null && namedFilter(activeId) != null) {
			// Re-applies the criteria the chip now stands for, and tells the view about it.
			applyNamedFilter(activeId);
		} else {
			fireColumnsChanged();
			// The criteria are unchanged, but the filters they are compared against are not, so
			// the table may have fallen out of - or into - a named filter.
			fireFilterChanged();
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Several of the offered filters can match at once, because a filter naming no search term of
	 * its own matches whatever is searched for: the preset the user picked goes on matching while
	 * they search within it, and a filter they saved during that search carries exactly those
	 * columns plus that term. The one carrying the term is then returned - it describes what the
	 * user is looking at completely, while the other describes only its columns. Among the filters
	 * of one kind the offered order decides, so a declared filter still wins over a saved one with
	 * the same criteria.
	 * </p>
	 */
	@Override
	public NamedFilter activeNamedFilter() {
		NamedFilter searchAgnostic = null;
		for (NamedFilter filter : namedFilters()) {
			if (!filter.matches(_state.getFilters(), _state.getSearch())) {
				continue;
			}
			if (filter.search() != null) {
				// Its term is the one being searched for, so it names the search as well.
				return filter;
			}
			if (searchAgnostic == null) {
				searchAgnostic = filter;
			}
		}
		return searchAgnostic;
	}

	@Override
	public void applyNamedFilter(String id) {
		NamedFilter filter = namedFilter(id);
		if (filter == null) {
			return;
		}
		changeFilter(() -> setCriteria(applicableCriteria(filter), filter.search()));
	}

	/**
	 * The column criteria of the given {@link NamedFilter} this table can filter by.
	 *
	 * <p>
	 * The same guard the restore of a persisted filter applies: a criterion is only kept for a
	 * column that exists and can be filtered by.
	 * </p>
	 */
	private Map<String, FilterState> applicableCriteria(NamedFilter filter) {
		Map<String, FilterState> result = new LinkedHashMap<>();
		for (Map.Entry<String, FilterState> entry : filter.filters().entrySet()) {
			Column<R, ?> column = _columns.get(entry.getKey());
			if (column != null && column.filter(ColumnFilterState.kindOf(entry.getValue())).isPresent()) {
				result.put(entry.getKey(), entry.getValue());
			}
		}
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The filter is built from the {@link NamedFilter}'s criteria exactly as
	 * {@link #applyNamedFilter(String)} builds it, and the row source is asked to
	 * {@link RowSource#matchCount(FilterSpec) count} it without applying it.
	 * </p>
	 */
	@Override
	public int matchCount(NamedFilter filter) {
		return _source.matchCount(filterSpec(applicableCriteria(filter), filter.search()));
	}

	@Override
	public boolean isPersonalized() {
		return _store != null && _id != null && _store.isPersistent();
	}

	@Override
	public boolean savesNamedFilters() {
		return _filterStore != null && _id != null;
	}

	@Override
	public NamedFilter saveNamedFilter(String name) {
		if (!savesNamedFilters()) {
			return null;
		}
		NamedFilter previous = savedFilterNamed(name);
		String id = previous != null ? previous.id() : StringServices.randomUUID();
		NamedFilter filter =
			NamedFilter.saved(id, name, new LinkedHashMap<>(_state.getFilters()), _state.getSearch());
		List<NamedFilter> filters = new ArrayList<>(_savedFilters);
		if (previous != null) {
			filters.set(filters.indexOf(previous), filter);
		} else {
			filters.add(filter);
		}
		// The criteria the table filters by now carry a name, so they are the active named filter.
		changeSavedFilters(filters);
		return filter;
	}

	@Override
	public void deleteNamedFilter(String id) {
		if (!savesNamedFilters()) {
			return;
		}
		List<NamedFilter> filters = new ArrayList<>(_savedFilters);
		// Only the user's own filters are held here, so a declared one is not found and stays.
		if (!filters.removeIf(filter -> filter.id().equals(id))) {
			return;
		}
		// The deleted filter may have been the active one, whose criteria the table keeps under no
		// name at all.
		changeSavedFilters(filters);
	}

	/**
	 * Replaces the filters the user saved, and announces the change; a refusal by a
	 * {@link TableViewListener} brings the former ones back, as in {@link #changeFilter(Runnable)}.
	 */
	private void changeSavedFilters(List<NamedFilter> filters) {
		List<NamedFilter> former = _savedFilters;
		orUndo(() -> setSavedFilters(filters), () -> setSavedFilters(former));
	}

	private void setSavedFilters(List<NamedFilter> filters) {
		_savedFilters = filters;
		_filterStore.save(_id, _savedFilters, filterCodec());
		fireColumnsChanged();
		fireFilterChanged();
	}

	private NamedFilter namedFilter(String id) {
		for (NamedFilter filter : namedFilters()) {
			if (filter.id().equals(id)) {
				return filter;
			}
		}
		return null;
	}

	/** The user's saved filter carrying the given name, or {@code null} if there is none. */
	private NamedFilter savedFilterNamed(String name) {
		ResKey label = ResKey.text(name);
		for (NamedFilter filter : _savedFilters) {
			if (label.equals(filter.label())) {
				return filter;
			}
		}
		return null;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A grouping naming a column that is not {@link Column#groupable() groupable} is ignored: the
	 * table keeps its grouping.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If the given grouping names a column this table does not have. The table then keeps
	 *         its grouping.
	 */
	@Override
	public void group(GroupSpec spec) {
		for (String name : spec.columns()) {
			ColumnLogic.require(_columns, name);
		}
		for (String name : spec.columns()) {
			if (!_columns.get(name).groupable()) {
				// A column the rows cannot be grouped by - one pinned to the end, one of content
				// computed per row - leaves the grouping as it is.
				return;
			}
		}
		_state.setGrouping(spec);
		pushOrder();
		_source.withGrouping(effectiveGrouping());
		persist();
		fireColumnsChanged();
	}

	@Override
	public void moveColumn(String column, int toIndex) {
		List<String> order = _state.getColumnOrder();
		int from = order.indexOf(column);
		if (from < 0 || isPinnedEnd(column) || isAbsent(column)) {
			return;
		}
		order.remove(from);
		order.add(orderIndex(toIndex), column);
		pushOrder();
		persist();
		fireColumnsChanged();
	}

	/**
	 * The index in the state's column order a column lands at that is moved to the given index of
	 * the displayed columns.
	 *
	 * <p>
	 * The columns pinned to the end trail the order, and a column moved to the very right lands in
	 * front of them. A column moved in front of a displayed column lands directly in front of it, so
	 * that the {@link #isAbsent(String) absent} columns keep their places relative to the displayed
	 * ones.
	 * </p>
	 *
	 * @param toIndex
	 *        The index among the displayed columns, without the moved one.
	 */
	private int orderIndex(int toIndex) {
		List<String> order = _state.getColumnOrder();
		List<String> shown = new ArrayList<>();
		for (String name : order) {
			if (!isAbsent(name) && !isPinnedEnd(name)) {
				shown.add(name);
			}
		}
		int target = Math.max(0, Math.min(toIndex, shown.size()));
		if (target < shown.size()) {
			return order.indexOf(shown.get(target));
		}
		if (shown.isEmpty()) {
			return unpinnedCount();
		}
		return order.indexOf(shown.get(shown.size() - 1)) + 1;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The columns the caller does not decide about keep their places: the ones that are not
	 * {@link Column#selectable() selectable} and the ones that are {@link #isAbsent(String) absent}.
	 * An absent column the user had hidden stays hidden.
	 * </p>
	 */
	@Override
	public void setColumnOrder(List<String> columns) {
		List<String> order = new ArrayList<>(columns.size());
		for (String column : columns) {
			Column<R, ?> definition = _columns.get(column);
			if (definition != null && decidesAbout(column) && !order.contains(column)) {
				order.add(column);
			}
		}
		// A column the caller cannot decide about keeps its place: an action column is not part of
		// the given arrangement, but dropping it would take its action away for good, and an absent
		// column is not even offered to the user, so the arrangement they made of it before stays.
		// Its place is kept relative to the columns around it - a leading column stays in front of
		// them all, a trailing one behind them all, however many the new arrangement holds.
		for (String name : keptColumns()) {
			order.add(insertPosition(name, order), name);
		}
		// The caller decided about every column they can decide about, so everything left out is
		// hidden on purpose - it must not come back as a "new" column on the next restore. An absent
		// column the user hid before stays hidden.
		Set<String> hidden = new LinkedHashSet<>();
		for (Map.Entry<String, Column<R, ?>> entry : _columns.entrySet()) {
			String name = entry.getKey();
			if (order.contains(name)) {
				continue;
			}
			if (isAbsent(name) ? _state.getHiddenColumns().contains(name) : entry.getValue().selectable()) {
				hidden.add(name);
			}
		}
		_state.setColumnOrder(order);
		_state.setHiddenColumns(hidden);
		fitArrangement();
		searchScopeChanged();
		pushOrder();
		persist();
		fireColumnsChanged();
	}

	/**
	 * The columns of the current order the user cannot {@link #decidesAbout(String) decide about},
	 * in order.
	 */
	private List<String> keptColumns() {
		List<String> result = new ArrayList<>();
		for (String name : _state.getColumnOrder()) {
			if (_columns.containsKey(name) && !decidesAbout(name)) {
				result.add(name);
			}
		}
		return result;
	}

	/**
	 * Where to re-insert a {@link #keptColumns() kept column} into a rearranged column order.
	 *
	 * @param name
	 *        The kept column, still at its old place in the current order.
	 * @param order
	 *        The new order built so far, holding the kept columns in front of the given one.
	 * @return The index to insert at: in front of everything if none of the column's predecessors
	 *         in the current order is part of the new order, behind everything if no column the
	 *         caller decides about followed it, otherwise behind as many columns as of its previous
	 *         predecessors are part of the new order.
	 */
	private int insertPosition(String name, List<String> order) {
		List<String> previous = _state.getColumnOrder();
		int index = previous.indexOf(name);
		int predecessors = 0;
		for (int n = 0; n < index; n++) {
			if (order.contains(previous.get(n))) {
				predecessors++;
			}
		}
		if (predecessors == 0) {
			return 0;
		}
		for (int n = index + 1; n < previous.size(); n++) {
			if (decidesAbout(previous.get(n))) {
				// Columns follow it, so keep it after its predecessors rather than at the very end.
				return predecessors;
			}
		}
		return order.size();
	}

	@Override
	public void resizeColumn(String column, int width) {
		if (isPinnedEnd(column)) {
			return;
		}
		_state.getWidths().put(column, width);
		persist();
		fireColumnsChanged();
	}

	@Override
	public void setColumnVisible(String column, boolean visible) {
		if (isPinnedEnd(column)) {
			return;
		}
		List<String> order = _state.getColumnOrder();
		boolean present = order.contains(column);
		if (visible && !present) {
			// In front of the columns pinned to the end, which trail the order.
			order.add(unpinnedCount(), column);
			_state.getHiddenColumns().remove(column);
		} else if (!visible && present) {
			order.remove(column);
			_state.getHiddenColumns().add(column);
		} else {
			return;
		}
		searchScopeChanged();
		pushOrder();
		persist();
		fireColumnsChanged();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The count refers to the displayed columns. The frozen prefix of the whole order ends behind
	 * the last of them, so that an {@link #isAbsent(String) absent} column in front of it is frozen
	 * as soon as it returns.
	 * </p>
	 */
	@Override
	public void setFrozenColumnCount(int count) {
		List<String> displayed = displayedOrder();
		int displayedCount = frozenPrefix(displayed, count);
		_state.setFrozenCount(
			displayedCount == 0 ? 0 : _state.getColumnOrder().indexOf(displayed.get(displayedCount - 1)) + 1);
		persist();
		fireColumnsChanged();
	}

	@Override
	public SortSpec defaultSort() {
		return new SortSpec(List.copyOf(_defaults.getSort()));
	}

	@Override
	public void resetToDefaults() {
		TableViewState defaults = _defaults.copy();
		_state.setColumnOrder(defaults.getColumnOrder());
		_state.setHiddenColumns(defaults.getHiddenColumns());
		_state.setWidths(defaults.getWidths());
		_state.setFrozenCount(defaults.getFrozenCount());
		_state.setSort(defaults.getSort());
		_state.setGrouping(defaults.getGrouping());
		fitArrangement();
		searchScopeChanged();
		pushOrder();
		// Also an empty grouping is handed over: it removes the one the user chose.
		_source.withGrouping(effectiveGrouping());
		persist();
		fireColumnsChanged();
	}

	/**
	 * The largest frozen prefix no longer than the requested one that ends behind a column the user
	 * may freeze.
	 *
	 * <p>
	 * A column declining to be {@link Column#frozenEligible() frozen} - an action column holding a
	 * button, say - must not be the one the frozen area ends with. Leading columns of that kind are
	 * carried along: they sit left of everything the user can decide about, so freezing anything at
	 * all includes them.
	 * </p>
	 *
	 * @param order
	 *        The columns the prefix is taken of.
	 * @param count
	 *        The requested number of frozen columns of the given order.
	 */
	private int frozenPrefix(List<String> order, int count) {
		int result = Math.max(0, Math.min(count, order.size()));
		while (result > 0) {
			Column<R, ?> last = _columns.get(order.get(result - 1));
			if (last == null || last.frozenEligible()) {
				return result;
			}
			result--;
		}
		return 0;
	}

	@Override
	public void setExpanded(Object rowKey, boolean expanded) {
		if (expanded) {
			_state.getExpanded().add(rowKey);
		} else {
			_state.getExpanded().remove(rowKey);
		}
		_source.setExpanded(rowKey, expanded);
	}

	@Override
	public void select(Selection selection) {
		_state.setSelection(selection);
		fireSelectionChanged();
	}

	@Override
	public void window(int page, int pageSize) {
		_state.setPage(page);
		_state.setPageSize(pageSize);
		fireRowsChanged(0, Integer.MAX_VALUE);
	}

	// ---- listeners ----

	@Override
	public void addListener(TableViewListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeListener(TableViewListener listener) {
		_listeners.remove(listener);
	}

	@Override
	public TableViewState state() {
		return _state;
	}

	/**
	 * Loads persisted personalization and merges it onto the current state: column order, widths
	 * and sort are reconciled against the columns that actually exist (stale columns dropped, new
	 * columns appended), and the persisted filters and search are applied to the row source.
	 *
	 * <p>
	 * Without a personalization to merge - no store, or nothing stored for this table yet - the
	 * configured defaults stay in effect, among them the
	 * {@link #DefaultTableView(List, RowSource, TableViewState, ViewStateStore, TableId, Collection, List, NamedFilterStore, String)
	 * initial named filter}, which is applied here. As soon as a personalization exists it wins,
	 * exactly as it does over the default sort and the initial grouping: a user who filtered by
	 * other criteria keeps them, and one who cleared the filter keeps the table unfiltered.
	 * </p>
	 */
	private void restore() {
		TableViewState persisted = _store == null || _id == null ? null : _store.load(_id, filterCodec());
		if (persisted == null) {
			applyInitialFilter();
			return;
		}

		List<String> order = new ArrayList<>();
		for (String name : persisted.getColumnOrder()) {
			if (_columns.containsKey(name) && !order.contains(name)) {
				order.add(name);
			}
		}
		Set<String> hidden = new LinkedHashSet<>();
		for (String name : persisted.getHiddenColumns()) {
			if (_columns.containsKey(name) && !order.contains(name)) {
				hidden.add(name);
			}
		}
		// A column the persisted state knows nothing about is one this table has gained since - it
		// appears, unless it is one of the columns that are offered but not displayed by default,
		// while a column the user hid stays hidden.
		for (String name : _columns.keySet()) {
			if (!order.contains(name) && !hidden.contains(name)) {
				if (_hiddenByDefault.contains(name)) {
					hidden.add(name);
				} else {
					order.add(name);
				}
			}
		}
		if (!order.isEmpty()) {
			_state.setColumnOrder(order);
			_state.setHiddenColumns(hidden);
		}

		for (Map.Entry<String, Integer> entry : persisted.getWidths().entrySet()) {
			if (_columns.containsKey(entry.getKey())) {
				_state.getWidths().put(entry.getKey(), entry.getValue());
			}
		}

		// Only a count the user chose is stored; without one the configured count stays in effect,
		// also when the configuration changed since.
		if (persisted.isFrozenCountPersonal()) {
			_state.setFrozenCount(Math.min(persisted.getFrozenCount(), _state.getColumnOrder().size()));
		}

		List<SortColumn> sort = knownSort(persisted.getSort());
		// An empty persisted sort means the user never sorted this table, so the configured
		// default order stays in effect.
		if (!sort.isEmpty()) {
			_state.setSort(sort);
		}

		GroupSpec grouping = knownGrouping(persisted.getGrouping());
		// An empty persisted grouping means the user never grouped this table, so the configured
		// initial grouping stays in effect. The constructor tells the source about the outcome.
		if (!grouping.columns().isEmpty()) {
			_state.setGrouping(grouping);
		}

		for (Map.Entry<String, FilterState> entry : persisted.getFilters().entrySet()) {
			Column<R, ?> column = _columns.get(entry.getKey());
			if (column != null && column.filter(ColumnFilterState.kindOf(entry.getValue())).isPresent()) {
				_state.getFilters().put(entry.getKey(), entry.getValue());
			}
		}

		TextFilterState search = persisted.getSearch();
		if (search != null && !search.isEmpty()) {
			_state.setSearch(search);
		}

		if (!_state.getFilters().isEmpty() || _state.getSearch() != null) {
			applyFilter();
		}
	}

	/**
	 * The given sort without the columns this table does not have or that cannot be sorted by.
	 */
	private List<SortColumn> knownSort(List<SortColumn> sort) {
		List<SortColumn> result = new ArrayList<>(sort.size());
		for (SortColumn sortColumn : sort) {
			Column<R, ?> column = _columns.get(sortColumn.column());
			if (column != null && column.sort().isPresent()) {
				result.add(sortColumn);
			}
		}
		return result;
	}

	/**
	 * The given grouping without the columns this table does not have or that the rows cannot be
	 * grouped by.
	 */
	private GroupSpec knownGrouping(GroupSpec grouping) {
		List<String> result = new ArrayList<>(grouping.columns().size());
		for (String name : grouping.columns()) {
			Column<R, ?> column = _columns.get(name);
			if (column != null && column.groupable()) {
				result.add(name);
			}
		}
		return result.size() == grouping.columns().size() ? grouping : new GroupSpec(result);
	}

	/**
	 * Filters the table by its initial named filter, if it has one that is offered.
	 *
	 * <p>
	 * The result is not persisted: until the user decides about the filtering themselves, this
	 * table has no personalization, so the next visit starts from the initial filter again - and
	 * follows it when its criteria have been redefined in the meantime.
	 * </p>
	 */
	private void applyInitialFilter() {
		if (_initialFilter == null) {
			return;
		}
		NamedFilter filter = namedFilter(_initialFilter);
		if (filter == null) {
			// A filter can be withheld at runtime, e.g. when all its criteria evaluate empty. The
			// table then displays everything instead of failing over a name nothing carries.
			return;
		}
		setCriteria(applicableCriteria(filter), filter.search());
		applyFilter();
	}

	/**
	 * Persists the current personalization, if a store is configured.
	 */
	private void persist() {
		if (_store != null && _id != null) {
			_state.setFrozenCountPersonal(_state.getFrozenCount() != _defaults.getFrozenCount());
			_store.save(_id, _state, filterCodec());
		}
	}

	/**
	 * A {@link FilterCodec} bridging this view's columns: it delegates a column's inner state to the
	 * {@link ColumnFilter#toJson(FilterState) filter} of its kind and stores the
	 * {@link ColumnFilterState#kind() kind} and the {@link ColumnFilterState#inverted() inversion}
	 * generically.
	 *
	 * <p>
	 * A stored state without {@link #KIND} - the form a state of a column with a single kind of
	 * filter was stored in - is read by the kinds of filter of the column in their order: the
	 * first kind whose {@link ColumnFilter#fromJson(Object)} accepts it is the kind of the restored
	 * state. A state naming a kind the column does not have is not restored.
	 * </p>
	 */
	private FilterCodec filterCodec() {
		return new FilterCodec() {
			@Override
			public Object toJson(String column, FilterState state) {
				Column<R, ?> definition = _columns.get(column);
				if (definition == null) {
					return null;
				}
				String kind = ColumnFilterState.kindOf(state);
				ColumnFilter<?> filter = definition.filter(kind).orElse(null);
				if (filter == null) {
					return null;
				}
				Object innerJson = filter.toJson(ColumnFilterState.innerOf(state));
				if (innerJson == null) {
					return null;
				}
				Map<String, Object> result = new LinkedHashMap<>();
				if (kind != null) {
					result.put(KIND, kind);
				}
				result.put(STATE, innerJson);
				if (ColumnFilterState.isInverted(state)) {
					result.put(INVERTED, Boolean.TRUE);
				}
				return result;
			}

			@Override
			public FilterState fromJson(String column, Object json) {
				Column<R, ?> definition = _columns.get(column);
				if (definition == null || !(json instanceof Map<?, ?> map)) {
					return null;
				}
				boolean inverted = Boolean.TRUE.equals(map.get(INVERTED));
				Object storedKind = map.get(KIND);
				if (storedKind == null) {
					// A state stored without its kind is one of the kinds the column offers: the first
					// one, in the column's order, that can read it.
					for (ColumnFilter<?> filter : definition.filters()) {
						FilterState inner = filter.fromJson(map.get(STATE));
						if (inner != null) {
							return ColumnFilterState.of(definition.filters(), filter.kind(), inner, inverted);
						}
					}
					return null;
				}
				String kind = String.valueOf(storedKind);
				ColumnFilter<?> filter = definition.filter(kind).orElse(null);
				if (filter == null) {
					return null;
				}
				FilterState inner = filter.fromJson(map.get(STATE));
				if (inner == null) {
					return null;
				}
				return ColumnFilterState.of(definition.filters(), kind, inner, inverted);
			}
		};
	}

	private void onRowsInvalidated(int from, int to) {
		fireRowsChanged(from, to);
	}

	private void fireColumnsChanged() {
		for (TableViewListener listener : List.copyOf(_listeners)) {
			listener.columnsChanged();
		}
	}

	private void fireFilterChanged() {
		for (TableViewListener listener : List.copyOf(_listeners)) {
			listener.filterChanged();
		}
	}

	private void fireRowsChanged(int from, int to) {
		for (TableViewListener listener : List.copyOf(_listeners)) {
			listener.rowCountChanged();
			listener.rowsChanged(from, to);
		}
	}

	private void fireSelectionChanged() {
		for (TableViewListener listener : List.copyOf(_listeners)) {
			listener.selectionChanged();
		}
	}

}
