/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;

/**
 * A declarative, type-safe column definition.
 *
 * <p>
 * Replaces the legacy {@code ColumnConfiguration} + untyped {@code Accessor}. A column is
 * generic over the row business object type {@code R} and its own cell value type
 * {@code V}; a table holds {@code List<Column<R, ?>>}. Capabilities beyond display
 * (sorting, filtering, aggregation) are optional and absent by default.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 * @param <V>
 *        The cell value type produced by this column.
 */
public interface Column<R, V> {

	/**
	 * Stable, unique programmatic name of this column.
	 */
	String name();

	/**
	 * The column header label.
	 */
	ResKey label();

	/**
	 * Extracts the typed cell value from a row business object.
	 */
	V value(R row);

	/**
	 * The value an export of the table writes for the given row, e.g. into an Excel cell.
	 *
	 * <p>
	 * The default is the {@link #value(Object) cell value}. A column whose cell value is no value
	 * of its own - a pair of the value and its row, built for a filter that needs both - answers the
	 * value it displays.
	 * </p>
	 */
	default Object exportValue(R row) {
		return value(row);
	}

	/**
	 * Describes how to render a cell value into UI-neutral {@link CellContent}.
	 */
	CellRenderer<V> renderer();

	/**
	 * Renders the cell content for the given row.
	 *
	 * <p>
	 * The default implementation renders the {@link #value(Object) cell value} through the
	 * {@link #renderer()}. Implementations that need the row object itself (e.g. to produce an
	 * interactive cell control bound to the row) override this method while keeping the typed
	 * {@link #value(Object)} accessor for sorting and filtering.
	 * </p>
	 */
	default CellContent renderCell(R row) {
		return renderer().render(value(row));
	}

	/**
	 * Renders the cell content for the given data row of the table.
	 *
	 * <p>
	 * The default implementation {@link #renderCell(Object) renders} the cell for the row object. A
	 * column whose cells act on the row itself, not on its object, overrides this method: several
	 * rows of a tree may display the same object, which only their {@link Row#key() keys} tell
	 * apart.
	 * </p>
	 */
	default CellContent renderRowCell(Row<R> row) {
		return renderCell(row.data());
	}

	/**
	 * Brings the display of a cell up to date after the rows or their objects changed, instead of
	 * {@link #renderCell(Object) rendering} the cell again.
	 *
	 * <p>
	 * A cell is rendered again by default. A column whose cells hold something the user would lose
	 * with it - the focus and what is being typed into an input - updates the display where it still
	 * is the one it would render for the row, and then answers <code>true</code>. The tooltip, the
	 * {@link #cssClass(Object) CSS class} and the {@link #color(Object) color role} of the cell are
	 * computed again in either case.
	 * </p>
	 *
	 * @param row
	 *        The row as it is now. It has the key of the row the cell was rendered for, but may be
	 *        another object.
	 * @param display
	 *        What the UI tier created to display the {@link #renderCell(Object) content} of the cell.
	 * @return Whether the display shows the cell as it is now, so that it stays; <code>false</code> to
	 *         render the cell again.
	 */
	default boolean updateCell(R row, Object display) {
		return false;
	}

	/**
	 * The text of this row's cell examined by the free-text {@link SearchSpec search}, or
	 * {@code null} if this column holds no searchable text.
	 *
	 * <p>
	 * The default implementation takes the text from the {@link #renderCell(Object) rendered
	 * cell content}, so the search finds what the user sees: the
	 * {@link CellContent.Text}, {@link CellContent.Labeled} and {@link CellContent.Placeholder}
	 * variants carry text, while
	 * {@link CellContent.Editable}, {@link CellContent.Raw} and {@link CellContent.Empty}
	 * carry none - a column rendering those never matches a search. A column that can produce
	 * its text more cheaply than by rendering, or that renders a bespoke control over a
	 * textual value, overrides this method.
	 * </p>
	 */
	default String searchText(R row) {
		CellContent content = renderCell(row);
		return content == null ? null : content.plainText();
	}

	/**
	 * The sort capability, or empty if the column is not sortable.
	 */
	default Optional<Sort<V>> sort() {
		return Optional.empty();
	}

