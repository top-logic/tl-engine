/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import junit.framework.Test;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * Test of the values {@link ParseExcel} reads from cells with dates, numbers and formulas.
 */
public class TestParseExcel extends AbstractSearchExpressionTest {

	private static final String PARSE = "file -> $file.parseExcel(raw: true)";

	private static final String PARSE_FORMULAS_AS_TEXT = "file -> $file.parseExcel(raw: true, evaluateFormulas: false)";

	private static final String ROUND_TRIP =
		"values -> excelFile([excelSheet([$values])]).parseExcel(raw: true)";

	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private static final String DATE_FORMAT = "dd.mm.yyyy";

	private static final String DATE_TIME_FORMAT = "dd.mm.yyyy hh:mm";

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 15, 16, 30, 20);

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

	public void testDateCells() throws Exception {
		List<?> values = parse(PARSE, row -> {
			dateCell(row, 0, DATE_FORMAT).setCellValue(DAY);
			dateCell(row, 1, DATE_TIME_FORMAT).setCellValue(TIME);
		});

		assertEquals(List.of(DistinctTimeZones.inSystemZone(DAY), DistinctTimeZones.inUserZone(TIME)), values);
	}

	public void testNumberStaysNumber() throws Exception {
		List<?> values = parse(PARSE, row -> {
			row.createCell(0).setCellValue(46096.5);
			row.createCell(1).setCellFormula("A1+1");
		});

		assertEquals(List.of(46096.5, 46097.5), values);
	}

	public void testDateFormulas() throws Exception {
		List<?> values = parse(PARSE, row -> {
			dateCell(row, 0, DATE_FORMAT).setCellFormula("DATE(2026,3,15)");
			dateCell(row, 1, DATE_TIME_FORMAT).setCellFormula("DATE(2026,3,15)+TIME(16,30,20)");
			Cell outdated = dateCell(row, 2, DATE_FORMAT);
			outdated.setCellFormula("A1+1");
			// The result stored in the file is not the one of the evaluation.
			outdated.setCellValue(1.0);
		});

		assertEquals(List.of(
			DistinctTimeZones.inSystemZone(DAY),
			DistinctTimeZones.inUserZone(TIME),
			DistinctTimeZones.inSystemZone(DAY.plusDays(1))), values);
	}

	public void testCurrentTimeFormula() throws Exception {
		// Excel dates are rounded to milliseconds.
		long before = System.currentTimeMillis() - 1000;
		List<?> values = parse(PARSE, row -> dateCell(row, 0, DATE_TIME_FORMAT).setCellFormula("NOW()"));
		long after = System.currentTimeMillis() + 1000;

		long now = ((Date) values.get(0)).getTime();
		assertTrue("Expected the current time: " + values, before <= now && now <= after);
	}

	public void testOtherFormulaResults() throws Exception {
		List<?> values = parse(PARSE, row -> {
			dateCell(row, 0, DATE_FORMAT).setCellFormula("\"a\"&\"b\"");
			dateCell(row, 1, DATE_FORMAT).setCellFormula("1<2");
			dateCell(row, 2, DATE_FORMAT).setCellFormula("1/0");
		});

		assertEquals(List.of("ab", true, "1/0"), values);
	}

	public void testFormulasAsText() throws Exception {
		List<?> values = parse(PARSE_FORMULAS_AS_TEXT,
			row -> dateCell(row, 0, DATE_FORMAT).setCellFormula("DATE(2026,3,15)"));

		assertEquals(List.of("DATE(2026,3,15)"), values);
	}

	public void testRoundTrip() throws Exception {
		Date day = DistinctTimeZones.inSystemZone(DAY);
		Date time = DistinctTimeZones.inUserZone(TIME);

		assertEquals(List.of(day, time, 42.0), firstRow(ROUND_TRIP, List.of(day, time, 42)));
	}

	public void testRoundTripCutsMilliseconds() throws Exception {
		Date time = DistinctTimeZones.inUserZone(TIME);

		assertEquals(List.of(time), firstRow(ROUND_TRIP, List.of(new Date(time.getTime() + 789))));
	}

	private static Cell dateCell(Row row, int column, String format) {
		XSSFWorkbook workbook = (XSSFWorkbook) row.getSheet().getWorkbook();
		CellStyle style = workbook.createCellStyle();
		style.setDataFormat(workbook.createDataFormat().getFormat(format));
		Cell cell = row.createCell(column);
		cell.setCellStyle(style);
		return cell;
	}

	private static List<?> parse(String script, Consumer<Row> cells) throws Exception {
		try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			cells.accept(workbook.createSheet().createRow(0));
			workbook.write(out);
			BinaryData file = BinaryDataFactory.createBinaryData(out.toByteArray(), XLSX, "test.xlsx");
			return firstRow(script, file);
		}
	}

	private static List<?> firstRow(String script, Object argument) throws Exception {
		Expr expr = ExprFormat.INSTANCE.getValue("excel", script);
		List<?> rows = (List<?>) QueryExecutor.compile(expr).execute(argument);
		return (List<?>) rows.get(0);
	}

	/**
	 * The suite with the services TL-Script needs.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestParseExcel.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(TimeZones.Module.INSTANCE)));
	}

}
