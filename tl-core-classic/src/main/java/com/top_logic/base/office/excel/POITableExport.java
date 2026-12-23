/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import com.top_logic.base.office.excel.POIExcelTemplate.POITemplateEntry;
import com.top_logic.layout.Accessor;
import com.top_logic.layout.table.TableModel;
import com.top_logic.layout.table.model.ColumnConfig;
import com.top_logic.layout.table.model.ColumnConfiguration;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.tree.model.TLTreeModel;
import com.top_logic.layout.tree.renderer.TableDeclaration;

/**
 * Extension of {@link POIExcelUtil} that exports the tables and trees of the user interface.
 */
public class POITableExport extends POIExcelUtil {

	/**
	 * Export the specified table model (omitting the specified columns) to the location defined by
	 * the specified template entry.
	 * 
	 * <p>
	 * Same as
	 * {@link #exportTable(TableModel, Set, POITemplateEntry, POICellStyleProvider, POICellValueProvider, POICellStyleProvider, POICellValueProvider, int)}
	 * but uses the same style and value provider for rows and header (in case a header has to be
	 * exported).
	 * </p>
	 * 
	 * @param table
	 *        the {@link TableModel} to export
	 * @param ignoredColumnNames
	 *        a (possibly empty) {@link Set} column names to be ignored
	 * @param template
	 *        the {@link POITemplateEntry} being the table declaration to be used for proper export
	 * @param styleProvider
	 *        the {@link POICellStyleProvider} to be used for retrieving the appropriate style for a
	 *        cell
	 * @param valueProvider
	 *        the {@link POICellValueProvider} which will convert the table model values to the
	 *        appropriate excel cell values
	 * @param maxColumnsPerRow
	 *        max number of columns to export in one row. If more columns have to be exported the
	 *        table will be split into chunks of {@code maxColumnsPerRow} columns that are exported
	 *        below each other
	 * @return the number of rows actually written
	 */
	public static int exportTable(final TableModel table, final Set<String> ignoredColumnNames,
			final POITemplateEntry template, final POICellStyleProvider styleProvider,
			final POICellValueProvider valueProvider, final int maxColumnsPerRow) {
		return exportTable(table, ignoredColumnNames, template, styleProvider, valueProvider, styleProvider,
			valueProvider, maxColumnsPerRow);
	}

	/**
	 * Export the specified table model (omitting the specified columns) to the location defined by
	 * the specified template entry.
	 * 
	 * @param table
	 *        the {@link TableModel} to export
	 * @param ignoredColumnNames
	 *        a (possibly empty) {@link Set} of column names to be ignored
	 * @param template
	 *        the {@link POITemplateEntry} being the table declaration to be used for proper export
	 * @param styleProvider
	 *        the {@link POICellStyleProvider} to be used for retrieving the appropriate style for a
	 *        cell
	 * @param valueProvider
	 *        the {@link POICellValueProvider} which will convert the table model values to the
	 *        appropriate excel cell values
	 * @param headerStyleProvider
	 *        the {@link POICellStyleProvider} to be used for retrieving the appropriate style for a
	 *        <strong>header</strong> cell
	 * @param headerValueProvider
	 *        the {@link POICellValueProvider} which will convert the column (header) names.
	 * @param maxColumnsPerRow
	 *        max number of columns to export in one row. If more columns have to be exported the
	 *        table will be split into chunks of {@code maxColumnsPerRow} columns that are exported
	 *        below each other
	 * @return the number of rows actually written
	 */
	public static int exportTable(final TableModel table, final Set<String> ignoredColumnNames,
			final POITemplateEntry template,
			final POICellStyleProvider styleProvider, final POICellValueProvider valueProvider,
			final POICellStyleProvider headerStyleProvider, final POICellValueProvider headerValueProvider,
			final int maxColumnsPerRow) {
		// extract the appropriate table declaration from the table model

		// retrieve all columns and remove all ignored ones.
		final List<String> allColumnNames = table.getColumnNames();
		final List<String> columns = new ArrayList<>(allColumnNames);
		columns.removeAll(ignoredColumnNames);

		// Remove the columns which are not allowed to be exported
		for (final String columnName : allColumnNames) {
			final ColumnConfiguration columnDescription = table.getColumnDescription(columnName);
			if (columnDescription.isClassifiedBy(ColumnConfig.CLASSIFIER_NO_EXPORT)) {
				columns.remove(columnName);
			}
		}

		// extract the cell since we will use it often
		final Cell cell = template.getCell();
		final Sheet sheet = cell.getSheet();
		final Row headerTemplateRow = sheet.getRow(cell.getRowIndex());

		final int colNo = columns.size();
		final int columnsPerRow = maxColumnsPerRow <= 0 ? colNo : maxColumnsPerRow;
		final int numOfLines = (colNo + columnsPerRow - 1) / columnsPerRow;

		// this will result in a nice double for-loop
		final int offset = template.getInteger(POITemplateEntry.ATTRIBUTE_OFFSET, 0);
		final Row cellTemplateRow = sheet.getRow(cell.getRowIndex() + offset + 1);
		final int rowCount = table.getRowCount();

		// retrieve the object accessor and cache it.
		final Accessor<?> accessor = getAccessor(table);

		// go through all rows and write each
		int currentRow = cell.getRowIndex();

		int currColNo = 0;

		for (int lineNo = 0; lineNo < numOfLines; lineNo++) {
			// export the header only if necessary!
			final boolean showHeader = template.getBoolean(POITemplateEntry.ATTRIBUTE_HEADER, true);
			if (showHeader) {

				// extend the table if and only if we actually need it.
				if (lineNo > 0) {
					// insert a new row
					final Row insertRow = insertRow(sheet, currentRow, template);
					if (headerTemplateRow != null) {
						insertRow.setHeight(headerTemplateRow.getHeight());
					}
				}

				exportHeader(sheet.getRow(currentRow), columns, template, headerStyleProvider,
					headerValueProvider, currColNo, currColNo + columnsPerRow - 1);
				currentRow++;
			}

			if (lineNo == 0) {
				// go through all rows and write each
				currentRow = cell.getRowIndex() + offset + 1;
			}
			for (int i = 0; i < rowCount; i++, currentRow++) {

				// extend the table if and only if we actually need it.
				if (needsInsert(template, currentRow)) {
					// insert a new row
					final Row insertRow = insertRow(sheet, currentRow, template);
					if (cellTemplateRow != null) {
						insertRow.setHeight(cellTemplateRow.getHeight());
					}
				}

				// retrieve the row from the sheet at the specified row location
				final Row row = sheet.getRow(currentRow);

				// get the row object to be exported
				final Object rowObject = getRowObjectOrIndex(table, i);

				// let the generic method write the actual row
				exportRow(row, rowObject, accessor, columns, template, styleProvider, valueProvider,
					currColNo, currColNo + columnsPerRow - 1);
			}

			currColNo += columnsPerRow;
		}

		// return the number of rows we've actually written.
		return currentRow - cell.getRowIndex();
	}

