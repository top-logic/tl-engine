/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export.tableview;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.top_logic.base.office.POIUtil;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.base.office.excel.streaming.ExcelWriter;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.table.Aggregator;
import com.top_logic.table.Column;
import com.top_logic.table.ColumnAlignment;
import com.top_logic.table.ColumnView;
import com.top_logic.table.Group;
import com.top_logic.table.RowKind;
import com.top_logic.table.TableView;
import com.top_logic.tool.export.DefaultExcelCellRenderer;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.util.Resources;

/**
 * Writes what a {@link TableView} displays into an Excel workbook.
 *
 * <p>
 * The export holds what the user sees: the {@link TableView#columns() displayed columns} in their
 * display order - without the ones that are no {@link Column#exportable() data} - and the
 * {@link TableView#rows(int, int) displayed rows} in their order, that is filtered, searched and
 * sorted as the table is. A cell is written from the typed {@link Column#exportValue(Object) value} of
 * its column, rendered by the {@link ExcelCellRenderer} configured for the column, so that a number
 * stays a number and a date a date in the sheet.
 * </p>
 *
 * <p>
 * The color roles the table tints its headings and cells in are written as the fill of the cells,
 * in the colors of the {@link #setRoleFills(Function) role fills}: a heading in the
 * {@link ColumnView#headerRole() role of its column}, a data cell in its
 * {@link TableView#cellColor(com.top_logic.table.Row, String) own role}, else in the
 * {@link TableView#rowColor(com.top_logic.table.Row) role of its row}. A cell without a role is not
 * filled.
 * </p>
 *
 * <p>
 * The heading and the cells of a column, the aggregates included, stand on the side the
 * {@link Column#alignment() alignment} of the column names. A cell whose content Excel puts there by
 * itself gets no alignment, and one its renderer or the template aligns keeps that one.
 * </p>
 *
 * <p>
 * The structure of the table is kept as an outline of the sheet: a group header row is written as a
 * bold row heading its members, which are grouped below it, and a tree node is grouped below its
 * parent at its depth. The {@link Aggregator#exportValue(Group) aggregates} of the columns stand in
 * the header row of the group as typed values in the format of their column. Nothing is left out for
 * being collapsed: every row is written visible at its outline level, also the rows a collapsed group
 * or tree node hides in the table (see {@link TableView#allRows()}); the reader folds them with the
 * buttons of the outline.
 * </p>
 *
 * <p>
 * An export is made in two steps: {@link #snapshot(TableView)} reads everything that is exported -
 * columns, rows and every cell value - from the table, in the request that asks for the export, and
 * {@link #write(Snapshot, String, ExportMonitor)} writes it into the workbook, which may be done on
 * another thread while the user goes on working with the table: it touches no row object.
 * </p>
 */
public class TableViewExcelExport {

	/** Width in Excel units (1/256 of a character) of one display pixel. */
	private static final int UNITS_PER_PIXEL = 256 / 7;

	/** The largest column width Excel accepts. */
	private static final int MAX_COLUMN_WIDTH = 255 * 256;

	/** The deepest outline level Excel offers. */
	private static final int MAX_OUTLINE_LEVEL = 7;

	/** Font size of the header row, matching the export of a classic table. */
	private static final double HEADER_FONT_SIZE = 12.0;

	/** The kinds of values a renderer tells apart, see {@link #sameKind(Object, Object)}. */
	private static final List<Class<?>> VALUE_KINDS =
		List.of(Number.class, Date.class, Boolean.class, Collection.class, String.class);

	private final Function<String, ExcelCellRenderer> _renderers;

	private String _sheetName;

	private Template _template;

	private boolean _streaming = true;

	private boolean _autoFit = true;

	private boolean _freezeHeader = true;

	private boolean _autoFilter = true;

	private Function<ValueColor, Color> _roleFills = role -> null;

