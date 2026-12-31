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

import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.util.Resources;
import com.top_logic.table.filter.TextFilterState;

/**
 * The single binding object the UI tier talks to: composes a column model, a
 * {@link RowSource} and a {@link TableViewState} into a windowed, command-driven view.
 *
 * <p>
 * It answers exactly what a viewport needs - column descriptors, a row count, a row
 * window and per-cell content - and accepts the small set of commands a UI issues,
 * which it implements by mutating the {@link TableViewState} and re-deriving the
 * {@link RowSource}. Incremental changes are reported through {@link TableViewListener}.
 * The {@link #state()} is both persisted and used to seed the client.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 */
public interface TableView<R> {

	// ---- structure ----

	/**
	 * The visible columns, in display order.
	 *
	 * <p>
	 * The columns {@link Column#pinnedEnd() pinned} to the end of the table trail that order,
	 * whatever arrangement is made of the others, and the {@link #frozenColumnCount() frozen
	 * prefix} counts none of them.
	 * </p>
	 */
	List<ColumnView> columns();

	/**
	 * The number of leading frozen (fixed) columns.
	 */
	int frozenColumnCount();

	/**
	 * All columns the table can display - the {@link #columns() visible} ones in display order,
	 * followed by the hidden ones - each flagged whether it is currently displayed.
	 *
	 * <p>
	 * This is what a column selection UI offers; the choice it produces is applied through
	 * {@link #setColumnOrder(List)}, and {@link #resetToDefaults()} returns to the arrangement the
	 * table is defined with.
	 * </p>
	 */
	List<ColumnOption> columnOptions();

	/**
	 * The columns that currently do not exist for this table.
	 *
	 * @see #setAbsentColumns(Set)
	 */
	Set<String> absentColumns();

	/**
	 * Sets the columns that currently do not exist for this table, e.g. because a condition on
	 * their existence does not hold at the moment.
	 *
	 * <p>
	 * An absent column is neither {@link #columns() displayed} nor {@link #columnOptions() offered}
	 * by the column selection. It is not a user choice like a hidden column, so it is no part of
	 * the {@link #state() personalization}: setting the absent columns persists nothing, and the
	 * user's arrangement of an absent column - its place in the order, whether it is shown, its
	 * width, whether it is frozen - is kept, so that it applies again as soon as the column exists
	 * again. The commands working on the displayed columns ({@link #moveColumn(String, int)},
	 * {@link #setColumnOrder(List)}, {@link #setFrozenColumnCount(int)}) leave the absent columns
	 * where they are, and {@link #resetToDefaults()} does not make them appear.
	 * </p>
	 *
	 * <p>
	 * A sort, a column filter or a grouping by an absent column is kept in the state, but does not
	 * take effect while the column is absent, since the user can neither see nor change it: the
	 * rows are ordered by the remaining sort columns, filtered by the filters of the existing
	 * columns, and grouped by the remaining grouping columns. The search examines the displayed
	 * columns only. All of it takes effect again as soon as the column exists again.
	 * </p>
	 *
	 * <p>
	 * A change of the absent columns is reported to the {@link TableViewListener#columnsChanged()
	 * listeners} as a change of the columns.
	 * </p>
	 *
	 * @param columns
	 *        The names of the absent columns, replacing the ones set before. An empty set lets all
	 *        columns exist.
	 */
	void setAbsentColumns(Set<String> columns);

	// ---- data window ----

	/**
	 * The total number of displayed rows.
	 */
	int rowCount();

	/**
	 * The number of data rows the table is filtered to - by its column filters, its search and the
	 * named filter applied.
	 *
	 * <p>
	 * Unlike the {@link #rowCount() displayed rows}, this counts business objects: a group header
	 * is not counted, a row inside a collapsed group is.
	 * </p>
	 *
	 * @return The count, or {@link RowSource#UNKNOWN_COUNT} when the rows cannot be counted
	 *         without loading them.
	 *
	 * @see RowSource#matchCount()
	 */
	default int matchCount() {
		return RowSource.UNKNOWN_COUNT;
	}

