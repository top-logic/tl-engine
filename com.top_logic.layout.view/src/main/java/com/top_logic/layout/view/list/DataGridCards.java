/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Card;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Column;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.ColumnHeader;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Row;
import com.top_logic.layout.react.control.identity.DisplayedEntries;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.model.ItemSelectionBinding;

/**
 * What a {@link DataGridElement} displays: the objects of the grid distributed into its cells, one
 * card per object.
 *
 * <p>
 * Each object is placed in the cell of the column its column function names and - in a grid with
 * rows - of the row its row function names, in the order the objects are given; an object whose
 * column value or row value is none of the columns or rows is not displayed. A stored object given
 * twice is one card, any other value a card each time it is given, see {@link DisplayedEntries}.
 * Columns and rows without any card are left out where
 * {@link #setHideEmpty(boolean, boolean) requested}. The cards are {@link TemplateInstances
 * instances} of the card content, kept by object: an object that stays on the grid keeps its card -
 * also when it changes its cell - and only the cards of added objects are built, those of removed
 * ones cleaned up.
 * </p>
 */
public class DataGridCards {

	private final ViewContext _templateContext;

	private final TemplateInstances _cards;

	private final Function<Object, Object> _columnFunction;

	private final Function<Object, String> _columnLabelFunction;

	private final Function<Object, Object> _rowFunction;

	private final Function<Object, String> _rowLabelFunction;

	private final ReactDataGridControl _grid;

	private boolean _hideEmptyRows;

	private boolean _hideEmptyColumns;

	/** Computes the width of a column in pixels, see {@link #setColumnWidth(Function)}. */
	private Function<Object, Double> _columnWidthFunction = column -> null;

	private ItemSelectionBinding _selectionBinding;

	/**
	 * Creates {@link DataGridCards} for a grid without rows.
	 *
	 * @param templateContext
	 *        The context the cards are derived from.
	 * @param cardContent
	 *        The content instantiated once per displayed object.
	 * @param elementChannelName
	 *        Name of the per-card channel holding the card's object.
	 * @param columnFunction
	 *        Computes the column value of an object.
	 * @param columnLabelFunction
	 *        Computes the header label of a column value.
	 */
	public DataGridCards(ViewContext templateContext, List<UIElement> cardContent, String elementChannelName,
			Function<Object, Object> columnFunction, Function<Object, String> columnLabelFunction) {
		this(templateContext, cardContent, elementChannelName, columnFunction, columnLabelFunction, null, null);
	}

	/**
	 * Creates {@link DataGridCards}.
	 *
	 * @param templateContext
	 *        The context the cards are derived from.
	 * @param cardContent
	 *        The content instantiated once per displayed object.
	 * @param elementChannelName
	 *        Name of the per-card channel holding the card's object.
	 * @param columnFunction
	 *        Computes the column value of an object.
	 * @param columnLabelFunction
	 *        Computes the header label of a column value.
	 * @param rowFunction
	 *        Computes the row value of an object, {@code null} for a grid without rows.
	 * @param rowLabelFunction
	 *        Computes the header label of a row value, {@code null} for a grid without rows.
	 */
	public DataGridCards(ViewContext templateContext, List<UIElement> cardContent, String elementChannelName,
			Function<Object, Object> columnFunction, Function<Object, String> columnLabelFunction,
			Function<Object, Object> rowFunction, Function<Object, String> rowLabelFunction) {
		_templateContext = templateContext;
		_cards = new TemplateInstances(cardContent, elementChannelName, "card");
		_columnFunction = columnFunction;
		_columnLabelFunction = columnLabelFunction;
		_rowFunction = rowFunction;
		_rowLabelFunction = rowLabelFunction;
		_grid = new ReactDataGridControl(templateContext);
	}

	/**
	 * The control displaying the grid.
	 */
	public ReactDataGridControl grid() {
		return _grid;
	}

	/**
	 * Sets which empty parts of the grid are left out the next time it is
	 * {@link #show(List, List, List) shown}.
	 *
	 * @param rows
	 *        Whether a row without any card is left out.
	 * @param columns
	 *        Whether a column without any card is left out.
	 */
	public void setHideEmpty(boolean rows, boolean columns) {
		_hideEmptyRows = rows;
		_hideEmptyColumns = columns;
	}

	/**
	 * Sets the function computing the widths of the columns the next time the grid is
	 * {@link #show(List, List, List) shown}, see {@link DataGridElement.Config#getColumnWidth()}.
	 *
	 * @param columnWidth
	 *        Computes the width in pixels of the column of a column value, {@code null} for a column
	 *        without a width of its own.
	 */
	public void setColumnWidth(Function<Object, Double> columnWidth) {
		_columnWidthFunction = columnWidth;
	}

	/**
	 * Restricts which cards can be selected, see {@link DataGridElement.Config#getSelectable()}.
	 *
	 * @param selectable
	 *        Accepts the objects of the cards that can be selected, {@code null} for all cards.
	 *        Asked again whenever the grid is {@link #show(List, List, List) shown}.
	 */
	public void setSelectable(Predicate<Object> selectable) {
		_grid.setSelectable(selectable);
	}

