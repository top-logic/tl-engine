/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export.tableview;

import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.provider.LabelResourceProvider;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.tool.export.ExcelCellRenderer.ColumnContext;
import com.top_logic.tool.export.ExcelCellRenderer.RenderContext;

/**
 * {@link RenderContext} of a cell of a {@link com.top_logic.table.TableView} export.
 *
 * <p>
 * An {@link ExcelCellRenderer} renders from the {@link #getCellValue() cell value} alone.
 * </p>
 */
final class ViewRenderContext implements RenderContext {

	/**
	 * The {@link ColumnContext} of every column.
	 *
	 * <p>
	 * Labels the elements of a collection value as a single value is labelled.
	 * </p>
	 */
	static final ColumnContext COLUMN = () -> LabelResourceProvider.toResourceProvider(MetaLabelProvider.INSTANCE);

	private final Object _customContext;

	private Object _value;

	private int _modelRow;

	private int _excelRow;

	private int _excelColumn;

	/**
	 * Creates the context of one exported column, {@link #update(Object, int, int, int) moved} to
	 * every cell of it in turn.
	 */
	ViewRenderContext(Object customContext) {
		_customContext = customContext;
	}

	/**
	 * Moves this context to the given cell.
	 */
	void update(Object value, int modelRow, int excelRow, int excelColumn) {
		_value = value;
		_modelRow = modelRow;
		_excelRow = excelRow;
		_excelColumn = excelColumn;
	}

	@Override
	public int excelColumn() {
		return _excelColumn;
	}

	@Override
	public int modelRow() {
		return _modelRow;
	}

	@Override
	public int excelRow() {
		return _excelRow;
	}

	@Override
	public Object getCustomContext() {
		return _customContext;
	}

	@Override
	public Object getCellValue() {
		return _value;
	}

	@Override
	public ResourceProvider resourceProvider() {
		return COLUMN.resourceProvider();
	}

}