	/**
	 * Creates a {@link TableViewExcelExport}.
	 *
	 * @param renderers
	 *        The {@link ExcelCellRenderer} for a column, by the column's {@link Column#name() name};
	 *        {@code null} for a column written by the {@link DefaultExcelCellRenderer}.
	 */
	public TableViewExcelExport(Function<String, ExcelCellRenderer> renderers) {
		_renderers = renderers;
	}

	/**
	 * The name of the sheet the table is written to.
	 *
	 * <p>
	 * {@code null} for the sheet a {@link #setTemplate(Template) template} starts with, and for a
	 * sheet of a default name without a template.
	 * </p>
	 */
	public TableViewExcelExport setSheetName(String sheetName) {
		_sheetName = sheetName;
		return this;
	}

	/**
	 * The workbook the table is written into, {@code null} for a new, empty one.
	 *
	 * <p>
	 * The table is written into the sheet of the {@link #setSheetName(String) configured name},
	 * which is created if the template has none, and into its first sheet when no name is given.
	 * Since the rows of a template must be updated in place, a template is never written
	 * {@link #setStreaming(boolean) streaming}.
	 * </p>
	 */
	public TableViewExcelExport setTemplate(Template template) {
		_template = template;
		return this;
	}

	/**
	 * Whether the workbook is written streaming: with a small, constant amount of memory, but
	 * without the formatting of structured text within cells.
	 */
	public TableViewExcelExport setStreaming(boolean streaming) {
		_streaming = streaming;
		return this;
	}

	/**
	 * Whether the column widths are fitted to the written values, instead of following the widths
	 * the columns are displayed with.
	 */
	public TableViewExcelExport setAutoFit(boolean autoFit) {
		_autoFit = autoFit;
		return this;
	}

	/**
	 * Whether the header row - and the frozen columns of the table - stay in place while the sheet
	 * scrolls.
	 */
	public TableViewExcelExport setFreezeHeader(boolean freezeHeader) {
		_freezeHeader = freezeHeader;
		return this;
	}

	/**
	 * Whether the header row offers Excel's filter on every column.
	 */
	public TableViewExcelExport setAutoFilter(boolean autoFilter) {
		_autoFilter = autoFilter;
		return this;
	}

	/**
	 * The fill colors of the color roles.
	 *
	 * <p>
	 * A heading or a cell drawn in a color role in the table is filled with the color the given
	 * function answers for that role; {@code null} leaves it unfilled. Cells of the same role share
	 * one cell style of the workbook. Without this setting, no cell is filled.
	 * </p>
	 */
	public TableViewExcelExport setRoleFills(Function<ValueColor, Color> roleFills) {
		_roleFills = roleFills;
		return this;
	}

	/**
	 * Takes what is to be exported from the given table.
	 *
	 * <p>
	 * Called in the request asking for the export: the columns, the rows, the header labels and
	 * every cell value are read from the table as it displays them at that moment - including the
	 * values of rows being edited - so that the writing, possibly on another thread, touches no row
	 * object and a later change of the table does not change the export.
	 * </p>
	 *
	 * @param view
	 *        The table to export.
	 * @return Everything {@link #write(Snapshot, String, ExportMonitor)} needs.
	 */
	public <R> Snapshot snapshot(TableView<R> view) {
		List<Column<R, ?>> definitions = new ArrayList<>();
		List<ExportColumn> columns = new ArrayList<>();
		int frozen = 0;
		int frozenDisplayed = view.frozenColumnCount();
		int index = 0;
		for (ColumnView columnView : view.columns()) {
			Column<R, ?> column = view.column(columnView.name());
			if (column != null && column.exportable()) {
				ExcelCellRenderer renderer = _renderers.apply(column.name());
				if (renderer == null) {
					renderer = DefaultExcelCellRenderer.INSTANCE;
				}
				definitions.add(column);
				// The custom context is the renderer's per-column state, created once per column as
				// the export of a classic table does.
				columns.add(new ExportColumn(label(columnView.label()), columnView.width(), renderer,
					renderer.newCustomContext(ViewRenderContext.COLUMN), columnView.headerRole(),
					column.alignment()));
				if (index < frozenDisplayed) {
					frozen++;
				}
			}
			index++;
		}

		List<ExportRow> rows = new ArrayList<>();
		for (com.top_logic.table.Row<R> row : view.allRows()) {
			int depth = row.depth();
			switch (row.kind()) {
				case DATA:
					rows.add(new ExportRow(values(definitions, row.data()), false, depth, roles(view, row, definitions)));
					break;
				case GROUP_HEADER:
				case AGGREGATE:
					rows.add(new ExportRow(groupCells(view, row, definitions), true, depth, List.of()));
					break;
			}
		}
		return new Snapshot(columns, rows, frozen);
	}

