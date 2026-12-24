/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.export;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

import junit.framework.Test;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.AbstractLayoutTest;

import com.top_logic.base.office.POIUtil;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.layout.ReadOnlyAccessor;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.table.DefaultTableData;
import com.top_logic.layout.table.TableData;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.AbstractCommandHandler;

/**
 * Test for {@link StreamingExcelExportHandler}.
 */
public class TestStreamingExcelExportHandler extends AbstractLayoutTest {

	/** Column whose cells are {@link Date}s. */
	private static final String DATE_COLUMN = "date";

	/** Column whose cells are {@link FormField}s with a {@link Date} value. */
	private static final String FIELD_COLUMN = "field";

	private static final String[] COLUMNS = { DATE_COLUMN, FIELD_COLUMN };

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 15, 1, 30, 45);

	private DistinctTimeZones _zones;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_zones = new DistinctTimeZones();
	}

	@Override
	protected void tearDown() throws Exception {
		_zones.restore();
		super.tearDown();
	}

	/** Dates in an XLSX file written with {@link StreamingExcelExportHandler.Config#getStreaming()}. */
	public void testDatesStreaming() throws IOException {
		doTestDates(true, POIUtil.XLSX_SUFFIX, XSSFWorkbook.class);
	}

	/** Dates in an XLSX file written without streaming. */
	public void testDatesNonStreaming() throws IOException {
		doTestDates(false, POIUtil.XLSX_SUFFIX, XSSFWorkbook.class);
	}

	/** Dates in a file of the legacy XLS format. */
	public void testDatesLegacy() throws IOException {
		doTestDates(true, POIUtil.XLS_SUFFIX, HSSFWorkbook.class);
	}

	/**
	 * A day is exported as that day, a point in time as displayed to the user, both independent of the
	 * time zone of the server.
	 */
	private void doTestDates(boolean streaming, String suffix, Class<? extends Workbook> format)
			throws IOException {
		Date day = DistinctTimeZones.inSystemZone(DAY);
		Date time = DistinctTimeZones.inUserZone(TIME);

		// The values in the time zone of the server differ from the expected ones, even in the day.
		assertEquals(LocalDateTime.of(2026, 3, 14, 13, 0), inServerZone(day));
		assertEquals(LocalDateTime.of(2026, 3, 14, 10, 0, 45), inServerZone(time));

		BinaryData export = export(table(List.of(day, time)), streaming, "dates" + suffix);
		assertEquals("dates" + suffix, export.getName());

		try (InputStream in = export.getStream(); Workbook workbook = POIUtil.newWorkbook(export.getName(), in)) {
			assertInstanceof(workbook, format);
			Sheet sheet = workbook.getSheetAt(0);
			assertEquals("Header and two rows.", 2, sheet.getLastRowNum());
			for (int column = 0; column < COLUMNS.length; column++) {
				assertDateCell(sheet.getRow(1).getCell(column), DAY, ExcelValue.DATE_FORMAT_STANDARD);
				assertDateCell(sheet.getRow(2).getCell(column), TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD);
			}
		}
	}

	private static LocalDateTime inServerZone(Date date) {
		ZoneId serverZone = TimeZone.getDefault().toZoneId();
		return LocalDateTime.ofInstant(date.toInstant(), serverZone);
	}

	private static void assertDateCell(Cell cell, LocalDateTime value, String format) {
		assertEquals(CellType.NUMERIC, cell.getCellType());
		assertEquals(value, cell.getLocalDateTimeCellValue());
		assertEquals(format, cell.getCellStyle().getDataFormatString());
	}

	private static BinaryData export(TableData table, boolean streaming, String fileName) {
		StreamingExcelExportHandler.Config config =
			AbstractCommandHandler.createConfig(StreamingExcelExportHandler.class, "testExport");
		config.update(config.descriptor().getProperty(StreamingExcelExportHandler.Config.STREAMING), streaming);
		TableExportHandler handler = new TableExportHandler(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config, table, fileName);
		return handler.createDownloadData(() -> {
			// The progress is not displayed.
		}, (level, message, ex) -> assertNull(ex), null, null);
	}

	private static TableData table(List<Date> rows) {
		TableConfiguration config = TableConfigurationFactory.table();
		config.declareColumn(DATE_COLUMN).setAccessor(new ReadOnlyAccessor<Date>() {
			@Override
			public Object getValue(Date row, String property) {
				return row;
			}
		});
		config.declareColumn(FIELD_COLUMN).setAccessor(new ReadOnlyAccessor<Date>() {
			@Override
			public Object getValue(Date row, String property) {
				return FormFactory.newDateField(FIELD_COLUMN, row, false);
			}
		});
		return DefaultTableData.createAnonymousTableData(new ObjectTableModel(COLUMNS, config, rows));
	}

	/**
	 * {@link StreamingExcelExportHandler} exporting a given table instead of the one displayed by a
	 * component.
	 */
	private static class TableExportHandler extends StreamingExcelExportHandler {

		private final TableData _table;

		private final String _fileName;

		/**
		 * Creates a {@link TableExportHandler}.
		 */
		TableExportHandler(InstantiationContext context, Config config, TableData table, String fileName) {
			super(context, config);
			_table = table;
			_fileName = fileName;
		}

		@Override
		protected TableData extractTableData(LayoutComponent component) {
			return _table;
		}

		@Override
		protected String getFilename(LayoutComponent component, Object model) {
			return _fileName;
		}
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return AbstractLayoutTest.suite(
			ServiceTestSetup.createSetup(TestStreamingExcelExportHandler.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				POITypeProvider.Module.INSTANCE));
	}

}
