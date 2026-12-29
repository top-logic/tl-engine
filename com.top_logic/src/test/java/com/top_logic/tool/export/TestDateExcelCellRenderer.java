/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import static test.com.top_logic.base.office.DistinctTimeZones.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.Format;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.tool.export.ValueRenderContext;

import com.top_logic.base.office.POIUtil;
import com.top_logic.base.office.excel.ExcelAccess;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.security.ProtectedValue;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Test of {@link DateExcelCellRenderer}: a cell shows a date as its display format does,
 * independently of the time zone of the server.
 */
public class TestDateExcelCellRenderer extends BasicTestCase {

	private static final LocalDateTime DAY = LocalDateTime.of(2026, 3, 15, 0, 0);

	private static final LocalDateTime TIME = LocalDateTime.of(2026, 3, 15, 1, 30, 45);

	private DistinctTimeZones _zones;

	private Locale _localeBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_zones = new DistinctTimeZones();
		_localeBefore = ThreadContext.getLocale();
		ThreadContext.getThreadContext().setCurrentLocale(Locale.GERMANY);
	}

	@Override
	protected void tearDown() throws Exception {
		ThreadContext.getThreadContext().setCurrentLocale(_localeBefore);
		_zones.restore();
		super.tearDown();
	}

	/** A format showing the date only writes the day in the system time zone. */
	public void testTimestampAsDay() throws Exception {
		DateFormat format = HTMLFormatter.getInstance().getDateFormat();

		Date evening = inSystemZone(DAY.withHour(22));
		assertEquals("The user has the next day.", 16, day(evening, ThreadContext.getTimeZone()));
		Date morning = inSystemZone(DAY.withHour(3));
		assertEquals("The server has the previous day.", 14, day(morning, TimeZone.getDefault()));

		for (Date value : List.of(evening, morning, inSystemZone(DAY))) {
			assertEquals("15.03.2026", format.format(value));
			assertDate(DAY, ExcelValue.DATE_FORMAT_STANDARD, render(format, null, value));
		}
	}

	/** A format showing the date in the time zone of the user writes that day. */
	public void testDayInUserZone() throws Exception {
		SimpleDateFormat format = userFormat("dd.MM.yyyy");
		Date evening = inSystemZone(DAY.withHour(22));

		assertEquals("16.03.2026", format.format(evening));
		assertDate(DAY.plusDays(1), ExcelValue.DATE_FORMAT_STANDARD, render(format, null, evening));
	}

	/** A format showing date and time writes both, and a day as that day. */
	public void testDateTime() throws Exception {
		DateFormat format = HTMLFormatter.getInstance().getMediumDateTimeFormat();

		assertDate(TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD, render(format, null, inUserZone(TIME)));
		assertDate(DAY, ExcelValue.DATE_TIME_FORMAT_STANDARD, render(format, null, inSystemZone(DAY)));
	}

	/** A format showing the time in the system time zone is followed. */
	public void testDateTimeInSystemZone() throws Exception {
		SimpleDateFormat format = systemFormat("dd.MM.yyyy HH:mm");
		assertDate(TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD, render(format, null, inSystemZone(TIME)));
	}

	/** A format showing the time only. */
	public void testTime() throws Exception {
		LocalDateTime time = LocalDateTime.of(1970, 1, 1, 10, 30, 15);
		Date value = inUserZone(time);

		Cell minutes = render(HTMLFormatter.getInstance().getShortTimeFormat(), null, value);
		assertDate(time, DateExcelCellRenderer.TIME_FORMAT, minutes);
		assertEquals("10:30", display(minutes));

		Cell seconds = render(HTMLFormatter.getInstance().getTimeFormat(), null, value);
		assertDate(time, DateExcelCellRenderer.TIME_SECONDS_FORMAT, seconds);
		assertEquals("10:30:15", display(seconds));
	}

	/** A time that happens to be midnight in the system time zone is no day. */
	public void testTimeAtSystemMidnight() throws Exception {
		Date value = inSystemZone(LocalDateTime.of(1970, 1, 1, 0, 0));
		DateFormat format = HTMLFormatter.getInstance().getShortTimeFormat();
		assertFalse("00:00".equals(format.format(value)));

		Cell cell = render(format, null, value);
		assertEquals(format.format(value), cell.getLocalDateTimeCellValue().toLocalTime().toString());
	}

	/** An annotated pattern is displayed by Excel as by the application. */
	public void testPattern() throws Exception {
		Date evening = inSystemZone(DAY.withHour(22));
		for (String pattern : new String[] { "d. MMMMM y", "dd.MM.yyyy", "yyyy-MM", "MMMM yy", "EEEE, d. LLLL yyyy" }) {
			SimpleDateFormat format = systemFormat(pattern);
			Cell cell = render(format, pattern, evening);
			assertEquals(DAY, cell.getLocalDateTimeCellValue());
			assertEquals(pattern, format.format(evening), display(cell));
		}
		assertEquals("15. M\u00E4rz 2026", display(render(systemFormat("d. MMMMM y"), "d. MMMMM y", evening)));

		String dateTime = "dd.MM.yyyy HH:mm:ss";
		assertEquals("15.03.2026 01:30:45", display(render(userFormat(dateTime), dateTime, inUserZone(TIME))));
	}

	/** Conversion of patterns to Excel formats. */
	public void testToExcelFormat() {
		assertExcelFormat("d. MMMM yyyy;@", "d. MMMMM y");
		assertExcelFormat("ddd dd/MM/yy;@", "E dd/MM/yy");
		assertExcelFormat("dd.MM.yyyy HH:mm:ss.000;@", "dd.MM.yyyy HH:mm:ss.SSS");
		assertExcelFormat("h:mm am/pm;@", "h:mm a");
		assertExcelFormat("HH\"h\"mm;@", "HH'h'mm");
		assertExcelFormat("d.M.yy \"am Tag\";@", "d.M.yy 'am Tag'");
		assertExcelFormat("h \"o'clock\";@", "h 'o''clock'");

		// Excel has no week number, era, day in the year or time zone.
		for (String pattern : new String[] { "YYYY ww", "d.M.y G", "D", "HH:mm z", "HH:mm XXX", "d \"x\"", "d;M",
			"HH:mm,SSS" }) {
			assertNull(pattern, DateExcelCellRenderer.toExcelFormat(Locale.ROOT, pattern));
		}
		assertEquals("[$-0407]dd.MM.yyyy;@", DateExcelCellRenderer.toExcelFormat(Locale.GERMANY, "dd.MM.yyyy"));
	}

	private static void assertExcelFormat(String expected, String pattern) {
		assertEquals(expected, DateExcelCellRenderer.toExcelFormat(Locale.ROOT, pattern));
	}

	/** A pattern without an equivalent uses the built-in format showing the same parts. */
	public void testPatternWithoutEquivalent() throws Exception {
		assertDate(DAY, ExcelValue.DATE_FORMAT_STANDARD,
			render(systemFormat("YYYY 'hm' ww"), "YYYY 'hm' ww", inSystemZone(DAY)));
		assertDate(TIME, ExcelValue.DATE_TIME_FORMAT_STANDARD,
			render(userFormat("dd.MM.yyyy HH:mm z"), "dd.MM.yyyy HH:mm z", inUserZone(TIME)));
	}

	/** Values that are no dates are written as by the default renderer. */
	public void testOtherValues() {
		Date evening = inSystemZone(DAY.withHour(22));
		DateFormat format = HTMLFormatter.getInstance().getDateFormat();

		assertEquals(renderDefault(null), renderValue(format, null, null));
		assertEquals("", renderValue(format, null, null).getValue());

		ProtectedValue blocked = new ProtectedValue(Collections.emptySet(), evening);
		assertEquals(renderDefault(blocked), renderValue(format, null, blocked));
		assertTrue(renderValue(format, null, blocked).getValue() instanceof String);

		ProtectedValue allowed = new ProtectedValue(Collections.singleton(SimpleBoundCommandGroup.EXPORT), evening);
		assertEquals(inSystemZone(DAY), renderValue(format, null, allowed).getValue());
	}

	/** Without a known date format, there is no renderer. */
	public void testNoDateFormat() {
		assertNull(DateExcelCellRenderer.forFormat(null, null));
		assertNull(DateExcelCellRenderer.forFormat(new DecimalFormat("#,##0.00"), "#,##0.00"));
	}

	private static int day(Date date, TimeZone zone) {
		return date.toInstant().atZone(zone.toZoneId()).getDayOfMonth();
	}

	private static SimpleDateFormat userFormat(String pattern) {
		return format(pattern, ThreadContext.getTimeZone());
	}

	private static SimpleDateFormat systemFormat(String pattern) {
		return format(pattern, TimeZones.systemTimeZone());
	}

	private static SimpleDateFormat format(String pattern, TimeZone zone) {
		SimpleDateFormat result = new SimpleDateFormat(pattern, Locale.GERMANY);
		result.setTimeZone(zone);
		return result;
	}

	private static void assertDate(LocalDateTime expected, String format, Cell cell) {
		assertEquals(CellType.NUMERIC, cell.getCellType());
		assertEquals(expected, cell.getLocalDateTimeCellValue());
		assertEquals(format, cell.getCellStyle().getDataFormatString());
	}

	private static String display(Cell cell) {
		return new DataFormatter(Locale.GERMANY).formatCellValue(cell);
	}

	private static ExcelValue renderDefault(Object value) {
		return DefaultExcelCellRenderer.INSTANCE.renderCell(new ValueRenderContext(value));
	}

	private static ExcelValue renderValue(Format format, String pattern, Object value) {
		return DateExcelCellRenderer.forFormat(format, pattern).renderCell(new ValueRenderContext(value));
	}

	/** The cell of a workbook with the given value. */
	private static Cell render(Format format, String pattern, Object value) throws Exception {
		File file = createTestFile("date", POIUtil.XLSX_SUFFIX);
		ExcelAccess.newInstance().setValuesDirect(template(), file,
			new ExcelValue[] { renderValue(format, pattern, value) }, true);
		try (InputStream in = new FileInputStream(file); Workbook workbook = new XSSFWorkbook(in)) {
			return workbook.getSheetAt(0).getRow(0).getCell(0);
		}
	}

	private static InputStream template() throws Exception {
		try (Workbook workbook = new XSSFWorkbook()) {
			workbook.createSheet("Sheet0");
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			workbook.write(out);
			return new ByteArrayInputStream(out.toByteArray());
		}
	}

	/**
	 * The suite with the services needed for writing cells.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestDateExcelCellRenderer.class,
				TimeZones.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				POITypeProvider.Module.INSTANCE));
	}

}
