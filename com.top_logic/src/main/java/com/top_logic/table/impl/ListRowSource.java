/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.FilterSpec;
import com.top_logic.table.FilterState;
import com.top_logic.table.GroupKey;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.MatchCounts;
import com.top_logic.table.Option;
import com.top_logic.table.Row;
import com.top_logic.table.RowSource;
import com.top_logic.table.RowSourceListener;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;

/**
 * In-memory {@link RowSource} over a fixed {@link List} of business objects, applying sort
 * and filter using the columns' {@link Column#sort() comparators} and
 * {@link Column#filter() predicates}.
 *
 * <p>
 * This implementation is a single, mutable live source: {@link #withOrder},
 * {@link #withFilter} and {@link #withGrouping} update the active specification in place,
 * recompute the displayed rows and notify listeners, returning {@code this}. (The
 * pure-derivation variant from the specification is only required for the query-backed
 * source and can be introduced there.)
 * </p>
 *
 * <p>
 * A non-empty {@link GroupSpec} buckets the filtered/sorted rows by the first grouping column's
 * value and emits an expandable {@link GroupRow group header} per bucket (which doubles as the
 * subtotal row) followed by the group's content. Each further grouping column nests a level of
 * groups into the groups of the level above; the data rows follow the headers of the innermost
 * level. A header has the {@link Row#depth() depth} of its level, the data rows the depth of the
 * number of grouping columns. A group is identified by the {@link GroupKey} of the values of all
 * levels down to its own, so that a nested group keeps its expansion state while a group above it
 * is collapsed.
 * </p>
 *
 * <p>
 * The groups of a level are ordered by the grouping column's own {@link Column#sort()
 * comparator}, a {@code null} group value last; the direction is taken from the {@link SortSpec}
 * if it sorts the grouping column, ascending otherwise. A grouping column without sort capability
 * keeps the groups in the order of the given rows - the order in which the first rows of the
 * groups appear in the backing list, whatever the {@link SortSpec} sorts by. Within a group, the
 * rows keep the order of the {@link SortSpec}.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 */
public class ListRowSource<R> implements RowSource<R> {

	private List<? extends R> _elements;

	private final Map<String, Column<R, ?>> _byName = new LinkedHashMap<>();

	private final Function<? super R, ?> _keyOf;

	private final List<RowSourceListener> _listeners = new ArrayList<>();

	private final Set<Object> _collapsed = new HashSet<>();

	private SortSpec _sort = SortSpec.NONE;

	private FilterSpec _filter = FilterSpec.NONE;

	private GroupSpec _grouping = GroupSpec.NONE;

	private List<Row<R>> _displayed;

	/**
	 * The {@link #_elements} the {@link #_filter} lets pass, in sort order - the list
	 * {@link #recompute()} builds the displayed rows from anyway, kept for {@link #matchCount()},
	 * {@link #matchingKeys()} and {@link #allRows()}.
	 */
	private List<R> _matching = List.of();

	/**
	 * If a grouping column has no sort capability, the position of each of the {@link #_matching}
	 * rows in the order of the backing list, by which the groups of such a column are ordered;
	 * {@code null} otherwise.
	 */
	private Map<R, Integer> _givenPosition;

	/**
	 * The keys of {@link #_matching}, for {@link #matchingKeys(Collection)}, or {@code null} until
	 * asked for after a {@link #recompute()}.
	 */
	private Set<Object> _matchingKeys;

	/**
	 * The number of {@link #_elements}, see {@link #dataCount()}.
	 *
	 * <p>
	 * Taken in {@link #recompute()} together with {@link #_matching}, so that the two counts
	 * describe the same elements even when the backing list - which is not copied - is changed
	 * without {@link #setElements(List) telling} this source.
	 * </p>
	 */
	private int _dataCount;

	/**
	 * Creates a {@link ListRowSource} using object identity as the row key.
	 *
	 * @param elements
	 *        The backing business objects (not copied).
	 * @param columns
	 *        The column definitions used for sorting and filtering.
	 */
	public ListRowSource(List<? extends R> elements, List<Column<R, ?>> columns) {
		this(elements, columns, Function.identity());
	}

	/**
	 * Creates a {@link ListRowSource}.
	 *
	 * @param elements
	 *        The backing business objects (not copied).
	 * @param columns
	 *        The column definitions used for sorting and filtering.
	 * @param keyOf
	 *        Extracts a stable {@link Row#key() row key} from a business object.
	 */
	public ListRowSource(List<? extends R> elements, List<Column<R, ?>> columns,
			Function<? super R, ?> keyOf) {
		_elements = elements;
		for (Column<R, ?> column : columns) {
			_byName.put(column.name(), column);
		}
		_keyOf = keyOf;
		recompute();
	}

