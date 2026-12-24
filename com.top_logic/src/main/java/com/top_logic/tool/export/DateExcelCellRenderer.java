/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import java.text.DateFormat;
import java.text.Format;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.poi.ss.util.DateFormatConverter;

import com.top_logic.base.office.excel.ExcelDates;
import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.TLType;

/**
 * {@link ExcelCellRenderer} writing a {@link Date} as the application displays it with a certain
 * {@link DateFormat}.
 * 
 * <ul>
 * <li>A format showing only the date writes the displayed day: the day of the value in the time zone
 * of the format, without a time.</li>
 * <li>A format showing only the time of day writes the time in the time zone of the format.</li>
 * <li>A format showing both writes the point in time as {@link ExcelDates} describes, but in the time
 * zone of the format, if that is not the one of the user.</li>
 * </ul>
 * 
 * <p>
 * The cell has the Excel format equivalent to the pattern configured for the display. Without such a
 * pattern, it has a built-in format of Excel showing the same parts of the date, which Excel displays
 * in the order of the reader's region.
 * </p>
 * 
 * <p>
 * Everything that is no {@link Date} is written as {@link DefaultExcelCellRenderer} does.
 * </p>
 * 
 * @see #forType(TLType, Format, String)
 */
public class DateExcelCellRenderer extends AbstractExcelCellRenderer {

	/** Excel's built-in format of a time of day with hours and minutes. */
	public static final String TIME_FORMAT = "h:mm";

	/** Excel's built-in format of a time of day with hours, minutes and seconds. */
	public static final String TIME_SECONDS_FORMAT = "h:mm:ss";

	/** The letters of a {@link SimpleDateFormat} pattern standing for a part of the date. */
	private static final Pattern DATE_FIELD = Pattern.compile("[GyYMLwWDdFEu]");

	/** The letters of a {@link SimpleDateFormat} pattern standing for a part of the time of day. */
	private static final Pattern TIME_FIELD = Pattern.compile("[aHkKhmsS]");

	/** The letter of a {@link SimpleDateFormat} pattern standing for the seconds. */
	private static final char SECONDS_FIELD = 's';

	/** A text in a {@link SimpleDateFormat} pattern that is displayed as it stands. */
	private static final Pattern LITERAL = Pattern.compile("'[^']*'");

	/** A {@link #LITERAL}, or a field given by one or more equal letters. */
	private static final Pattern LITERAL_OR_FIELD = Pattern.compile("'[^']*'|([A-Za-z])\\1*");

	/** An apostrophe within a {@link SimpleDateFormat} pattern. */
	private static final String ESCAPED_APOSTROPHE = "''";

	/** Stands for an {@link #ESCAPED_APOSTROPHE} while a pattern is converted. */
	private static final String APOSTROPHE_PLACEHOLDER = "\uE000";

	/**
	 * A pattern without {@link #LITERAL literals} that has an equivalent in Excel: There are no week
	 * numbers, eras or time zones in Excel, and some characters have a special meaning there.
	 */
	private static final Pattern CONVERTIBLE =
		Pattern.compile("(?:[yMEdHhKkmsa.,:/()+\\-\\p{Zs}" + APOSTROPHE_PLACEHOLDER + "]|(?<=s\\.)S+)*");

	private final String _dataFormat;

	private final TimeZone _zone;

	private final boolean _showsDate;

	private final boolean _showsTime;

	private DateExcelCellRenderer(String dataFormat, TimeZone zone, boolean showsDate, boolean showsTime) {
		_dataFormat = dataFormat;
		_zone = zone;
		_showsDate = showsDate;
		_showsTime = showsTime;
	}

	/**
	 * The renderer for the single values of a type holding dates.
	 * 
	 * <p>
	 * A renderer that is
	 * {@link LabelProviderService#getExcelCellRendererForType(TLType) registered for the type} is
	 * used, unless a pattern is configured for the display.
	 * </p>
	 * 
	 * @param type
	 *        The type of the values.
	 * @param displayFormat
	 *        See {@link #forFormat(Format, String)}.
	 * @param pattern
	 *        See {@link #forFormat(Format, String)}.
	 * @return The renderer to use, <code>null</code> for the default renderer.
	 */
	public static ExcelCellRenderer forType(TLType type, Format displayFormat, String pattern) {
		if (pattern == null) {
			ExcelCellRenderer registered = LabelProviderService.getInstance().getExcelCellRendererForType(type);
			if (registered != null) {
				return registered;
			}
		}
		return forFormat(displayFormat, pattern);
	}

