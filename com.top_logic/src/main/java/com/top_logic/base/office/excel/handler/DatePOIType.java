/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.office.excel.handler;

import java.util.Date;

import com.top_logic.base.office.excel.ExcelDates;

/**
 * Set date values to excel cells via POI.
 * 
 * <p>
 * See {@link ExcelDates} for the date and time that is written.
 * </p>
 * 
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public class DatePOIType extends CalendarPOIType {

	@Override
	public Class<?> getHandlerClass() {
		return Date.class;
	}
}