	/**
	 * The number of data rows of the table, regardless of what it is filtered by.
	 *
	 * @return The count, or {@link RowSource#UNKNOWN_COUNT} when the rows cannot be counted
	 *         without loading them.
	 *
	 * @see RowSource#dataCount()
	 */
	default int dataCount() {
		return RowSource.UNKNOWN_COUNT;
	}

	/**
	 * The {@link Row#key() keys} of the data rows the table is filtered to, in sort order - the
	 * rows {@link #matchCount()} counts, the members of a collapsed group included.
	 *
	 * <p>
	 * This is the set a "select all" acts on.
	 * </p>
	 *
	 * @see RowSource#matchingKeys()
	 */
	default List<Object> matchingKeys() {
		List<Object> result = new ArrayList<>();
		for (Row<R> row : rows(0, rowCount())) {
			if (row.kind() == RowKind.DATA) {
				result.add(row.key());
			}
		}
		return result;
	}

	/**
	 * The given keys that belong to a {@link #matchingKeys() matching} row.
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to check.
	 * @return The matching keys among the given ones, in the order they are given.
	 *
	 * @see RowSource#matchingKeys(Collection)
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
	 * The displayed rows in the half-open index range {@code [from, to)}.
	 */
	List<Row<R>> rows(int from, int to);

	/**
	 * All rows of this table in display order, the ones collapsed groups and tree nodes hide
	 * included.
	 *
	 * @see RowSource#allRows()
	 */
	List<Row<R>> allRows();

	/**
	 * The tree the rows of this table form, {@code null} for a table whose rows form none.
	 *
	 * @see RowSource#hierarchy()
	 */
	default RowHierarchy<R> hierarchy() {
		return null;
	}

	/**
	 * The given row keys that belong to a data row of this table, whether that row is displayed or
	 * hidden by a filter, a collapsed group or a collapsed tree node.
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to check.
	 * @return The keys of the data rows of this table equal to one of the given keys, in the order
	 *         the given keys have; a returned key is the key of the row itself, see
	 *         {@link RowSource#containedKeys(Collection)}.
	 *
	 * @see RowSource#containedKeys(Collection)
	 */
	Set<Object> containedKeys(Collection<?> keys);

	/**
	 * The {@link Row#data() business objects} of the data rows of this table that have one of the
	 * given keys, whether the row is displayed or hidden by a filter, a collapsed group or a
	 * collapsed tree node.
	 *
	 * @param keys
	 *        The {@link Row#key() row keys} to look up.
	 * @return The business objects by the {@link #containedKeys(Collection) contained keys}, in the
	 *         order the given keys have.
	 *
	 * @see RowSource#containedData(Collection)
	 */
	Map<Object, R> containedData(Collection<?> keys);

	/**
	 * The content of the given row's cell in the named column.
	 */
	CellContent cell(Row<R> row, String column);

	/**
	 * Brings the display of the given row's cell in the named column up to date, see
	 * {@link Column#updateCell(Object, Object)}.
	 *
	 * @param display
	 *        What was created to display the {@link #cell(Row, String) content} of the cell.
	 * @return Whether the display stays; <code>false</code>, the default, if the cell must be
	 *         rendered again.
	 */
	default boolean updateCell(Row<R> row, String column, Object display) {
		return false;
	}

	/**
	 * The definition of the named column, or {@code null} if this table has no such column.
	 *
	 * <p>
	 * A consumer that needs more of a column than its {@link #cell(Row, String) rendered content} -
	 * the typed {@link Column#value(Object) value} an export writes, say - asks for the definition
	 * here.
	 * </p>
	 */
	Column<R, ?> column(String column);

