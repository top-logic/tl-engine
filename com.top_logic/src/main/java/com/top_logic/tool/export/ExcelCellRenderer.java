/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.layout.ResourceProvider;

/**
 * Renderer that is used for Excel export.
 * 
 * @see com.top_logic.layout.table.model.ColumnBaseConfig#getExcelRenderer()
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface ExcelCellRenderer {
	
	/**
	 * Description of a column being exported.
	 *
	 * @implNote The export of a {@link com.top_logic.layout.table.TableModel} passes a
	 *           {@link TableColumnContext}, the export of a {@link com.top_logic.table.TableView}
	 *           does not. A renderer that only needs the {@link RenderContext#getCellValue() cell
	 *           value} works for both kinds of tables.
	 */
	public interface ColumnContext {

		/**
		 * The labels for the objects a cell value of the column consists of, e.g. the elements of a
		 * collection value that is exported as one text.
		 */
		ResourceProvider resourceProvider();

	}

	/**
	 * Context object delivering all necessary informations for the {@link ExcelCellRenderer} about
	 * the value to create the result {@link ExcelValue}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface RenderContext extends ColumnContext {

		/**
		 * The column in the resulting Excel sheet to write to.
		 */
		int excelColumn();

		/**
		 * The row in the exported table.
		 */
		int modelRow();

		/**
		 * The row in the resulting Excel sheet to write to.
		 */
		int excelRow();

		/**
		 * The custom context object for the using {@link ExcelCellRenderer}.
		 * 
		 * <p>
		 * The returned object is the object formerly requested by
		 * {@link ExcelCellRenderer#newCustomContext(ColumnContext)}.
		 * </p>
		 * 
		 * @see ExcelCellRenderer#newCustomContext(ColumnContext)
		 */
		Object getCustomContext();

		/**
		 * value, stored in cell of defined row and column
		 */
		Object getCellValue();

		/**
		 * The simple value (number, date, text) representing the given cell content in Excel.
		 *
		 * @param value
		 *        A cell content the user is allowed to export.
		 * @return The value to write to the cell, never {@code null}.
		 * 
		 * @see DefaultExcelCellRenderer#getExportValue(RenderContext, Object)
		 */
		default Object toExportValue(Object value) {
			return DefaultExcelCellRenderer.toSimpleValue(this, value);
		}

	}


	/**
	 * Renders a table cell into an {@link ExcelValue}.
	 * 
	 * @param context
	 *        The {@link RenderContext context} object to receive all necessary informations from.
	 * 
	 * @return The Excel cell description.
	 */
	ExcelValue renderCell(RenderContext context);

	/**
	 * Determines how many columns in the excel are used by the values written by this renderer.
	 * 
	 * @param column
	 *        The column which is exported by this renderer.
	 * 
	 * @return A value &gt;0.
	 */
	int colSpan(ColumnContext column);

	/**
	 * Returns a custom context object that can be accessed in
	 * {@link ExcelCellRenderer#renderCell(RenderContext)} from the given {@link RenderContext}.
	 * 
	 * <p>
	 * This method is called once during export process to create the {@link RenderContext} later
	 * given in {@link #renderCell(RenderContext)}. The {@link ExcelCellRenderer} is free to use it
	 * or not.
	 * </p>
	 * 
	 * @param column
	 *        The column which is exported by this renderer.
	 * 
	 * @return May be <code>null</code>.
	 * 
	 * @see RenderContext#getCustomContext()
	 */
	Object newCustomContext(ColumnContext column);

}