	/**
	 * The renderer writing dates as the given format displays them to the current user.
	 * 
	 * @param displayFormat
	 *        The format the application displays the values with.
	 * @param pattern
	 *        The {@link SimpleDateFormat} pattern configured for the display, <code>null</code> if
	 *        the format is defined by other means, e.g. by a style that depends on the language of
	 *        the user.
	 * @return The renderer, <code>null</code> if it is unknown which parts of a date the format
	 *         displays.
	 */
	public static DateExcelCellRenderer forFormat(Format displayFormat, String pattern) {
		// The formats of the user are proxies, their copy is the actual format.
		if (!(displayFormat instanceof DateFormat) || !(displayFormat.clone() instanceof SimpleDateFormat format)) {
			return null;
		}
		String fields = withoutLiterals(format.toPattern());
		boolean showsTime = TIME_FIELD.matcher(fields).find();
		boolean showsDate = DATE_FIELD.matcher(fields).find() || !showsTime;

		String dataFormat = pattern == null ? null : toExcelFormat(ThreadContext.getLocale(), pattern);
		if (dataFormat == null && showsTime) {
			if (showsDate) {
				dataFormat = ExcelValue.DATE_TIME_FORMAT_STANDARD;
			} else {
				dataFormat = fields.indexOf(SECONDS_FIELD) >= 0 ? TIME_SECONDS_FORMAT : TIME_FORMAT;
			}
		}
		return new DateExcelCellRenderer(dataFormat, format.getTimeZone(), showsDate, showsTime);
	}

	/**
	 * The Excel format displaying the same as the given {@link SimpleDateFormat} pattern.
	 * 
	 * @param locale
	 *        The language of the names of months and days.
	 * @param pattern
	 *        The pattern to convert.
	 * @return The Excel format, <code>null</code> if there is no equivalent one.
	 * 
	 * @implNote {@link DateFormatConverter} converts a field only in its usual lengths, and has no
	 *           support for an apostrophe.
	 */
	static String toExcelFormat(Locale locale, String pattern) {
		if (pattern.indexOf('"') >= 0) {
			return null;
		}
		String normalized = LITERAL_OR_FIELD.matcher(pattern.replace(ESCAPED_APOSTROPHE, APOSTROPHE_PLACEHOLDER))
			.replaceAll(match -> Matcher.quoteReplacement(normalizeField(match.group())));
		if (!CONVERTIBLE.matcher(withoutLiterals(normalized)).matches()) {
			return null;
		}
		return DateFormatConverter.convert(locale, normalized).replace(APOSTROPHE_PLACEHOLDER, "'");
	}

	/**
	 * The given field in the length {@link DateFormatConverter} expects for the same display.
	 */
	private static String normalizeField(String field) {
		int length = field.length();
		switch (field.charAt(0)) {
			case 'M':
			case 'L':
				return "M".repeat(Math.min(length, 4));
			case 'E':
				return length < 4 ? "EEE" : "EEEE";
			case 'y':
				return length == 2 ? "yy" : "yyyy";
			case 'a':
				return "a";
			case 'd':
			case 'H':
			case 'h':
			case 'K':
			case 'k':
			case 'm':
			case 's':
				return field.substring(0, Math.min(length, 2));
			case 'S':
				return field.substring(0, Math.min(length, 3));
			default:
				return field;
		}
	}

	private static String withoutLiterals(String pattern) {
		return LITERAL.matcher(pattern).replaceAll("");
	}

	@Override
	protected ExcelValue renderValue(RenderContext context, Object cellValue, int excelRow, int excelColumn) {
		Object value = DefaultExcelCellRenderer.getExportValue(context, cellValue);
		if (!(value instanceof Date date)) {
			return new ExcelValue(excelRow, excelColumn, value);
		}
		ExcelValue result = new ExcelValue(excelRow, excelColumn, displayedValue(date));
		if (_dataFormat != null) {
			result.setDataFormat(_dataFormat);
		}
		return result;
	}

	private Object displayedValue(Date date) {
		if (!_showsTime) {
			return ExcelDates.toDay(date, _zone);
		}
		if (_showsDate && _zone.equals(ThreadContext.getTimeZone())) {
			return date;
		}
		return CalendarUtil.createCalendar(date, _zone);
	}

}
