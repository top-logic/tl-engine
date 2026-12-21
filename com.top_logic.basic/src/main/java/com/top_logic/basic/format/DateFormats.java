/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.format;

import java.text.DateFormat;
import java.text.DateFormatSymbols;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reading a point in time from a text a person has typed.
 *
 * @see NumberFormats
 */
public class DateFormats {

	/** What separates the parts of a point in time without carrying a meaning of its own. */
	private static final Pattern SEPARATORS = Pattern.compile("[,\\s\\u00A0\\u202F]+");

	/**
	 * A quoted text in the pattern of a {@link SimpleDateFormat}, or a year of three or more letters
	 * that stands apart from the neighboring fields.
	 */
	private static final Pattern QUOTED_OR_LONG_YEAR =
		Pattern.compile("'[^']*'|(?<![A-Za-z])y{3,}(?![A-Za-z])");

	/** The year in a pattern that reads two digits as a year close to the current one. */
	private static final String SHORT_YEAR = "yy";

	/** A text in a pattern that is written as it stands. */
	private static final Pattern QUOTED = Pattern.compile("'[^']*'");

	/** The parts of a point in time, the largest one first. */
	private static final List<Part> PARTS = List.of(
		new Part("yyyy", "yY"),
		// The day in the year and the week determine a month as well as a day.
		new Part("MM", "MLDw"),
		new Part("dd", "dDwW"),
		new Part("HH", "HkKh"),
		new Part("mm", "m"),
		new Part("ss", "s"),
		new Part("SSS", "S"));

	/**
	 * A part of a point in time.
	 *
	 * @param pattern
	 *        The pattern of a {@link SimpleDateFormat} writing this part.
	 * @param letters
	 *        The letters of such a pattern stating this part.
	 */
	private record Part(String pattern, String letters) {

		boolean isWrittenBy(String pattern) {
			return pattern.chars().anyMatch(letter -> letters.indexOf(letter) >= 0);
		}
	}

	private DateFormats() {
		// Static utilities only.
	}

	/**
	 * The point in time the given text denotes in the first of the given formats that reads it, or
	 * {@code null} if none does.
	 *
	 * @see #parse(DateFormat, String)
	 */
	public static Date parse(List<? extends DateFormat> formats, String text) {
		return parse(formats, text, null);
	}

	/**
	 * The point in time the given text denotes in the first of the given formats that reads it, or
	 * {@code null} if none does.
	 *
	 * @see #parse(DateFormat, String, Date)
	 */
	public static Date parse(List<? extends DateFormat> formats, String text, Date context) {
		for (DateFormat format : formats) {
			Date result = parse(format, text, context);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * The point in time the given text denotes in the given format, or {@code null} if it denotes
	 * none.
	 *
	 * <p>
	 * The whole text must be the value, and the value must exist: a 31st of February is none, also
	 * where the format is {@link DateFormat#isLenient() lenient}. The value is read in the time zone
	 * of the format.
	 * </p>
	 *
	 * <p>
	 * A format given by a pattern ({@link SimpleDateFormat}) reads what a person types for the text
	 * it writes:
	 * </p>
	 * <ul>
	 * <li>A year of two digits is a year close to the current one, as
	 * {@link SimpleDateFormat#set2DigitYearStart(Date)} describes, also where the format writes years
	 * of four digits: {@code 1.6.26} is in the year 2026.</li>
	 * <li>Commas and spaces of any kind between the parts are interchangeable: {@code 6/1/26 2:30 PM}
	 * is read by a format writing a comma after the date and a narrow no-break space before the half
	 * of the day.</li>
	 * </ul>
	 *
	 * @param format
	 *        The format the value is written in. It is not modified.
	 * @param text
	 *        The text to read, may be {@code null} or blank, which denotes no value.
	 */
	public static Date parse(DateFormat format, String text) {
		return parse(format, text, null);
	}

	/**
	 * The point in time the given text denotes in the given format, see
	 * {@link #parse(DateFormat, String)}, where the text is written with regard to another point in
	 * time.
	 *
	 * <p>
	 * A format given by a pattern may leave out parts of a point in time. The larger ones are those of
	 * the context: in {@code dd.MM.}, a text names a day in the year of the context. The smaller ones
	 * are the first possible: in {@code MM/yyyy}, a text names the first day of a month.
	 * </p>
	 *
	 * @param context
	 *        The point in time giving the parts larger than the smallest one the format writes,
	 *        {@code null} for those the format assumes by itself.
	 */
	public static Date parse(DateFormat format, String text, Date context) {
		if (text == null) {
			return null;
		}
		String trimmed = text.trim();
		if (trimmed.isEmpty()) {
			return null;
		}
		// A format is not safe to be used by several threads at once.
		DateFormat reader = (DateFormat) format.clone();
		reader.setLenient(false);
		if (reader instanceof SimpleDateFormat patternReader) {
			String pattern = withSpaces(withShortYear(patternReader.toPattern()));
			trimmed = withSpaces(trimmed).trim();
			String missing = context == null ? "" : missingParts(pattern);
			if (!missing.isEmpty()) {
				patternReader.applyPattern(missing);
				trimmed = patternReader.format(context) + trimmed;
			}
			patternReader.applyPattern(missing + pattern);
			DateFormatSymbols symbols = patternReader.getDateFormatSymbols();
			symbols.setAmPmStrings(
				Arrays.stream(symbols.getAmPmStrings()).map(DateFormats::withSpaces).toArray(String[]::new));
			patternReader.setDateFormatSymbols(symbols);
		}
		ParsePosition position = new ParsePosition(0);
		Date result = reader.parse(trimmed, position);
		return result != null && position.getIndex() == trimmed.length() ? result : null;
	}

	/**
	 * The pattern of the parts the given one leaves out although it writes a smaller one, each
	 * followed by a space.
	 */
	private static String missingParts(String pattern) {
		String written = QUOTED.matcher(pattern).replaceAll("");
		StringBuilder result = new StringBuilder();
		StringBuilder pending = new StringBuilder();
		for (Part part : PARTS) {
			if (part.isWrittenBy(written)) {
				result.append(pending);
				pending.setLength(0);
			} else {
				pending.append(part.pattern()).append(' ');
			}
		}
		return result.toString();
	}

	private static String withShortYear(String pattern) {
		return QUOTED_OR_LONG_YEAR.matcher(pattern).replaceAll(DateFormats::shortYear);
	}

	private static String shortYear(MatchResult match) {
		String found = match.group();
		return Matcher.quoteReplacement(found.startsWith("'") ? found : SHORT_YEAR);
	}

	private static String withSpaces(String text) {
		return SEPARATORS.matcher(text).replaceAll(" ");
	}

}
