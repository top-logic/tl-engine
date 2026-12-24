/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel;

import static test.com.top_logic.base.office.DistinctTimeZones.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import junit.framework.Test;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.office.POIUtil;
import com.top_logic.base.office.excel.POIExcelTemplate.POITemplateEntry;
import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.layout.provider.LabelProviderService;

/**
 * Test of writing and reading dates with {@link POIExcelContext} and {@link POIExcelAccess}.
 */
public class TestExcelReadWriteDates extends BasicTestCase {

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 15, 1, 30, 45);

	private static final LocalDateTime OUTSIDE = LocalDateTime.of(1899, 12, 30, 0, 0);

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

	/** {@link POIExcelContext} writes days and times and reads them back. */
	public void testContext() throws Exception {
		for (Workbook workbook : new Workbook[] { new XSSFWorkbook(), new HSSFWorkbook() }) {
			try (workbook) {
				Sheet sheet = workbook.createSheet("dates");
				Date day = inSystemZone(DAY);
				Date time = inUserZone(TIME);

				assertContextCell(sheet, 0, day, DAY, "15.03.2026", day);
				assertContextCell(sheet, 1, time, TIME, "15.03.2026 01:30", time);

				Calendar calendar = calendarWithOwnZone();
				Calendar copy = CalendarUtil.clone(calendar);
				assertContextCell(sheet, 2, calendar, TIME, "15.03.2026 01:30", time);
				assertEquals(copy, calendar);

				int styles = workbook.getNumCellStyles();
				assertContextCell(sheet, 3, day, DAY, "15.03.2026", day);
				assertContextCell(sheet, 4, time, TIME, "15.03.2026 01:30", time);
				assertEquals("Styles are shared.", styles, workbook.getNumCellStyles());
			}
		}
	}

	private static void assertContextCell(Sheet sheet, int row, Object value, LocalDateTime expected, String display,
			Date readBack) {
		POIExcelContext context = context(sheet, row);
		context.value(value);
		Cell cell = context.getCell(false);
		assertEquals(expected, cell.getLocalDateTimeCellValue());
		assertTrue(DateUtil.isCellDateFormatted(cell));
		assertEquals(display, new DataFormatter().formatCellValue(cell));
		assertEquals(readBack, context.<Object> value());
	}

	private static POIExcelContext context(Sheet sheet, int row) {
		return (POIExcelContext) ExcelContext.getInstance(sheet).row(row).column(0);
	}

	/** The date format a cell already has is kept. */
	public void testContextKeepsFormat() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			Sheet sheet = workbook.createSheet("dates");
			CellStyle style = workbook.createCellStyle();
			style.setDataFormat(workbook.createDataFormat().getFormat("yyyy"));
			sheet.createRow(0).createCell(0).setCellStyle(style);

			context(sheet, 0).value(inUserZone(TIME));

			assertEquals("yyyy", sheet.getRow(0).getCell(0).getCellStyle().getDataFormatString());
		}
	}

	/** {@link POIExcelContext} writes a date Excel cannot represent as text. */
	public void testContextOutsideRange() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			POIExcelContext context = context(workbook.createSheet("dates"), 0);
			context.value(inSystemZone(OUTSIDE));

			assertEquals(CellType.STRING, context.getCell(false).getCellType());
			assertEquals(ExcelDates.toText(OUTSIDE), context.<Object> value());
		}
	}

	/** A date replacing a template within a longer text is written as the user sees it. */
	public void testReplaceTemplate() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			Sheet sheet = workbook.createSheet("dates");
			Cell cell = sheet.createRow(0).createCell(0);
			for (LocalDateTime date : new LocalDateTime[] { DAY, TIME }) {
				cell.setCellValue("Due: <%DUE replace: true %>");
				POITemplateEntry entry = POIExcelValueSetter.parseTemplate(workbook).get(sheet).getEntry("DUE");

				POIExcelUtil.setCellValue(entry, date == DAY ? inSystemZone(date) : inUserZone(date));

				assertEquals("Due: " + ExcelDates.toText(date), cell.getStringCellValue());
			}
		}
	}

	/** The current time computed by a formula is read as the current time. */
	public void testFormulas() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			Sheet sheet = workbook.createSheet("dates");
			CellStyle style = workbook.createCellStyle();
			style.setDataFormat(workbook.createDataFormat().getFormat(ExcelValue.DATE_TIME_FORMAT_STANDARD));
			Cell cell = sheet.createRow(0).createCell(0);
			cell.setCellFormula("NOW()");
			cell.setCellStyle(style);

			File file = createTestFile("now", POIUtil.XLSX_SUFFIX);
			POIUtil.doWriteWorkbook(file, workbook);

			assertNow((Date) context(sheet, 0).<Object> value());
			assertNow((Date) new POIExcelAccess().getValues(BinaryDataFactory.createBinaryData(file),
				Map.of("dates", Set.of("A1"))).get("dates!A1"));
		}
	}

	private static void assertNow(Date date) {
		long difference = Math.abs(System.currentTimeMillis() - date.getTime());
		assertTrue("Difference: " + difference, difference < 5 * 60 * 1000);
	}

	/** {@link POIExcelAccess} writes days and times and reads them back. */
	public void testAccess() throws Exception {
		Date day = inSystemZone(DAY);
		Date time = inUserZone(TIME);

		ExcelValue formatted = new ExcelValue("Sheet0", "A4", time);
		formatted.setDataFormat(ExcelValue.DATE_FORMAT_D_MMM_YY);

		Map<String, Object> values = new HashMap<>();
		values.put("Sheet0!A1", day);
		values.put("Sheet0!A2", time);
		values.put("Sheet0!A3", calendarWithOwnZone());
		values.put("Sheet0!A5", inSystemZone(OUTSIDE));

		File simple = createTestFile("simple", POIUtil.XLSX_SUFFIX);
		File direct = createTestFile("direct", POIUtil.XLSX_SUFFIX);
		POIExcelAccess access = new POIExcelAccess();
		access.setValues(template(), simple, values);
		access.setValuesDirect(template(), direct, new ExcelValue[] {
			new ExcelValue("Sheet0", "A1", day),
			new ExcelValue("Sheet0", "A2", time),
			new ExcelValue("Sheet0", "A3", calendarWithOwnZone()),
			formatted,
			new ExcelValue("Sheet0", "A5", inSystemZone(OUTSIDE)),
		}, true);

		for (File file : new File[] { simple, direct }) {
			BinaryData data = BinaryDataFactory.createBinaryData(file);
			Map<String, Object> result = access.getValues(data);
			assertEquals(day, result.get("Sheet0!A1"));
			assertEquals(time, result.get("Sheet0!A2"));
			assertEquals(time, result.get("Sheet0!A3"));
			assertEquals(ExcelDates.toText(OUTSIDE), result.get("Sheet0!A5"));

			try (InputStream in = new FileInputStream(file); Workbook workbook = new XSSFWorkbook(in)) {
				Sheet sheet = workbook.getSheet("Sheet0");
				assertCell(sheet, 0, DAY, ExcelValue.DATE_FORMAT_STANDARD);
				assertCell(sheet, 1, TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD);
				assertCell(sheet, 2, TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD);
				if (file == direct) {
					assertCell(sheet, 3, TIME, ExcelValue.DATE_FORMAT_D_MMM_YY);
				}
			}
		}
	}

	private static void assertCell(Sheet sheet, int row, LocalDateTime value, String format) {
		Cell cell = sheet.getRow(row).getCell(0);
		assertEquals(value, cell.getLocalDateTimeCellValue());
		assertEquals(format, cell.getCellStyle().getDataFormatString());
	}

	/** An empty workbook with the sheet to write to. */
	private static InputStream template() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			workbook.createSheet("Sheet0");
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			workbook.write(out);
			return new ByteArrayInputStream(out.toByteArray());
		}
	}

	/** {@link #TIME} in a time zone that is neither the one of the user nor of the system. */
	private static Calendar calendarWithOwnZone() {
		Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("GMT-03:00"));
		calendar.clear();
		calendar.set(2026, Calendar.MARCH, 15, 1, 30, 45);
		calendar.set(Calendar.MILLISECOND, 999);
		return calendar;
	}

	/**
	 * The suite with the services needed for writing cells.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestExcelReadWriteDates.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				POITypeProvider.Module.INSTANCE));
	}

}