	/**
	 * The text the header row of the given group shows for the value the group stands for.
	 *
	 * <p>
	 * The value is written as the column the rows are grouped by at the group's level displays it.
	 * A column that displays its values by a control rather than a text writes the value by its
	 * label. A group of the rows that have {@link Column#isNoValue(Object) no value} in the grouping
	 * column is written by the column's {@link Column#emptyGroupLabel() label of an empty group}.
	 * The number of rows in the group, which the header shows next to the value, is not part of the
	 * text.
	 * </p>
	 *
	 * @param group
	 *        The group of a {@link RowKind#GROUP_HEADER group header} row.
	 * @return The text, empty if the group stands for no value of a grouping column.
	 */
	default String groupText(Group<R> group) {
		List<Object> values = group.key().values();
		List<String> grouping = state().getGrouping().columns();
		int level = values.size() - 1;
		if (level < 0 || level >= grouping.size()) {
			return "";
		}
		Column<R, ?> groupColumn = column(grouping.get(level));
		if (groupColumn == null) {
			return "";
		}
		Object value = values.get(level);
		if (Column.isNoValue(value)) {
			return Resources.getInstance().getString(groupColumn.emptyGroupLabel());
		}
		CellContent content = renderGroupValue(groupColumn, value);
		String text = "";
		if (content instanceof CellContent.Text plain) {
			text = plain.text();
		} else if (content instanceof CellContent.Labeled labeled) {
			text = labeled.text();
		}
		if ((text == null || text.isEmpty()) && value != null) {
			// The column displays its values by a control rather than a text.
			return MetaLabelProvider.INSTANCE.getLabel(value);
		}
		return text == null ? "" : text;
	}

	/**
	 * Renders a group value through the renderer of the column it was taken from.
	 *
	 * @implNote The value is a group key value of this very column, hence of its value type.
	 */
	@SuppressWarnings("unchecked")
	private static <R, V> CellContent renderGroupValue(Column<R, V> column, Object value) {
		return column.renderer().render((V) value);
	}

	/**
	 * The CSS class marking the given row as a whole, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier puts it on the row's element, so that a row can be highlighted by what its row
	 * object is (e.g. by its state). The cells keep the column-level class
	 * {@link Column#cssClass()} and their own {@link #cellCssClass(Row, String) cell class}.
	 * </p>
	 *
	 * @see #cellCssClass(Row, String)
	 */
	default String rowCssClass(Row<R> row) {
		return null;
	}

	/**
	 * The CSS class marking the given row's cell in the named column, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier puts it on the cell's element, so that a single cell can be highlighted by the row
	 * it is in, see {@link Column#cssClass(Object)}. It is added to the column-level class
	 * {@link Column#cssClass()}, it does not replace it.
	 * </p>
	 *
	 * @see #rowCssClass(Row)
	 */
	default String cellCssClass(Row<R> row, String column) {
		return null;
	}

	/**
	 * The color role of the given row as a whole, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier draws the row tinted in that role, so that a row can be marked by what its row
	 * object is (e.g. by its state). The role is independent of the {@link #rowCssClass(Row) CSS
	 * class}, which stays the application's own styling hook. A cell with a
	 * {@link #cellColor(Row, String) role of its own} is drawn in its own role.
	 * </p>
	 *
	 * @see #cellColor(Row, String)
	 */
	default ValueColor rowColor(Row<R> row) {
		return null;
	}

	/**
	 * The color role of the given row's cell in the named column, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier draws the cell tinted in that role, so that a single cell can be marked by the row
	 * it is in, see {@link Column#color(Object)}. The role is independent of the
	 * {@link #cellCssClass(Row, String) CSS class}, which stays the application's own styling
	 * hook.
	 * </p>
	 *
	 * @see #rowColor(Row)
	 */
	default ValueColor cellColor(Row<R> row, String column) {
		return null;
	}

	/**
	 * The {@link Column#filters() kinds of filter} of the named column, empty if the column is
	 * unknown or not filterable. Used by a UI tier (together with
	 * {@link #columnMatchCounts(String, String)} and the current {@link #state()}) to build a filter
	 * editor.
	 */
	List<? extends ColumnFilter<?>> columnFilters(String column);

	/**
	 * Facet counts for the named column, as its active kind of filter buckets the values, or
	 * {@link MatchCounts#NONE} if unavailable.
	 *
	 * @see RowSource#matchCounts(String)
	 */
	MatchCounts columnMatchCounts(String column);

	/**
	 * Facet counts for the named column, as the given kind of filter of it buckets the values, or
	 * {@link MatchCounts#NONE} if unavailable.
	 *
	 * @param column
	 *        The name of the column.
	 * @param kind
	 *        The {@link ColumnFilter#kind()}, {@code null} for the first filter of the column.
	 *
	 * @see RowSource#matchCounts(String, String)
	 */
	MatchCounts columnMatchCounts(String column, String kind);

	// ---- named filters ----