	private static <R> List<Object> values(List<Column<R, ?>> columns, R data) {
		List<Object> result = new ArrayList<>(columns.size());
		for (Column<R, ?> column : columns) {
			result.add(column.exportValue(data));
		}
		return result;
	}

	/**
	 * The color roles of the cells of a data row, in column order: the cell's own role, else the role
	 * of the row, {@code null} for a cell without either.
	 */
	private static <R> List<ValueColor> roles(TableView<R> view, com.top_logic.table.Row<R> row,
			List<Column<R, ?>> columns) {
		ValueColor rowRole = view.rowColor(row);
		List<ValueColor> result = new ArrayList<>(columns.size());
		for (Column<R, ?> column : columns) {
			ValueColor own = view.cellColor(row, column.name());
			result.add(own != null ? own : rowRole);
		}
		return result;
	}

	/**
	 * The cells of a group header or aggregation row: the {@link Aggregator#exportValue(Group) exported
	 * aggregates} of the columns, with the group's value and size in the first exported column of a
	 * group header.
	 */
	private static <R> List<Object> groupCells(TableView<R> view, com.top_logic.table.Row<R> row,
			List<Column<R, ?>> columns) {
		List<Object> result = new ArrayList<>(columns.size());
		for (Column<R, ?> column : columns) {
			if (row.kind() == RowKind.GROUP_HEADER && result.isEmpty()) {
				result.add(groupLabel(view, row.group()));
			} else {
				result.add(column.aggregate().map(aggregator -> aggregator.exportValue(row.group())).orElse(null));
			}
		}
		return result;
	}

	/**
	 * The heading of a group: its value as the column it is grouped by displays it, followed by the
	 * number of its rows.
	 *
	 * <p>
	 * The value is {@link TableView#groupText(Group) written by the table} rather than taken from
	 * its first cell of the row: the first displayed column may be one that is not exported.
	 * </p>
	 */
	private static <R> String groupLabel(TableView<R> view, Group<R> group) {
		return view.groupText(group) + " (" + group.size() + ")";
	}

	private static String label(ResKey key) {
		return key == null ? "" : Resources.getInstance().getString(key);
	}