	/**
	 * Binds the grid's selected card to the given channel: selecting a card writes its object to
	 * the channel, and the card of the object the channel holds is displayed as selected.
	 *
	 * @param channel
	 *        The channel holding the selection.
	 */
	public void bindSelection(ViewChannel channel) {
		_selectionBinding = new ItemSelectionBinding(_grid, channel);
		_grid.addCleanupAction(_selectionBinding::dispose);
	}

	/**
	 * Rebuilds a grid without rows for the given columns and objects.
	 *
	 * @param columns
	 *        The column values, in display order.
	 * @param items
	 *        The objects to distribute into the columns, in the order they are displayed within a
	 *        column.
	 */
	public void show(List<?> columns, List<?> items) {
		show(columns, null, items);
	}

	/**
	 * Rebuilds the grid for the given columns, rows and objects.
	 *
	 * @param columns
	 *        The column values, in display order.
	 * @param rows
	 *        The row values, in display order; {@code null} for a grid without rows.
	 * @param items
	 *        The objects to distribute into the cells, in the order they are displayed within a
	 *        cell.
	 */
	public void show(List<?> columns, List<?> rows, List<?> items) {
		boolean hasRows = rows != null && _rowFunction != null;
		List<Object> columnValues = new ArrayList<>(new LinkedHashSet<>(columns));
		List<Object> rowValues = hasRows ? new ArrayList<>(new LinkedHashSet<>(rows)) : Collections.singletonList(null);
		Map<Object, Integer> columnIndex = indexOf(columnValues);
		Map<Object, Integer> rowIndex = indexOf(rowValues);

		// The objects of each cell, by row and column.
		List<List<List<Object>>> cells = new ArrayList<>(rowValues.size());
		for (int r = 0; r < rowValues.size(); r++) {
			List<List<Object>> rowCells = new ArrayList<>(columnValues.size());
			for (int c = 0; c < columnValues.size(); c++) {
				rowCells.add(new ArrayList<>());
			}
			cells.add(rowCells);
		}
		for (Object item : DisplayedEntries.valuesOf(items)) {
			Integer c = columnIndex.get(_columnFunction.apply(item));
			Integer r = hasRows ? rowIndex.get(_rowFunction.apply(item)) : Integer.valueOf(0);
			if (c != null && r != null) {
				cells.get(r).get(c).add(item);
			}
		}

		List<Integer> shownColumns = new ArrayList<>(columnValues.size());
		for (int c = 0; c < columnValues.size(); c++) {
			if (!_hideEmptyColumns || !columnEmpty(cells, c)) {
				shownColumns.add(c);
			}
		}
		List<Integer> shownRows = new ArrayList<>(rowValues.size());
		for (int r = 0; r < rowValues.size(); r++) {
			if (!hasRows || !_hideEmptyRows || !rowEmpty(cells.get(r))) {
				shownRows.add(r);
			}
		}

		// Before the cards are updated: a column whose width cannot be computed leaves the grid as it is.
		List<ColumnHeader> headers = new ArrayList<>(shownColumns.size());
		for (int c : shownColumns) {
			Object column = columnValues.get(c);
			headers.add(
				new ColumnHeader(column, _columnLabelFunction.apply(column), _columnWidthFunction.apply(column)));
		}

		List<Object> displayed = new ArrayList<>(items.size());
		for (int r : shownRows) {
			for (int c : shownColumns) {
				displayed.addAll(cells.get(r).get(c));
			}
		}
		// In the order the cells are displayed in.
		Iterator<ReactControl> contents = _cards.update(_templateContext, displayed).iterator();

		if (hasRows) {
			List<Row> gridRows = new ArrayList<>(shownRows.size());
			for (int r : shownRows) {
				List<List<Card>> rowCells = new ArrayList<>(shownColumns.size());
				for (int c : shownColumns) {
					rowCells.add(cards(cells.get(r).get(c), contents));
				}
				Object row = rowValues.get(r);
				gridRows.add(new Row(row, _rowLabelFunction.apply(row), rowCells));
			}
			_grid.setRows(headers, gridRows);
		} else {
			List<Column> gridColumns = new ArrayList<>(shownColumns.size());
			for (int n = 0; n < shownColumns.size(); n++) {
				ColumnHeader header = headers.get(n);
				gridColumns.add(new Column(header.value(), header.label(), header.width(),
					cards(cells.get(0).get(shownColumns.get(n)), contents)));
			}
			_grid.setColumns(gridColumns);
		}

		if (_selectionBinding != null) {
			_selectionBinding.refreshed();
		} else {
			_grid.dropLockedCards();
		}
	}

	/**
	 * The cards of the given objects, showing the next of the given contents.
	 */
	private static List<Card> cards(List<Object> items, Iterator<ReactControl> contents) {
		List<Card> result = new ArrayList<>(items.size());
		for (Object item : items) {
			result.add(new Card(item, contents.next()));
		}
		return result;
	}

	private static Map<Object, Integer> indexOf(List<Object> values) {
		Map<Object, Integer> result = new HashMap<>();
		for (int n = 0; n < values.size(); n++) {
			result.put(values.get(n), Integer.valueOf(n));
		}
		return result;
	}

	private static boolean columnEmpty(List<List<List<Object>>> cells, int column) {
		for (List<List<Object>> row : cells) {
			if (!row.get(column).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static boolean rowEmpty(List<List<Object>> row) {
		for (List<Object> cell : row) {
			if (!cell.isEmpty()) {
				return false;
			}
		}
		return true;
	}

}