	/**
	 * The filter capability, or empty if the column is not filterable.
	 *
	 * <p>
	 * A column offering a single kind of filter overrides this method. A column offering several
	 * kinds overrides {@link #filters()} and answers its first one here.
	 * </p>
	 */
	default Optional<ColumnFilter<V>> filter() {
		return Optional.empty();
	}

	/**
	 * The kinds of filter this column offers, empty if the column is not filterable.
	 *
	 * <p>
	 * The column is filtered by one of them at a time, the one its {@link ColumnFilterState}
	 * names; a plain {@link FilterState} is one of the first. Their {@link ColumnFilter#kind()
	 * kinds} are unique within the list. The default is the single {@link #filter()}.
	 * </p>
	 */
	default List<ColumnFilter<V>> filters() {
		Optional<ColumnFilter<V>> filter = filter();
		return filter.isPresent() ? List.of(filter.get()) : List.of();
	}

	/**
	 * The filter of the given {@link ColumnFilter#kind() kind}, or empty if this column offers no
	 * such filter.
	 *
	 * @param kind
	 *        The kind of filter, {@code null} for the {@link #filter() first} one.
	 */
	default Optional<ColumnFilter<V>> filter(String kind) {
		if (kind == null) {
			return filter();
		}
		for (ColumnFilter<V> filter : filters()) {
			if (filter.kind().equals(kind)) {
				return Optional.of(filter);
			}
		}
		return Optional.empty();
	}

	/**
	 * The aggregation capability for footer/group-total cells, or empty if none.
	 */
	default Optional<Aggregator<R, V>> aggregate() {
		return Optional.empty();
	}

	/**
	 * The default display width in pixels.
	 */
	default int defaultWidth() {
		return 150;
	}

	/**
	 * Whether this column may be frozen (fixed) by the user.
	 *
	 * <p>
	 * A column {@link #pinnedEnd() pinned} to the end of the table is never frozen: it already
	 * stays visible, at the other edge.
	 * </p>
	 */
	default boolean frozenEligible() {
		return !pinnedEnd();
	}

	/**
	 * Whether the user may decide about this column, i.e. show, hide and move it.
	 *
	 * <p>
	 * Switch this off for a column that is part of what the table <em>does</em> rather than of the
	 * data it shows - an action column holding a per-row button, for instance. Such a column has no
	 * header label to offer in a column selection, and hiding it would take away the action with no
	 * way to bring it back. It is therefore left out of {@link TableView#columnOptions()} and stays
	 * where it is when {@link TableView#setColumnOrder(List)} rearranges the rest.
	 * </p>
	 */
	default boolean selectable() {
		return !pinnedEnd();
	}

	/**
	 * Whether this column is part of an export of the table, e.g. to Excel.
	 *
	 * <p>
	 * An export holds the data the table shows, so a column that is part of what the table
	 * <em>does</em> - a per-row button, an action opening a row - is left out, whatever place it
	 * has in the display. The default follows {@link #selectable()}, which draws exactly that line
	 * for the column selection. A data column the application does not want to hand out of the
	 * application switches this off.
	 * </p>
	 */
	default boolean exportable() {
		return selectable();
	}

	/**
	 * Whether the rows of the table may be grouped by the value of this column.
	 *
	 * <p>
	 * Grouping puts the rows with equal values of the column into one group, headed by the label of
	 * that value. A column whose cells show something other than the label of its value - content
	 * computed for each row from a value all rows share, for instance - yields no meaningful
	 * groups, and switches this off. Such a column is not offered for grouping, and a grouping
	 * naming it - requested, configured or stored with the user's settings - has no effect.
	 * </p>
	 *
	 * <p>
	 * The default: every column but one {@link #pinnedEnd() pinned} to the end of the table.
	 * </p>
	 */
	default boolean groupable() {
		return !pinnedEnd();
	}