	/**
	 * Replaces the backing business objects, recomputes the displayed rows and notifies
	 * listeners. Used to refresh the table when the underlying data changes (create / delete /
	 * external update).
	 */
	public void setElements(List<? extends R> elements) {
		_elements = elements;
		recompute();
		fireInvalidated();
	}

	/**
	 * The current backing business objects (unfiltered), in their source order.
	 */
	public List<? extends R> elements() {
		return _elements;
	}

	@Override
	public int size() {
		return _displayed.size();
	}

	@Override
	public int matchCount() {
		return _matching.size();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Tests every backing element against the given filter, as {@link #withFilter(FilterSpec)}
	 * would; the grouping does not matter, since the count is of the data rows, not of the group
	 * rows displayed around them.
	 * </p>
	 */
	@Override
	public int matchCount(FilterSpec filter) {
		Predicate<R> predicate = ColumnLogic.predicate(filter, _byName);
		if (predicate == null) {
			return _elements.size();
		}
		int result = 0;
		for (R element : _elements) {
			if (predicate.test(element)) {
				result++;
			}
		}
		return result;
	}

	@Override
	public int dataCount() {
		return _dataCount;
	}

	@Override
	public List<Object> matchingKeys() {
		List<Object> result = new ArrayList<>(_matching.size());
		for (R element : _matching) {
			result.add(_keyOf.apply(element));
		}
		return result;
	}

	@Override
	public Set<Object> matchingKeys(Collection<?> keys) {
		Set<Object> result = new LinkedHashSet<>();
		if (keys.isEmpty()) {
			return result;
		}
		Set<Object> matching = _matchingKeys;
		if (matching == null) {
			matching = new HashSet<>();
			for (R element : _matching) {
				matching.add(_keyOf.apply(element));
			}
			_matchingKeys = matching;
		}
		for (Object key : keys) {
			if (matching.contains(key)) {
				result.add(key);
			}
		}
		return result;
	}

	@Override
	public List<Row<R>> window(int from, int to) {
		int lo = Math.max(0, from);
		int hi = Math.min(_displayed.size(), to);
		if (lo >= hi) {
			return List.of();
		}
		return List.copyOf(_displayed.subList(lo, hi));
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The members of a collapsed group follow its header, as those of an expanded one do.
	 * </p>
	 */
	@Override
	public List<Row<R>> allRows() {
		return _grouping.columns().isEmpty() ? List.copyOf(_displayed) : groupedRows(_matching, true);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The data rows are the ones for the {@link #elements() backing business objects}, whatever the
	 * filter and the collapsed groups display of them.
	 * </p>
	 */
	@Override
	public Map<Object, R> containedData(Collection<?> keys) {
		Map<Object, R> result = new LinkedHashMap<>();
		if (keys.isEmpty()) {
			return result;
		}
		Set<Object> wanted = new HashSet<>(keys);
		Map<Object, R> found = new HashMap<>();
		for (R element : _elements) {
			Object key = _keyOf.apply(element);
			if (wanted.contains(key)) {
				found.put(key, element);
			}
		}
		for (Object key : keys) {
			R element = found.get(key);
			if (element != null) {
				// The key of the row itself, which may be another instance than the given one.
				result.put(_keyOf.apply(element), element);
			}
		}
		return result;
	}

	/**
	 * {@inheritDoc}
	 *
	 * @throws IllegalArgumentException
	 *         If the given order names a column this source does not have.
	 */
	@Override
	public RowSource<R> withOrder(SortSpec sort) {
		for (SortColumn sortColumn : sort.columns()) {
			ColumnLogic.require(_byName, sortColumn.column());
		}
		_sort = sort;
		recompute();
		fireInvalidated();
		return this;
	}

	@Override
	public RowSource<R> withFilter(FilterSpec filter) {
		_filter = filter;
		recompute();
		fireInvalidated();
		return this;
	}

	/**
	 * {@inheritDoc}
	 *
	 * @throws IllegalArgumentException
	 *         If the given grouping names a column this source does not have.
	 */
	@Override
	public RowSource<R> withGrouping(GroupSpec grouping) {
		for (String name : grouping.columns()) {
			ColumnLogic.require(_byName, name);
		}
		_grouping = grouping;
		recompute();
		fireInvalidated();
		return this;
	}

	@Override
	public MatchCounts matchCounts(String column) {
		FilterState state = _filter.byColumn().get(column);
		return matchCounts(column, state == null ? null : ColumnFilterState.kindOf(state));
	}

	@Override
	public MatchCounts matchCounts(String column, String kind) {
		Column<R, ?> definition = _byName.get(column);
		if (definition == null) {
			return MatchCounts.NONE;
		}
		// Facet counts reflect every other active criterion - the other columns' filters and the
		// search - but not this column's own filter, so an option's count tells how many rows it
		// would yield given the rest of the current criteria.
		Predicate<R> others = ColumnLogic.predicate(_filter, _byName, column);
		Map<Object, Integer> counts = new HashMap<>();
		for (R element : _elements) {
			if (others == null || others.test(element)) {
				addFacetCounts(definition, kind, element, counts);
			}
		}
		List<? extends R> elements = _elements;
		return new MatchCounts() {
			private List<Object> _values;

			@Override
			public int count(Object optionValue) {
				Integer count = counts.get(optionValue);
				return count == null ? 0 : count.intValue();
			}

			@Override
			public boolean isAvailable() {
				return true;
			}

			@Override
			public List<Object> values() {
				if (_values == null) {
					_values = facetValues(definition, kind, elements);
				}
				return _values;
			}
		};
	}

	/**
	 * The distinct facet keys of the given column over the given rows, in the
	 * {@link ColumnFilter#facetOrder() order of the filter}, the column's ascending sort order, or
	 * in the order of their first occurrence for a column that cannot be sorted,
	 * followed by {@link Option#NO_VALUE} if a cell holds no value.
	 */
	private static <R, V> List<Object> facetValues(Column<R, V> column, String kind, List<? extends R> elements) {
		Set<Object> keys = new LinkedHashSet<>();
		Optional<ColumnFilter<V>> filter = column.filter(kind);
		for (R element : elements) {
			V value = column.value(element);
			if (filter.isPresent()) {
				keys.addAll(filter.get().facetKeys(value));
			} else if (value != null) {
				keys.add(value);
			}
		}
		// The option standing for no value is no value of the column: it is not sorted with them,
		// but follows them.
		boolean noValue = keys.remove(Option.NO_VALUE);
		List<Object> result = new ArrayList<>(keys);
		Comparator<Object> facetOrder = filter.isPresent() ? filter.get().facetOrder() : null;
		Comparator<Object> order = facetOrder != null ? facetOrder : ColumnLogic.valueOrder(column);
		if (order != null) {
			result.sort(order);
		}
		if (noValue) {
			result.add(Option.NO_VALUE);
		}
		return Collections.unmodifiableList(result);
	}

	private static <R, V> void addFacetCounts(Column<R, V> column, String kind, R element,
			Map<Object, Integer> counts) {
		V value = column.value(element);
		Optional<ColumnFilter<V>> filter = column.filter(kind);
		if (filter.isPresent()) {
			// A count is a number of rows: a cell holding a value twice counts once for it.
			for (Object key : new LinkedHashSet<>(filter.get().facetKeys(value))) {
				counts.merge(key, Integer.valueOf(1), Integer::sum);
			}
		} else if (value != null) {
			counts.merge(value, Integer.valueOf(1), Integer::sum);
		}
	}

	@Override
	public void setExpanded(Object rowKey, boolean expanded) {
		if (_grouping.columns().isEmpty()) {
			return;
		}
		boolean changed = expanded ? _collapsed.remove(rowKey) : _collapsed.add(rowKey);
		if (changed) {
			recompute();
			fireInvalidated();
		}
	}

	@Override
	public void addListener(RowSourceListener listener) {
		_listeners.add(listener);
	}

	@Override
	public void removeListener(RowSourceListener listener) {
		_listeners.remove(listener);
	}

	/**
	 * Recomputes the displayed rows by filtering then sorting the backing elements.
	 */
	private void recompute() {
		Predicate<R> predicate = ColumnLogic.predicate(_filter, _byName);
		List<R> rows = new ArrayList<>();
		for (R element : _elements) {
			if (predicate == null || predicate.test(element)) {
				rows.add(element);
			}
		}
		_givenPosition = givenPosition(rows);
		Comparator<R> order = ColumnLogic.comparator(_sort, _byName);
		if (order != null) {
			rows.sort(order);
		}
		_matching = rows;
		_matchingKeys = null;
		_dataCount = _elements.size();
		_displayed = _grouping.columns().isEmpty() ? flatRows(rows) : groupedRows(rows, false);
	}

	/**
	 * The position of each of the given rows in their order, or {@code null} if the rows are not
	 * grouped or every grouping column has its own order.
	 *
	 * @param rows
	 *        The filtered rows in the order of the backing list, before they are sorted.
	 */
	private Map<R, Integer> givenPosition(List<R> rows) {
		boolean needed = false;
		for (String name : _grouping.columns()) {
			if (_byName.get(name).sort().isEmpty()) {
				needed = true;
				break;
			}
		}
		if (!needed) {
			return null;
		}
		Map<R, Integer> result = new IdentityHashMap<>();
		for (R row : rows) {
			result.putIfAbsent(row, result.size());
		}
		return result;
	}

	private List<Row<R>> flatRows(List<R> rows) {
		List<Row<R>> displayed = new ArrayList<>(rows.size());
		for (R row : rows) {
			displayed.add(new DataRow<>(_keyOf.apply(row), row));
		}
		return displayed;
	}

	/**
	 * The group headers of all grouping levels with the data rows of the expanded groups (of all
	 * groups, if requested).
	 *
	 * @param rows
	 *        The filtered and sorted rows.
	 * @param all
	 *        Whether the content of collapsed groups is included, too.
	 */
	private List<Row<R>> groupedRows(List<R> rows, boolean all) {
		List<Row<R>> displayed = new ArrayList<>();
		addGroups(displayed, rows, List.of(), all);
		return displayed;
	}

	/**
	 * Buckets the (already filtered and sorted) rows by the value of the grouping column of the
	 * level below the given group path and adds an expandable group header per bucket, followed by
	 * its content when expanded: the groups of the next level or, at the innermost level, its data
	 * rows.
	 *
	 * <p>
	 * The buckets are ordered by {@link ColumnLogic#groupComparator(Column, SortSpec)}; for a
	 * grouping column without sort capability they keep the order of the given rows, see
	 * {@link #_givenPosition}, whatever the rows are sorted by. The rows within a bucket keep the
	 * order of the sorted input.
	 * </p>
	 *
	 * @param displayed
	 *        The rows to add to.
	 * @param rows
	 *        The rows of the enclosing group, all rows at the outermost level.
	 * @param path
	 *        The values of the enclosing group's {@link GroupKey}, empty at the outermost level.
	 * @param all
	 *        Whether the content of collapsed groups is added, too.
	 */
	private void addGroups(List<Row<R>> displayed, List<R> rows, List<Object> path, boolean all) {
		List<String> grouping = _grouping.columns();
		int level = path.size();
		Column<R, ?> groupColumn = _byName.get(grouping.get(level));
		Map<Object, List<R>> buckets = new LinkedHashMap<>();
		for (R row : rows) {
			buckets.computeIfAbsent(groupColumn.value(row), key -> new ArrayList<>()).add(row);
		}
		List<Map.Entry<Object, List<R>>> ordered = new ArrayList<>(buckets.entrySet());
		Comparator<Object> groupOrder = ColumnLogic.groupComparator(groupColumn, _sort);
		if (groupOrder != null) {
			ordered.sort(Map.Entry.comparingByKey(groupOrder));
		} else if (_givenPosition != null) {
			Map<Object, Integer> rank = new HashMap<>();
			for (Map.Entry<Object, List<R>> bucket : ordered) {
				int first = Integer.MAX_VALUE;
				for (R member : bucket.getValue()) {
					first = Math.min(first, _givenPosition.get(member).intValue());
				}
				rank.put(bucket.getKey(), Integer.valueOf(first));
			}
			ordered.sort(Comparator.comparingInt(bucket -> rank.get(bucket.getKey()).intValue()));
		}
		boolean innermost = level + 1 == grouping.size();
		for (Map.Entry<Object, List<R>> bucket : ordered) {
			List<Object> values = new ArrayList<>(level + 1);
			values.addAll(path);
			values.add(bucket.getKey());
			GroupKey key = new GroupKey(values);
			List<R> members = bucket.getValue();
			boolean expanded = !_collapsed.contains(key);
			displayed.add(new GroupRow<>(new SimpleGroup<>(key, members), level, expanded));
			if (expanded || all) {
				if (innermost) {
					for (R member : members) {
						displayed.add(new DataRow<>(_keyOf.apply(member), member, level + 1));
					}
				} else {
					addGroups(displayed, members, values, all);
				}
			}
		}
	}

	private void fireInvalidated() {
		for (RowSourceListener listener : List.copyOf(_listeners)) {
			listener.rowsInvalidated(0, Integer.MAX_VALUE);
		}
	}

}
