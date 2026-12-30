/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.basic.util.InvisibleCharacters;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.tool.export.AbstractExcelCellRenderer;
import com.top_logic.tool.export.DefaultExcelCellRenderer;
import com.top_logic.tool.export.ExcelCellRenderer;

/**
 * {@link ExcelCellRenderer} for texts from outside the application: the sheet names their
 * {@link InvisibleCharacters invisible characters}, as the column does.
 *
 * @see ReactFieldControlProvider#marksInvisible()
 */
final class VisibleTextExcelRenderer extends AbstractExcelCellRenderer {

	/** Singleton {@link VisibleTextExcelRenderer} instance. */
	static final VisibleTextExcelRenderer INSTANCE = new VisibleTextExcelRenderer();

	private VisibleTextExcelRenderer() {
		// Singleton constructor.
	}

	@Override
	protected ExcelValue renderValue(RenderContext context, Object cellValue, int excelRow, int excelColumn) {
		Object value = DefaultExcelCellRenderer.getExportValue(context, cellValue);
		return new ExcelValue(excelRow, excelColumn,
			value instanceof String text ? InvisibleCharacters.name(text) : value);
	}

	@Override
	public Object newCustomContext(ColumnContext column) {
		return DefaultExcelCellRenderer.INSTANCE.newCustomContext(column);
	}

}