	/**
	 * Whether this column keeps its place at the end of the table.
	 *
	 * <p>
	 * Such a column is rendered after every other column and stays visible while the table scrolls
	 * horizontally, so that what it holds is at hand wherever the table is scrolled to - the buttons
	 * acting on a row, for instance. It is the table's own, not part of the arrangement the user
	 * makes: it can neither be moved, hidden, frozen nor resized, and the rows cannot be grouped by
	 * it.
	 * </p>
	 *
	 * <p>
	 * A pinned column is therefore neither {@link #frozenEligible() frozen},
	 * {@link #selectable() selectable} nor {@link #groupable() groupable}.
	 * </p>
	 */
	default boolean pinnedEnd() {
		return false;
	}

	/**
	 * Whether a value is required in every cell of this column the user edits, so that its heading
	 * marks the column as mandatory.
	 *
	 * <p>
	 * Only a column that edits its cells can require a value. A value that is required in some rows
	 * only is marked at the input of the cell, not at the heading.
	 * </p>
	 */
	default boolean required() {
		return false;
	}

	/**
	 * The side of its cells this column puts its content on, its heading included.
	 *
	 * <p>
	 * A column of numbers ends at the end of its cells, so that the digits of the values below each
	 * other line up; any other column starts at the beginning, which is what this method answers
	 * unless a column says otherwise.
	 * </p>
	 */
	default ColumnAlignment alignment() {
		return ColumnAlignment.START;
	}

	/**
	 * Optional CSS class put on every cell of this column, its heading included, or {@code null}
	 * for none.
	 *
	 * <p>
	 * Describes how the column presents its cells, independently of the rows: a column holding a
	 * button instead of text, for instance, drops the padding a text cell needs and centers its
	 * content. What one cell looks like depending on the row it is in is {@link #cssClass(Object)}.
	 * </p>
	 */
	default String cssClass() {
		return null;
	}

	/**
	 * Optional CSS class put on the heading of this column only, or {@code null} for none.
	 *
	 * <p>
	 * In contrast to {@link #cssClass()}, the data cells do not carry it: it is the hook for an
	 * application's own stylesheet to mark the heading. It is asked whenever the columns are
	 * displayed, so it may follow a state that changes while the table is shown.
	 * </p>
	 *
	 * @see #headerRole() The color role of the heading.
	 */
	default String headerClass() {
		return null;
	}

	/**
	 * Optional color role the heading of this column is tinted in, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier draws the heading in that role, independently of the roles of the data cells
	 * ({@link #color(Object)}). It is asked whenever the columns are displayed, so it may follow a
	 * state that changes while the table is shown.
	 * </p>
	 *
	 * @see #headerClass() The application's own styling hook for the heading.
	 */
	default ValueColor headerRole() {
		return null;
	}

	/**
	 * Optional CSS class for a cell in the given row, or {@code null} for none.
	 *
	 * @see #cssClass() The class the whole column carries.
	 */
	default String cssClass(R row) {
		return null;
	}

	/**
	 * Optional color role of the cell in the given row, or {@code null} for none.
	 *
	 * <p>
	 * A UI tier draws the cell tinted in that role, so that a single cell can be marked by what its
	 * row object is (e.g. by its state). The role is independent of the CSS class
	 * {@link #cssClass(Object)}, which stays the application's own styling hook.
	 * </p>
	 *
	 * @see TableView#cellColor(Row, String)
	 */
	default ValueColor color(R row) {
		return null;
	}

	/**
	 * Optional cell-existence test gating filter visibility, or empty if cells always
	 * exist.
	 */
	default Optional<CellExistence<R>> existence() {
		return Optional.empty();
	}

	/**
	 * The text the header row of a group shows in place of the value the group stands for when
	 * the rows of the group have {@link #isNoValue(Object) no value} in this column.
	 *
	 * <p>
	 * The default is the neutral {@link I18NConstants#EMPTY_GROUP}. A column whose missing value
	 * means something to the user names it, e.g. "Not assigned" for a column of persons.
	 * </p>
	 */
	default ResKey emptyGroupLabel() {
		return I18NConstants.EMPTY_GROUP;
	}

	/**
	 * Whether the given cell value shows nothing: no value at all, or an empty collection of a
	 * column over several values.
	 */
	static boolean isNoValue(Object value) {
		return value == null || value instanceof Collection<?> collection && collection.isEmpty();
	}

}