	/**
	 * The filter criteria this table offers under a name: the ones its definition
	 * {@link NamedFilter.Origin#DECLARED declares} first, then the ones the user
	 * {@link #saveNamedFilter(String) saved}.
	 */
	List<NamedFilter> namedFilters();

	/**
	 * The {@link #namedFilters() named filter} whose criteria the table is filtered by, or
	 * {@code null} if it is filtered by none of them.
	 *
	 * <p>
	 * The result is derived from the live filter state, not remembered: it is a named filter
	 * {@link NamedFilter#matches(java.util.Map, TextFilterState) matching} the current column
	 * filters and search term, so it is found as well when the user reached those criteria through
	 * the filter editors, and it is gone as soon as they change a criterion that filter is made of.
	 * A text searched for on top of a filter that names none of its own is no such criterion: it
	 * narrows the rows that filter selects, which goes on being the active one.
	 * </p>
	 *
	 * <p>
	 * Where several filters match - one naming the searched term, one saying nothing about the
	 * search - the one naming the term is the result: it describes the displayed rows completely,
	 * the other only their columns. Among equally specific matches the {@link #namedFilters()
	 * offered order} decides.
	 * </p>
	 */
	NamedFilter activeNamedFilter();

	/**
	 * Filters the table by exactly the criteria of the {@link #namedFilters() named filter} with
	 * the given {@link NamedFilter#id() identifier}.
	 *
	 * <p>
	 * The named filter replaces the whole filter: a column it does not mention ends up unfiltered,
	 * and its search term becomes the table's - applying it means what it says instead of narrowing
	 * whatever was set before. A criterion for a column this table does not have, or does not
	 * filter by, is dropped. An identifier no named filter has leaves the table as it is.
	 * </p>
	 */
	void applyNamedFilter(String id);

	/**
	 * The number of data rows the table would show after {@link #applyNamedFilter(String)
	 * applying} the given {@link NamedFilter}.
	 *
	 * <p>
	 * The count is of the rows the filter's criteria select on their own: the filter is counted as
	 * applying it would set it - its column criteria replacing the live ones, a criterion for a
	 * column this table does not have or does not filter by dropped, and its
	 * {@link NamedFilter#search() search term} replacing the live one - so the column filters and
	 * the search the table is currently filtered by do not change the result. Counting changes
	 * nothing: the table goes on showing what it shows.
	 * </p>
	 *
	 * @param filter
	 *        The filter to count, usually one of the {@link #namedFilters() offered ones}.
	 * @return The count, or {@link RowSource#UNKNOWN_COUNT} if the table's rows cannot be counted
	 *         without loading them.
	 *
	 * @see NamedFilter#counted()
	 */
	default int matchCount(NamedFilter filter) {
		return RowSource.UNKNOWN_COUNT;
	}

	/**
	 * Whether this table keeps {@link NamedFilter}s of the user's own, so that
	 * {@link #saveNamedFilter(String)} saves one and {@link #deleteNamedFilter(String)} deletes
	 * one.
	 *
	 * <p>
	 * A UI asks this before offering to save a filter: a table without a place to keep them offers
	 * only the {@link NamedFilter.Origin#DECLARED declared} ones.
	 * </p>
	 */
	boolean savesNamedFilters();

	/**
	 * Whether this table keeps its state - the arrangement and the filters the user chose - so that
	 * it survives the session.
	 *
	 * <p>
	 * A UI asks this before offering choices about the table: a table without a place to keep them
	 * would lose every choice at once.
	 * </p>
	 */
	default boolean isPersonalized() {
		return false;
	}

	/**
	 * Saves the current column filters and search term as a {@link NamedFilter} of the user's own,
	 * under the given name.
	 *
	 * <p>
	 * Saving under the name of an existing saved filter replaces that filter's criteria, keeping
	 * its {@link NamedFilter#id() identifier}.
	 * </p>
	 *
	 * @param name
	 *        The free-text name the user typed.
	 * @return The saved filter, or {@code null} if this table persists no filters of its own (then
	 *         it offers only the declared ones).
	 */
	NamedFilter saveNamedFilter(String name);

