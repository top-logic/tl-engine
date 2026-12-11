/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

/**
 * The cell of a grid a drop is made onto: the {@link DropLocation.Onto#target() target} of a drop
 * onto a cell of a control arranging its items in columns and rows.
 *
 * @param column
 *        The value of the column of the cell.
 * @param row
 *        The value of the row of the cell, {@code null} in a grid without rows.
 */
public record DropCell(Object column, Object row) {

	/**
	 * The column value of the cell the given location is made onto, {@code null} for a location
	 * onto anything else.
	 */
	public static Object columnAt(DropLocation location) {
		return location instanceof DropLocation.Onto onto && onto.target() instanceof DropCell cell ? cell.column()
			: null;
	}

	/**
	 * The row value of the cell the given location is made onto, {@code null} for a location onto
	 * anything else.
	 */
	public static Object rowAt(DropLocation location) {
		return location instanceof DropLocation.Onto onto && onto.target() instanceof DropCell cell ? cell.row()
			: null;
	}

}
