/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel.handler;

import java.time.LocalDateTime;
import java.util.Calendar;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Workbook;

import com.top_logic.base.office.PoiTypeHandler;
import com.top_logic.base.office.excel.ExcelDates;
import com.top_logic.base.office.excel.POITypeSupporter;

/**
 * Set calendar values to excel cells via POI.
 * 
 * <p>
 * See {@link ExcelDates} for the date and time that is written. A date Excel cannot represent is
 * written as text.
 * </p>
 *
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public class CalendarPOIType implements PoiTypeHandler {

	/** Number of characters Excel needs to display a day. */
	private static final int DATE_LENGTH = "dd.MM.yyyy".length();

	/** Number of characters Excel needs to display a day with its time. */
	private static final int DATE_TIME_LENGTH = "dd.MM.yyyy HH:mm".length();

	private static final StringPOIType TEXT_TYPE = new StringPOIType();

	@Override
	public Class<?> getHandlerClass() {
		return Calendar.class;
	}

	@Override
	public int setValue(Cell aCell, Workbook aWorkbook, Object aValue, POITypeSupporter aSupport) {
		LocalDateTime date = ExcelDates.toLocalDateTime(aValue);
		if (!ExcelDates.isInRange(date)) {
			return TEXT_TYPE.setValue(aCell, aWorkbook, ExcelDates.toText(date), aSupport);
		}

		boolean hasTime = ExcelDates.hasTime(date);
		aCell.setCellValue(date);
		aCell.setCellStyle(hasTime ? aSupport.getDateTimeStyle() : aSupport.getDateStyle());

		return hasTime ? DATE_TIME_LENGTH : DATE_LENGTH;
	}
}

