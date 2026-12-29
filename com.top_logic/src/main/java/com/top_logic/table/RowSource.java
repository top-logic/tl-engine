/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A windowed sequence of displayed {@link Row}s - the green-field replacement for
 * {@code TableModel} / {@code ObjectTableModel} / {@code TreeTableModel}.
 *
 * <p>
 * Unlike the legacy model, a {@link RowSource} never requires full materialization: it
 * exposes a {@link #size() count} and a {@link #window(int, int) window} so that data can
 * be served lazily and sort/filter/grouping can be pushed down to the data tier.
 * Sorting, filtering and grouping derive new, independent views via
 * {@link #withOrder}/{@link #withFilter}/{@link #withGrouping}.
 * </p>
 *
 * <p>
 * Three intended implementations: an in-memory list source, a query-backed source
 * (count + windowed fetch with pushdown), and a tree source (flattening a
 * {@link TreeStructure}). All three expose the same windowed API, so the UI tier never
 * branches on flat vs. tree vs. grouped.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 */
public interface RowSource<R> {

	/**
	 * The number of currently displayed rows (data plus synthetic group/aggregate rows)
	 * after sort, filter, grouping and expansion.
	 */
	int size();

	/**
	 * Value of {@link #matchCount()}, {@link #matchCount(FilterSpec)} and {@link #dataCount()} for
	 * a source that cannot tell its count.
	 */
	int UNKNOWN_COUNT = -1;

	/**
	 * The number of data rows the current filter lets pass.
	 *
	 * <p>
	 * Counts the business objects, not the {@link #size() displayed rows}: a group header or an
	 * aggregate row is not counted, a data row inside a collapsed group or tree node is.
	 * </p>
	 *
	 * @return The count, or {@link #UNKNOWN_COUNT} for a source that would have to load what it
	 *         displays lazily to tell it.
	 */
	default int matchCount() {
		return UNKNOWN_COUNT;
	}

	/**
	 * The number of data rows the given filter would let pass.
	 *
	 * <p>
	 * The count is that of {@link #matchCount()} for a source the given filter were
	 * {@link #withFilter(FilterSpec) applied} to, but the filter is not applied: the result is
	 * independent of the current filter, sort, grouping and expansion of this source, and asking for
	 * it leaves all of them - the {@link #size() displayed rows} and their {@link #window(int, int)
	 * windows} included - as they are. This tells how many rows a filter would select before the
	 * user switches to it, e.g. for a filter offered under a name.
	 * </p>
	 *
	 * @param filter
	 *        The filter to count the rows of, in place of the current one.
	 * @return The count, or {@link #UNKNOWN_COUNT} for a source that would have to load what it
	 *         displays lazily to tell it.
	 *
	 * @see #matchCount()
	 */
	default int matchCount(FilterSpec filter) {
		return UNKNOWN_COUNT;
	}

	/**
	 * The number of data rows regardless of the current filter.
	 *
	 * @return The count, or {@link #UNKNOWN_COUNT} for a source that would have to load what it
	 *         displays lazily to tell it.
	 *
	 * @see #matchCount()
	 */
	default int dataCount() {
		return UNKNOWN_COUNT;
	}

	/**
	 * The {@link Row#key() keys} of the data rows the current filter lets pass, in the order of the
	 * current sort.
	 *
	 * <p>
	 * These are the rows {@link #matchCount()} counts: a data row inside a collapsed group or tree
	 * node belongs to them. A source that cannot tell them without loading what it displays lazily
	 * answers the data rows it {@link #window(int, int) displays}.
	 * </p>
	 */
	default List<Object> matchingKeys() {
		List<Object> result = new ArrayList<>();
		for (Row<R> row : window(0, size())) {
			if (row.kind() == RowKind.DATA) {
				result.add(row.key());
			}
		}
		return result;
	}

	/**
	 * The given keys that belong to a row the current filter lets pass.
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to check.
	 * @return The keys among the given ones that are {@link #matchingKeys() matching keys}, in the
	 *         order they are given.
	 */
	default Set<Object> matchingKeys(Collection<?> keys) {
		Set<Object> matching = new HashSet<>(matchingKeys());
		Set<Object> result = new LinkedHashSet<>();
		for (Object key : keys) {
			if (matching.contains(key)) {
				result.add(key);
			}
		}
		return result;
	}

	/**
	 * The displayed rows in the half-open index range {@code [from, to)}, clamped to
	 * {@code [0, size())}.
	 */
	List<Row<R>> window(int from, int to);

	/**
	 * All rows of this source in display order, as if every group and every tree node were
	 * expanded - the rows a collapsed group or node hides included.
	 *
	 * <p>
	 * Sort and filter apply as for the {@link #window(int, int) displayed rows}, and every row keeps
	 * its own {@link Row#expanded() expansion state}, so a consumer that needs the whole data - an
	 * export - can tell which rows the display currently hides. The default is the displayed rows;
	 * a source whose rows cannot all be enumerated (an infinite tree) answers those as well.
	 * </p>
	 */
	default List<Row<R>> allRows() {
		return window(0, size());
	}

	/**
	 * The given row keys that belong to a data row of this source, in the order they are given.
	 *
	 * <p>
	 * This is about the data, not about what is {@link #window(int, int) displayed}: a row the
	 * filter hides, or one inside a collapsed group or tree node, still belongs to the source. A key
	 * that is not returned names an object that is gone from the data.
	 * </p>
	 *
	 * <p>
	 * A returned key is the {@link Row#key() key} of the row itself, which may be another instance
	 * than the given key it is equal to: the rows of an edited object and of the object itself, for
	 * instance, are keyed by equal objects. Who keeps the returned keys works with the rows of this
	 * source.
	 * </p>
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to check.
	 * @return The keys of the data rows of this source equal to one of the given keys, in the order
	 *         the given keys have.
	 *
	 * @see #containedData(Collection)
	 */
	default Set<Object> containedKeys(Collection<?> keys) {
		return new LinkedHashSet<>(containedData(keys).keySet());
	}

	/**
	 * The {@link Row#data() business objects} of the data rows of this source that have one of the
	 * given keys.
	 *
	 * <p>
	 * This finds the rows {@link #containedKeys(Collection)} answers for, displayed or not. All
	 * given keys are looked up together, so that a caller having many keys asks once for all of
	 * them.
	 * </p>
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to look up.
	 * @return The business objects by the {@link #containedKeys(Collection) contained keys}, in the
	 *         order the given keys have.
	 */
	Map<Object, R> containedData(Collection<?> keys);

	/**
	 * A view of this source with the given sort order applied.
	 */
	RowSource<R> withOrder(SortSpec sort);

	/**
	 * A view of this source with the given filter applied.
	 */
	RowSource<R> withFilter(FilterSpec filter);

	/**
	 * A view of this source with the given grouping applied.
	 */
	RowSource<R> withGrouping(GroupSpec grouping);

	/**
	 * Per-option facet counts for the given option-style filtered column, or
	 * {@link MatchCounts#NONE} if counting is unavailable.
	 *
	 * <p>
	 * The counts are those of the active {@link Column#filters() kind of filter} of the column:
	 * the one its current {@link ColumnFilterState} names, the first one while the column is not
	 * filtered.
	 * </p>
	 *
	 * @see #matchCounts(String, String)
	 */
	default MatchCounts matchCounts(String column) {
		return MatchCounts.NONE;
	}

	/**
	 * Per-option facet counts for the given column, as the given {@link ColumnFilter#kind() kind of
	 * filter} of it buckets the values, or {@link MatchCounts#NONE} if counting is unavailable.
	 *
	 * @param column
	 *        The name of the column.
	 * @param kind
	 *        The kind of filter, {@code null} for the first one of the column.
	 */
	default MatchCounts matchCounts(String column, String kind) {
		return MatchCounts.NONE;
	}

	/**
	 * Expands or collapses the row with the given {@link Row#key() key} (a tree node or a
	 * collapsible group header).
	 */
	void setExpanded(Object rowKey, boolean expanded);

	/**
	 * The tree the rows of this source form, {@code null} for a source whose rows form none.
	 *
	 * <p>
	 * A flat list and a grouped one have no hierarchy of their own: a group header row stands for
	 * no object its members are the children of.
	 * </p>
	 */
	default RowHierarchy<R> hierarchy() {
		return null;
	}

	/**
	 * Registers a listener notified when the displayed rows change.
	 */
	void addListener(RowSourceListener listener);

	/**
	 * Unregisters a previously {@link #addListener(RowSourceListener) registered} listener.
	 */
	void removeListener(RowSourceListener listener);

}
