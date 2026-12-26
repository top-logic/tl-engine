/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test of the cell types {@link ExcelFile} writes for dates.
 */
public class TestExcelFile extends AbstractSearchExpressionTest {

	private static final LocalDate DAY = LocalDate.of(2026, 3, 15);

	private static final Instant POINT_IN_TIME = Instant.parse("2026-03-15T10:30:00Z");

	/** The time of {@link #POINT_IN_TIME} the user sees. */
	private static final LocalDateTime USER_TIME = LocalDateTime.of(2026, 3, 15, 16, 0);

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

	public void testDayIsDateCell() throws Exception {
		Date systemMidnight = DistinctTimeZones.inSystemZone(DAY.atStartOfDay());
		Row row = writeRow("values -> excelFile([excelSheet([$values])])", List.of(DAY, systemMidnight));

		assertDateCell(row.getCell(0), "yyyy-mm-dd", DAY.atStartOfDay());
		assertDateCell(row.getCell(1), "yyyy-mm-dd", DAY.atStartOfDay());
	}

	public void testPointInTimeIsDateCellInUserTimeZone() throws Exception {
		assertEquals(Date.from(POINT_IN_TIME), DistinctTimeZones.inUserZone(USER_TIME));
		LocalDateTime localDateTime = LocalDateTime.of(2026, 3, 15, 8, 45);
		Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("GMT+01:00"));
		calendar.setTime(Date.from(POINT_IN_TIME));
		Row row = writeRow("values -> excelFile([excelSheet([$values])])",
			List.of(Date.from(POINT_IN_TIME), POINT_IN_TIME, localDateTime, calendar));

		assertDateCell(row.getCell(0), "yyyy-mm-dd hh:mm", USER_TIME);
		assertDateCell(row.getCell(1), "yyyy-mm-dd hh:mm", USER_TIME);
		assertDateCell(row.getCell(2), "yyyy-mm-dd hh:mm", localDateTime);
		assertDateCell(row.getCell(3), "yyyy-mm-dd hh:mm", LocalDateTime.of(2026, 3, 15, 11, 30));
	}

	public void testMillisecondsAreCutOff() throws Exception {
		LocalDateTime lastMilli = LocalDateTime.of(2026, 3, 15, 23, 59, 59, 999_000_000);
		Row row = writeRow("values -> excelFile([excelSheet([$values])])",
			List.of(Date.from(POINT_IN_TIME.plusMillis(789)), lastMilli));

		assertDateCell(row.getCell(0), "yyyy-mm-dd hh:mm", USER_TIME);
		assertDateCell(row.getCell(1), "yyyy-mm-dd hh:mm", LocalDateTime.of(2026, 3, 15, 23, 59, 59));
	}

	public void testExplicitNumberFormatWins() throws Exception {
		Row row = writeRow("""
			day -> excelFile([excelSheet([
				excelCell(content: $day, style: excelStyle(numberFormat: "DD.MM.YYYY"))
			])])
			""", DAY);

		assertDateCell(row.getCell(0), "DD.MM.YYYY", DAY.atStartOfDay());
	}

	public void testStyleSharedWithNumberCellKeepsItsFormat() throws Exception {
		Row row = writeRow("""
			day -> excelFile([excelSheet([
				excelCell(content: [$day, 42], style: excelStyle(bold: true))
			])])
			""", DAY);

		assertDateCell(row.getCell(0), "yyyy-mm-dd", DAY.atStartOfDay());
		Cell number = row.getCell(1);
		assertEquals(CellType.NUMERIC, number.getCellType());
		assertFalse("The date format is not given to other cells of the style.", DateUtil.isCellDateFormatted(number));
	}

	public void testDateOutsideExcelIsText() throws Exception {
		Row row = writeRow("values -> excelFile([excelSheet([$values])])", List.of(LocalDate.of(1899, 12, 31)));

		assertEquals(CellType.STRING, row.getCell(0).getCellType());
	}

	private static void assertDateCell(Cell cell, String format, LocalDateTime value) {
		assertEquals(CellType.NUMERIC, cell.getCellType());
		assertTrue(DateUtil.isCellDateFormatted(cell));
		assertEquals(format, cell.getCellStyle().getDataFormatString());
		assertEquals(value, cell.getLocalDateTimeCellValue());
	}

	private static Row writeRow(String script, Object argument) throws Exception {
		Expr expr = ExprFormat.INSTANCE.getValue("excel", script);
		BinaryData excel = (BinaryData) QueryExecutor.compile(expr).execute(argument);
		try (InputStream in = excel.getStream(); XSSFWorkbook workbook = new XSSFWorkbook(in)) {
			return workbook.getSheetAt(0).getRow(0);
		}
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestExcelFile.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(TimeZones.Module.INSTANCE)));
	}

}