	/**
	 * Writes the given snapshot into a workbook.
	 *
	 * <p>
	 * The format is decided in one place, and the file name is made to say it: with a
	 * {@link #setTemplate(Template) template}, the format of the template; otherwise the legacy
	 * format for a name ending in {@value POIUtil#XLS_SUFFIX} and the current one for any other
	 * name. The name then ends in the extension of that format, compared ignoring case.
	 * </p>
	 *
	 * @param snapshot
	 *        What {@link #snapshot(TableView)} took from the table.
	 * @param downloadName
	 *        The file name of the result, see above for its extension.
	 * @param monitor
	 *        What the progress is reported to.
	 * @return The workbook, written to a temporary file the caller discards once it is delivered.
	 */
	public ExportFile write(Snapshot snapshot, String downloadName, ExportMonitor monitor) throws IOException {
		Workbook workbook = createWorkbook(downloadName);
		String name = POIUtil.withExcelExtension(downloadName,
			workbook instanceof HSSFWorkbook ? POIUtil.XLS_SUFFIX : POIUtil.XLSX_SUFFIX);

		ExcelWriter writer = new ExcelWriter(workbook);
		writer.setAutoFit(_autoFit);
		String sheetName = sheetName(workbook);
		writer.newTable(sheetName);

		List<ExportColumn> columns = snapshot.columns();
		writeHeader(writer, columns);
		List<ViewRenderContext> contexts = new ArrayList<>(columns.size());
		for (ExportColumn column : columns) {
			contexts.add(new ViewRenderContext(column.customContext()));
		}

		List<ExportRow> rows = snapshot.rows();
		List<Object> samples = samples(rows, columns.size());
		int total = rows.size();
		boolean outline = false;
		int done = 0;
		for (ExportRow row : rows) {
			monitor.checkCancelled();
			writer.newRow();
			int excelRow = writer.currentRow();
			if (row.header()) {
				writeGroup(writer, columns, contexts, samples, row, done, excelRow);
			} else {
				writeData(writer, columns, contexts, row, done, excelRow);
			}
			if (row.level() > 0) {
				outline = true;
				applyOutline(workbook.getSheet(sheetName), excelRow, row.level());
			}
			done++;
			monitor.progress(done, total);
		}

		Sheet sheet = workbook.getSheet(sheetName);
		if (outline) {
			// A group header heads its members, so the outline's button sits on the row above them.
			sheet.setRowSumsBelow(false);
		}
		if (_freezeHeader) {
			writer.setFreezePane(snapshot.frozenColumns(), 1);
		}
		if (_autoFilter && !columns.isEmpty()) {
			sheet.setAutoFilter(new CellRangeAddress(0, Math.max(0, total), 0, columns.size() - 1));
		}
		if (!_autoFit) {
			for (int n = 0, size = columns.size(); n < size; n++) {
				sheet.setColumnWidth(n, Math.min(MAX_COLUMN_WIDTH, columns.get(n).width() * UNITS_PER_PIXEL));
			}
		}

		File file = writer.close();
		return new ExportFile(BinaryDataFactory.createBinaryDataWithName(file, name), file);
	}

	/**
	 * The workbook to write into: a copy of the template, else a new one in the format the name
	 * asks for.
	 */
	private Workbook createWorkbook(String downloadName) throws IOException {
		if (_template != null) {
			try (InputStream in = _template.open()) {
				return WorkbookFactory.create(in);
			}
		}
		if (downloadName.toLowerCase(Locale.ROOT).endsWith(POIUtil.XLS_SUFFIX)) {
			return new HSSFWorkbook();
		}
		return _streaming ? POIUtil.newStreamingWorkbook(10) : new XSSFWorkbook();
	}

	private String sheetName(Workbook workbook) {
		if (_sheetName != null) {
			// Excel restricts the characters and the length of a sheet name.
			return WorkbookUtil.createSafeSheetName(_sheetName);
		}
		if (workbook.getNumberOfSheets() > 0) {
			// The sheet a template starts with.
			return workbook.getSheetName(0);
		}
		return WorkbookUtil.createSafeSheetName(label(I18NConstants.DEFAULT_SHEET_NAME));
	}

	private void writeHeader(ExcelWriter writer, List<ExportColumn> columns) throws IOException {
		for (ExportColumn column : columns) {
			ExcelValue header = new ExcelValue(0, 0, column.label(), fill(column.headerRole()));
			header.setBold();
			header.setFontSize(HEADER_FONT_SIZE);
			writeCell(writer, column, header);
		}
	}

	private void writeData(ExcelWriter writer, List<ExportColumn> columns, List<ViewRenderContext> contexts,
			ExportRow row, int modelRow, int excelRow) throws IOException {
		List<Object> values = row.cells();
		List<ValueColor> roles = row.roles();
		for (int n = 0, size = columns.size(); n < size; n++) {
			ViewRenderContext context = contexts.get(n);
			context.update(values.get(n), modelRow, excelRow, n);
			Object cell = columns.get(n).renderer().renderCell(context);
			writeCell(writer, columns.get(n), filled(cell, n < roles.size() ? fill(roles.get(n)) : null));
		}
	}

