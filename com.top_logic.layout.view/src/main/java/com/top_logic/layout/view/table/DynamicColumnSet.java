/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.ColumnAlignment;

/**
 * The columns a {@link DynamicColumns} shows: the objects standing for them, and what each of those
 * objects says about its column.
 *
 * <p>
 * A table showing one column per milestone of a project stands each of its columns for a milestone.
 * The column is named and labelled after that object, its cells are computed from the row and it,
 * and an edit writes back to both - everything such a column does is a function of the object
 * standing for it, which is what this describes.
 * </p>
 */
public interface DynamicColumnSet {

	/**
	 * The objects standing for the columns: one column per object, in that order.
	 */
	List<?> columns();

	/**
	 * The name of the column the given object stands for, which follows the name of the declaration
	 * contributing it.
	 *
	 * <p>
	 * The user's arrangement of a column is remembered under its name, so the name of an object has
	 * to stay the same across sessions.
	 * </p>
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	String name(Object column);

	/**
	 * The header label of the column the given object stands for.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	ResKey label(Object column);

	/**
	 * What the values of the column the given object stands for are, deciding how that column
	 * displays, sorts and filters them.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	ColumnType type(Object column);

	/**
	 * The default display width of the column the given object stands for, in pixels, see
	 * {@link ColumnSetup#width()}.
	 *
	 * <p>
	 * {@code 0} - the default - keeps the width the type of the values of the column derives.
	 * </p>
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default int width(Object column) {
		return 0;
	}

	/**
	 * The side of its cells the column the given object stands for puts its content on, see
	 * {@link ColumnSetup#align()}.
	 *
	 * <p>
	 * {@code null} - the default - leaves it to the type of the values of the column.
	 * </p>
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default ColumnAlignment align(Object column) {
		return null;
	}

	/**
	 * Whether the column the given object stands for is shown from the start, rather than only
	 * offered in the column selection.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default boolean visible(Object column) {
		return true;
	}

	/**
	 * Whether the column the given object stands for currently exists for the table, see
	 * {@link ColumnSetup#exists()}.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default ChannelCondition exists(Object column) {
		return ChannelCondition.ALWAYS;
	}

	/**
	 * Reads the cell value of the column the given object stands for from a row.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	Function<Object, Object> value(Object column);

	/**
	 * Writes an edited cell value of the column the given object stands for, receiving the row and
	 * the entered value, or {@code null} for a column that is displayed but not edited.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default BiConsumer<Object, Object> update(Object column) {
		return null;
	}

	/**
	 * Which rows of the column the given object stands for offer the edit, or {@code null} where
	 * every row of it does.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default Predicate<Object> canUpdate(Object column) {
		return null;
	}

	/**
	 * The options an edited cell value of the column the given object stands for is chosen from,
	 * or {@code null} where a value of the column's type is entered rather than chosen.
	 *
	 * <p>
	 * By default, a value of a class or an enumeration is chosen from the options of its type.
	 * </p>
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 * @param type
	 *        What the values of that column are, see {@link #type(Object)}.
	 */
	default ValueCellEditing.Options options(Object column, ColumnType type) {
		return ValueCellEditing.options(type, null);
	}

	/**
	 * What the column the given object stands for shows for a group of rows, computed from the
	 * group's member rows, or {@code null} for a column that leaves its group cell empty.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 */
	default Function<List<Object>, Object> aggregate(Object column) {
		return null;
	}

	/**
	 * The ascending order of the values of the column the given object stands for, or
	 * {@code null} for the order derived from the type of its values.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 *
	 * @see ColumnSetup#comparator()
	 */
	default Comparator<Object> comparator(Object column) {
		return null;
	}

	/**
	 * The tooltip of a cell of the given column, computed from the row and the value of the cell,
	 * {@code null} for a column whose cells have none.
	 *
	 * @see ColumnSetup#tooltip()
	 */
	default BiFunction<Object, Object, String> tooltip(Object column) {
		return null;
	}

	/**
	 * The CSS class of a cell of the given column, computed from the row and the value of the
	 * cell, {@code null} for a column whose cells have none.
	 *
	 * @see ColumnSetup#cellClass()
	 */
	default BiFunction<Object, Object, String> cellClass(Object column) {
		return null;
	}

	/**
	 * The color role of a cell of the given column, computed from the row and the value of the
	 * cell, {@code null} for a column whose cells have none.
	 *
	 * @see ColumnSetup#cellRole()
	 */
	default BiFunction<Object, Object, ValueColor> cellRole(Object column) {
		return null;
	}

	/**
	 * The color role and the CSS class of the heading of the given column,
	 * {@link ColumnHeader#NONE} for a heading without either.
	 *
	 * @param column
	 *        One of the objects standing for a column.
	 *
	 * @see ColumnSetup#header()
	 */
	default ColumnHeader header(Object column) {
		return ColumnHeader.NONE;
	}

}
