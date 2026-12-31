/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.table;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.element.TableElement;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnResolution;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.tool.export.ExcelCellRenderer;
import com.top_logic.tool.export.tableview.ExportMonitor;
import com.top_logic.tool.export.tableview.TableViewExcelExport;
import com.top_logic.util.model.ModelService;

/**
 * Tests what the columns of a {@code <table>} contribute to an Excel export of its groups: the
 * aggregates reach the header rows of the groups in the format of the cells of their column, and
 * heading, cells and aggregates stand on the side the column is aligned to.
 */
public class TestAggregateExport extends BasicTestCase {

	private static final String TABLE = "table";

	private static final String FORMAT = "#,##0.00##";

	private static final String COLUMNS =
		"<table rows='[]'><columns>"
			+ "<computed-column name='month' type='tl.core:String' value=\"$row['month']\"/>"
			+ "<computed-column name='account' type='tl.core:String' value=\"$row['account']\"/>"
			+ "<computed-column name='cost' type='tl.core:Double'>"
			+ "<annotations><format><decimal pattern='" + FORMAT + "'/></format></annotations>"
			+ "<value>$row['cost']</value>"
			+ "<aggregate>{ priced = $members.map(r -> $r['cost']).filter(c -> $c != null);"
			+ " if($priced.isEmpty(), null, $priced.sum()) }</aggregate>"
			+ "</computed-column>"
			+ "<computed-column name='note' type='tl.core:String' value=\"$row['account']\""
			+ " aggregate=\"'of ' + $members.size()\"/>"
			+ "</columns></table>";

	private static final String ALIGNED =
		"<table rows='[]'><columns>"
			+ "<computed-column name='month' type='tl.core:String' value=\"$row['month']\"/>"
			+ "<computed-column name='textEnd' type='tl.core:String' align='end' value=\"$row['account']\""
			+ " aggregate=\"'of ' + $members.size()\"/>"
			+ "<computed-column name='numberStart' type='tl.core:Double' align='start' value=\"$row['cost']\""
			+ " aggregate='$members.size()'/>"
			+ "<computed-column name='text' type='tl.core:String' value=\"$row['account']\""
			+ " aggregate=\"'of ' + $members.size()\"/>"
			+ "<computed-column name='number' type='tl.core:Double' value=\"$row['cost']\""
			+ " aggregate='$members.size()'/>"
			+ "<dynamic-columns name='dynamic' type='tl.core:String' columns=\"['end', 'start']\""
			+ " column-name='$column' align='$column' value=\"$row['account']\""
			+ " aggregate=\"'of ' + $members.size()\"/>"
			+ "</columns></table>";

	/**
	 * Tests the alignment of the heading, the header row of a group and a data row: only what Excel
	 * would put on the other side is aligned.
	 */
	public void testAlignment() throws Exception {
		HorizontalAlignment none = HorizontalAlignment.GENERAL;
		HorizontalAlignment left = HorizontalAlignment.LEFT;
		HorizontalAlignment right = HorizontalAlignment.RIGHT;

		try (Workbook workbook = export(ALIGNED, List.of(row("2026-01", "a", 0.5)), "month")) {
			Sheet sheet = workbook.getSheetAt(0);
			assertEquals(List.of(none, right, none, none, right, right, none), alignments(sheet.getRow(0)));
			assertEquals("2026-01 (1)", sheet.getRow(1).getCell(0).getStringCellValue());
			assertEquals(List.of(none, right, left, none, none, right, none), alignments(sheet.getRow(1)));
			assertEquals(0.5, sheet.getRow(2).getCell(2).getNumericCellValue());
			assertEquals(List.of(none, right, left, none, none, right, none), alignments(sheet.getRow(2)));
		}
	}

	private static List<HorizontalAlignment> alignments(Row row) {
		List<HorizontalAlignment> result = new ArrayList<>();
		for (Cell cell : row) {
			result.add(cell.getCellStyle().getAlignment());
		}
		return result;
	}