	/**
	 * Writes a cell of the given column, on the side the column puts its content on.
	 */
	private static void writeCell(ExcelWriter writer, ExportColumn column, Object value) throws IOException {
		int row = writer.currentRow();
		int col = writer.currentColumn();
		writer.write(value);

		Cell cell = writer.resolveCell(row, col);
		HorizontalAlignment alignment =
			column.alignment() == ColumnAlignment.END ? HorizontalAlignment.RIGHT : HorizontalAlignment.LEFT;
		if (cell.getCellStyle().getAlignment() == HorizontalAlignment.GENERAL && !isAlignedByItself(cell, alignment)) {
			writer.align(cell, alignment);
		}
	}

	/**
	 * Whether Excel puts the content of the given cell on the given side without being told so: a
	 * number and a date to the right, a text to the left. The result of a formula is not known here,
	 * and an empty cell has nothing to align.
	 */
	private static boolean isAlignedByItself(Cell cell, HorizontalAlignment alignment) {
		return switch (cell.getCellType()) {
			case NUMERIC -> alignment == HorizontalAlignment.RIGHT;
			case STRING -> alignment == HorizontalAlignment.LEFT || cell.getStringCellValue().isEmpty();
			case BLANK, _NONE -> true;
			case BOOLEAN, ERROR, FORMULA -> false;
		};
	}

	/** The fill color of the given role, {@code null} for no role and a role without a fill. */
	private Color fill(ValueColor role) {
		return role == null ? null : _roleFills.apply(role);
	}

	/**
	 * The given rendered cell filled with the given color, the cell itself where it has no fill or
	 * the renderer gave it a background of its own.
	 */
	private static Object filled(Object cell, Color fill) {
		if (fill == null) {
			return cell;
		}
		if (cell instanceof ExcelValue value) {
			if (value.getBackgroundColor() == null) {
				value.setBackgroundColor(fill);
			}
			return value;
		}
		return new ExcelValue(0, 0, cell, fill);
	}

	/**
	 * For each column, the first value of a data row, {@code null} for a column without a value.
	 */
	private static List<Object> samples(List<ExportRow> rows, int columnCount) {
		Object[] result = new Object[columnCount];
		int missing = columnCount;
		for (ExportRow row : rows) {
			if (missing == 0) {
				break;
			}
			if (row.header()) {
				continue;
			}
			for (int n = 0; n < columnCount; n++) {
				if (result[n] == null && row.cells().get(n) != null) {
					result[n] = row.cells().get(n);
					missing--;
				}
			}
		}
		return Arrays.asList(result);
	}

	/**
	 * Writes a group header or aggregation row in bold: a text as it is, any other aggregate as the
	 * renderer of the column writes the values of the data rows.
	 *
	 * <p>
	 * An aggregate of another kind than these values - the number of members in a column of accounts -
	 * is written by the {@link DefaultExcelCellRenderer}, since the renderer of the column expects the
	 * values of the column.
	 * </p>
	 */
	private static void writeGroup(ExcelWriter writer, List<ExportColumn> columns, List<ViewRenderContext> contexts,
			List<Object> samples, ExportRow row, int modelRow, int excelRow) throws IOException {
		List<Object> values = row.cells();
		for (int n = 0, size = columns.size(); n < size; n++) {
			Object value = values.get(n);
			Object cell;
			if (value == null || value instanceof String) {
				cell = value == null ? "" : value;
			} else if (sameKind(value, samples.get(n))) {
				ViewRenderContext context = contexts.get(n);
				context.update(value, modelRow, excelRow, n);
				cell = columns.get(n).renderer().renderCell(context);
			} else {
				ExcelCellRenderer renderer = DefaultExcelCellRenderer.INSTANCE;
				ViewRenderContext context = new ViewRenderContext(renderer.newCustomContext(ViewRenderContext.COLUMN));
				context.update(value, modelRow, excelRow, n);
				cell = renderer.renderCell(context);
			}
			ExcelValue bold = cell instanceof ExcelValue excelValue ? excelValue : new ExcelValue(0, 0, cell);
			bold.setBold();
			writeCell(writer, columns.get(n), bold);
		}
	}