	/**
	 * Returns the row object at the given row index in the given table. If the given table model
	 * does not support row object access, this method simply returns the given index.
	 * 
	 * @param table
	 *        the {@link TableModel} to retrieve the row object from
	 * @param row
	 *        the zero based index of the row to retrieve the object at
	 * @return the row object at the given row
	 */
	private static Object getRowObjectOrIndex(final TableModel table, final int row) {
		if (table instanceof ObjectTableModel) {
			return ((ObjectTableModel) table).getRowObject(row);
		}

		return row;
	}

	/**
	 * Returns the row accessor to be used for accessing row objects in the given table model.
	 * 
	 * @param table
	 *        the table to retrieve the row accessor for
	 * @return the row {@link Accessor} for the given table model
	 */
	private static Accessor<?> getAccessor(final TableModel table) {
		if (table instanceof ObjectTableModel) {
			return new DispatchingObjectTableModellAccessor((ObjectTableModel) table);
		}

		return new TableRowAccessor(table);
	}

	/**
	 * @see POIExcelUtil#exportTree(TLTreeModel, List, Accessor, POITemplateEntry, POICellStyleProvider,
	 *      POICellValueProvider)
	 */
	public static int exportTree(final TLTreeModel<?> tree, final TableDeclaration declaration,
			final POITemplateEntry template, final POICellStyleProvider styleProvider,
			final POICellValueProvider valueProvider) {
		return exportTree(tree, declaration.getColumnNames(), declaration.getAccessor(), template, styleProvider,
			valueProvider);
	}

	/**
	 * An {@link Accessor} implementation dispatching to the underlying {@link ObjectTableModel}.
	 * 
	 * @author <a href=mailto:wta@top-logic.com>wta</a>
	 */
	private static class DispatchingObjectTableModellAccessor implements Accessor {

		/**
		 * The {@link ObjectTableModel} providing actual acess to the values.
		 */
		private final ObjectTableModel _table;

		/**
		 * Create a new {@link DispatchingObjectTableModellAccessor}.
		 * 
		 * @param table
		 *        the {@link ObjectTableModel} to provide access to
		 */
		public DispatchingObjectTableModellAccessor(final ObjectTableModel table) {
			_table = table;
		}

		@Override
		public Object getValue(final Object object, final String property) {
			return _table.getValueAt(object, property);
		}

		@Override
		public void setValue(final Object object, final String property, final Object value) {
			throw new UnsupportedOperationException("setValue not supported by " + this);
		}

	}

}