	/**
	 * Tests the header rows of nested groups: the sum as number, a missing sum and a column without
	 * aggregate as empty cells, a text as text.
	 */
	public void testNestedGroups() throws Exception {
		List<Object> rows = List.of(
			row("2026-01", "a", 0.0022), row("2026-01", "a", 0.5), row("2026-01", "b", null),
			row("2026-02", "b", null));

		try (Workbook workbook = export(COLUMNS, rows, "month", "account")) {
			Sheet sheet = workbook.getSheetAt(0);
			assertGroup(sheet.getRow(1), "2026-01 (3)", 0.5022, "of 3");
			assertGroup(sheet.getRow(2), "a (2)", 0.5022, "of 2");
			assertAmount(0.0022, sheet.getRow(3).getCell(2));
			assertAmount(0.5, sheet.getRow(4).getCell(2));
			assertGroup(sheet.getRow(5), "b (1)", null, "of 1");
			assertGroup(sheet.getRow(7), "2026-02 (1)", null, "of 1");
			assertGroup(sheet.getRow(8), "b (1)", null, "of 1");
			assertEquals(9, sheet.getLastRowNum());
		}
	}

	/**
	 * The workbook a table of the given declaration is exported to, grouped by the given columns.
	 */
	private static Workbook export(String table, List<Object> rows, String... groupBy) throws Exception {
		Map<String, ExcelCellRenderer> renderers = new HashMap<>();
		List<Column<Object, ?>> columns = columns(table, renderers);
		DefaultTableView<Object> view = DefaultTableView.create(columns, new ListRowSource<>(rows, columns));
		view.group(new GroupSpec(List.of(groupBy)));

		TableViewExcelExport export = new TableViewExcelExport(renderers::get);
		BinaryData file = export.write(export.snapshot(view), "test", ExportMonitor.NONE).data();
		try (InputStream in = file.getStream()) {
			return WorkbookFactory.create(in);
		}
	}

	private static void assertGroup(Row row, String heading, Double sum, String note) {
		assertEquals(heading, row.getCell(0).getStringCellValue());
		assertEquals("", row.getCell(1).getStringCellValue());
		if (sum == null) {
			assertEquals("", row.getCell(2).getStringCellValue());
		} else {
			assertAmount(sum, row.getCell(2));
		}
		assertEquals(note, row.getCell(3).getStringCellValue());
	}

	private static void assertAmount(double expected, Cell cell) {
		assertEquals(CellType.NUMERIC, cell.getCellType());
		assertEquals(expected, cell.getNumericCellValue(), 1e-9);
		assertEquals(FORMAT, cell.getCellStyle().getDataFormatString());
	}

	private static Map<String, Object> row(String month, String account, Double cost) {
		Map<String, Object> result = new HashMap<>();
		result.put("month", month);
		result.put("account", account);
		result.put("cost", cost);
		return result;
	}

	private static List<Column<Object, ?>> columns(String source, Map<String, ExcelCellRenderer> renderers)
			throws Exception {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestAggregateExport.class);
		ConfigurationReader reader = new ConfigurationReader(context,
			Collections.singletonMap(TABLE, TypedConfiguration.getConfigurationDescriptor(TableElement.Config.class)));
		reader.setSource(CharacterContents.newContent(source));
		TableElement.Config table = (TableElement.Config) reader.read();

		ViewContext view = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		List<Column<Object, ?>> result = new ArrayList<>();
		for (var config : table.getColumns().getColumns()) {
			ColumnDeclaration declaration = context.getInstance(config);
			for (ColumnSetup setup : declaration.resolve(new ColumnResolution(List.of(), view))) {
				renderers.put(setup.name(), setup.exportRenderer());
				result.add(setup.buildColumn());
			}
		}
		context.checkErrors();
		return result;
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAggregateExport.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
				POITypeProvider.Module.INSTANCE));
	}
}