	/**
	 * Whether the given aggregate can be written like the given value of the column: numbers are of
	 * one kind whatever their class, and so are dates, collections, and everything else that is no
	 * text.
	 */
	private static boolean sameKind(Object aggregate, Object value) {
		if (value == null) {
			return false;
		}
		for (Class<?> kind : VALUE_KINDS) {
			if (kind.isInstance(aggregate) || kind.isInstance(value)) {
				return kind.isInstance(aggregate) && kind.isInstance(value);
			}
		}
		return true;
	}

	/**
	 * Puts the row into the outline of the sheet at the given level.
	 *
	 * <p>
	 * The row stays visible and no outline group is marked as collapsed: the reader folds the
	 * groups with the buttons of the outline.
	 * </p>
	 *
	 * <p>
	 * The row is still in memory when this is done, also for a streaming workbook that keeps only
	 * the last rows: the outline is set row by row, immediately after a row is written.
	 * </p>
	 */
	private static void applyOutline(Sheet sheet, int excelRow, int level) {
		for (int n = 0, levels = Math.min(level, MAX_OUTLINE_LEVEL); n < levels; n++) {
			sheet.groupRow(excelRow, excelRow);
		}
	}

	/**
	 * The source of a template workbook.
	 */
	@FunctionalInterface
	public interface Template {

		/**
		 * Opens the template's content. The caller closes the stream.
		 */
		InputStream open() throws IOException;

	}

	/**
	 * A written workbook.
	 *
	 * @param data
	 *        The workbook under its download name.
	 * @param file
	 *        The temporary file holding it.
	 */
	public record ExportFile(BinaryData data, File file) {

		/**
		 * Deletes the temporary file, once the workbook is delivered or given up.
		 */
		public void discard() {
			file.delete();
		}

	}

	/**
	 * What {@link TableViewExcelExport#snapshot(TableView)} takes from a table.
	 *
	 * @param columns
	 *        The columns to export, in display order.
	 * @param rows
	 *        The rows to export, in display order.
	 * @param frozenColumns
	 *        How many of the leading exported columns are frozen in the table.
	 */
	public record Snapshot(List<ExportColumn> columns, List<ExportRow> rows, int frozenColumns) {

		/**
		 * The number of rows the export writes below the header.
		 */
		public int rowCount() {
			return rows.size();
		}

	}

	/**
	 * A column of an export.
	 *
	 * @param label
	 *        The header text.
	 * @param width
	 *        The width in pixels the column is displayed with.
	 * @param renderer
	 *        How a value of the column is written into a cell.
	 * @param customContext
	 *        The renderer's {@link ExcelCellRenderer#newCustomContext(ExcelCellRenderer.ColumnContext) context} of this column.
	 * @param headerRole
	 *        The {@link ColumnView#headerRole() color role} of the heading, {@code null} for none.
	 * @param alignment
	 *        The {@link Column#alignment() side} the heading and the cells put their content on.
	 */
	public record ExportColumn(String label, int width, ExcelCellRenderer renderer, Object customContext,
			ValueColor headerRole, ColumnAlignment alignment) {
		// Pure value type.
	}

	/**
	 * A row of an export.
	 *
	 * @param cells
	 *        The cell values of a data row, or the heading and the aggregates of a group header, in
	 *        column order.
	 * @param header
	 *        Whether the row is a group header (or aggregation row), written in bold.
	 * @param level
	 *        The outline level of the row.
	 * @param roles
	 *        The color roles of the cells of a data row, in column order, {@code null} for a cell
	 *        without one; empty for a group header.
	 */
	public record ExportRow(List<Object> cells, boolean header, int level, List<ValueColor> roles) {
		// Pure value type.
	}

}
