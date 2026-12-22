/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.table.Column;
import com.top_logic.table.SortSpec;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * A read-only table of given objects, showing the
 * {@link ColumnDeclarations#defaultColumns(TLStructuredTypePart, TLStructuredType) default columns} of
 * the reference holding them, or else of their type, and offering the
 * {@link ColumnDeclarations#offeredColumns(java.util.Collection, List) further ones} in the column
 * selection.
 *
 * <p>
 * The cells display the values the way a table in view mode displays them, so a value that needs
 * more room than a row offers is shown by a one-line preview with a button opening its full
 * display.
 * </p>
 */
public final class ReadOnlyObjectTable {

	private ReadOnlyObjectTable() {
		// Static factory.
	}

	/**
	 * Creates a read-only table of the given objects no reference holds.
	 *
	 * @param context
	 *        The context to create the table in.
	 * @param rowType
	 *        The type of the objects, deciding the columns.
	 * @param rows
	 *        The objects to show, in display order.
	 * @return The table control.
	 */
	public static TableViewControl<Object> create(ReactContext context, TLStructuredType rowType,
			List<?> rows) {
		return create(context, null, rowType, rows);
	}

	/**
	 * Creates a read-only table of the given values of a reference.
	 *
	 * @param context
	 *        The context to create the table in.
	 * @param reference
	 *        The reference holding the objects, whose main properties are the columns,
	 *        {@code null} for objects no reference holds.
	 * @param rowType
	 *        The type of the objects, deciding the columns where the reference does not.
	 * @param rows
	 *        The objects to show, in display order.
	 * @return The table control.
	 */
	public static TableViewControl<Object> create(ReactContext context, TLStructuredTypePart reference,
			TLStructuredType rowType, List<?> rows) {
		ViewContext viewContext = context instanceof ViewContext view ? view : new DefaultViewContext(context);
		ColumnResolution scope = new ColumnResolution(rowType, viewContext);
		List<ColumnDeclaration> declarations = new ArrayList<>(ColumnDeclarations.defaultColumns(reference, rowType));
		declarations.addAll(
			ColumnDeclarations.offeredColumns(ColumnDeclarations.declaredNames(declarations), scope.rowTypes()));
		List<ColumnSetup> setups = ColumnDeclarations.resolve(declarations, scope);
		List<Column<Object, ?>> columns = new ArrayList<>();
		for (ColumnSetup setup : setups) {
			columns.add(setup.buildColumn());
		}
		ListRowSource<Object> source = new ListRowSource<>(new ArrayList<>(rows), columns);
		DefaultTableView<Object> view = DefaultTableView.create(columns, source, null, null, SortSpec.NONE,
			ColumnDeclarations.hiddenByDefault(setups));
		// A column the access rights of the user withhold, or whose condition does not hold, does not exist.
		view.setAbsentColumns(ColumnExistence.of(setups).absentColumns());
		return new TableViewControl<>(viewContext, view, false);
	}

}