	/**
	 * Deletes the {@link NamedFilter.Origin#SAVED saved} filter with the given
	 * {@link NamedFilter#id() identifier}.
	 *
	 * <p>
	 * A declared filter is part of the table definition and cannot be deleted, so an identifier
	 * naming one - like an identifier naming nothing - leaves the offered filters as they are.
	 * </p>
	 */
	void deleteNamedFilter(String id);

	// ---- commands (UI -> model) ----

	/**
	 * Applies a new sort order.
	 */
	void sort(SortSpec spec);

	/**
	 * The sort order the table is defined with, which {@link #resetToDefaults()} restores.
	 */
	SortSpec defaultSort();

	/**
	 * Applies (or clears, when {@link FilterState#isEmpty() empty}) the filter of one
	 * column.
	 */
	void filter(String column, FilterState state);

	/**
	 * Applies (or clears, when the term is {@code null} or {@link TextFilterState#isEmpty()
	 * empty}) the cross-column free-text search.
	 *
	 * <p>
	 * The search examines the columns that are currently displayed, so it finds what the user
	 * can see: a row is displayed when the term occurs in the
	 * {@link Column#searchText(Object) searchable text} of at least one of them. It narrows
	 * the rows in addition to the active column {@link #filter(String, FilterState) filters}.
	 * </p>
	 *
	 * @param term
	 *        The text pattern together with its matching flags.
	 */
	void search(TextFilterState term);

	/**
	 * Unfilters the table: clears every column {@link #filter(String, FilterState) filter} and the
	 * {@link #search(TextFilterState) search}.
	 */
	default void clearFilter() {
		for (String column : new ArrayList<>(state().getFilters().keySet())) {
			filter(column, null);
		}
		search(null);
	}

	/**
	 * Applies a new grouping.
	 */
	void group(GroupSpec spec);

	/**
	 * Moves a column to a new visible index.
	 */
	void moveColumn(String column, int toIndex);

	/**
	 * Replaces the displayed columns and their order in one step.
	 *
	 * <p>
	 * This is the bulk form of {@link #moveColumn(String, int)} and
	 * {@link #setColumnVisible(String, boolean)} for a column selection UI, which decides
	 * visibility and order together: applying the result column by column would persist and
	 * report every intermediate arrangement.
	 * </p>
	 *
	 * @param columns
	 *        The columns to display, in display order. Names that are no columns of this table,
	 *        and repetitions, are ignored.
	 */
	void setColumnOrder(List<String> columns);

	/**
	 * Sets the display width of a column.
	 */
	void resizeColumn(String column, int width);

	/**
	 * Shows or hides a column.
	 */
	void setColumnVisible(String column, boolean visible);

	/**
	 * Sets the number of leading frozen (fixed) columns.
	 */
	void setFrozenColumnCount(int count);

	/**
	 * Restores the arrangement the table is defined with, discarding the user's personalization of
	 * it.
	 *
	 * <p>
	 * The arrangement consists of the displayed columns and their order - columns the table only
	 * offers are hidden again -, the column widths, the number of {@link #frozenColumnCount()
	 * frozen} columns, the {@link #sort(SortSpec) sort} and the {@link #group(GroupSpec)
	 * grouping}. The rows the user is looking at stay the same: the column filters, the
	 * {@link #search(TextFilterState) search}, the {@link #select(Selection) selection} and the
	 * {@link #setExpanded(Object, boolean) expansion} are kept.
	 * </p>
	 */
	void resetToDefaults();

	/**
	 * Expands or collapses the row with the given {@link Row#key() key}.
	 */
	void setExpanded(Object rowKey, boolean expanded);

	/**
	 * Replaces the current selection.
	 */
	void select(Selection selection);

	/**
	 * Sets the paging window ({@code pageSize == }{@link TableViewState#SHOW_ALL} disables
	 * paging).
	 */
	void window(int page, int pageSize);

	// ---- change notification (model -> UI) ----

	/**
	 * Registers an incremental-change listener.
	 */
	void addListener(TableViewListener listener);

	/**
	 * Unregisters a previously {@link #addListener(TableViewListener) registered} listener.
	 */
	void removeListener(TableViewListener listener);

	// ---- persistence / client seed ----

	/**
	 * The current, serializable view state (for persistence and to seed the client).
	 */
	TableViewState state();

}
