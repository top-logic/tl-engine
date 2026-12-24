/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.format;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.TestCase;

import com.top_logic.basic.format.DateFormats;

/**
 * Tests reading a typed point in time with {@link DateFormats}.
 */
@SuppressWarnings("javadoc")
public class TestDateFormats extends TestCase {

	private static final String MINUTES = "yyyy-MM-dd HH:mm";

	public void testYearOfTwoDigits() {
		for (String pattern : List.of("dd.MM.yyyy", "dd.MM.yy", "dd.MM.y")) {
			assertReads("2026-06-01 00:00", pattern, Locale.GERMANY, "1.6.26");
			assertReads("2026-06-01 00:00", pattern, Locale.GERMANY, "01.06.2026");
		}
		assertReads("2026-06-01 00:00", "yyyy/MM/dd", Locale.ROOT, "26/6/1");
		assertReads("0026-06-01 00:00", "dd.MM.yyyy", Locale.GERMANY, "01.06.0026");
	}

	/** A year without separators to its neighbors is found by its number of digits only. */
	public void testYearWithoutSeparators() {
		assertReads("2026-06-01 00:00", "yyyyMMdd", Locale.ROOT, "20260601");
	}

	/** A quoted text of the pattern is no year. */
	public void testQuotedText() {
		assertReads("2026-06-01 00:00", "'yyyy' dd.MM.yyyy", Locale.ROOT, "yyyy 1.6.26");
		assertReads("2026-06-01 14:30", "dd.MM.yyyy HH:mm 'Uhr'", Locale.GERMANY, "1.6.26 14:30 Uhr");
	}

	public void testSeparators() {
		String pattern = "M/d/yy, h:mm a";
		for (String text : List.of("6/1/26, 2:30 PM", "6/1/26, 2:30 PM", "6/1/26 2:30 pm", " 6/1/26  2:30 PM ")) {
			assertReads("2026-06-01 14:30", pattern, Locale.US, text);
		}
		assertReads("2026-06-01 00:00", "MMM d, y", Locale.US, "Jun 1 2026");
	}

	/** What a format writes is read by it in every language, also one writing {@code 2:30 p. m.}. */
	public void testReadsWhatIsWritten() {
		Date moment = new Date(1780315200000L);
		for (Locale locale : DateFormat.getAvailableLocales()) {
			if (!new SimpleDateFormat("y", locale).format(moment).equals("2026")) {
				// Other digits or another calendar.
				continue;
			}
			DateFormat format = new SimpleDateFormat("d/M/yyyy, h:mm\u202Fa", locale);
			assertEquals(locale.toString(), moment, DateFormats.parse(format, format.format(moment)));
		}
	}

	/** A day whose first hour is left out by the change to summer time is a day like any other. */
	public void testDayWithoutMidnight() {
		SimpleDateFormat format = new SimpleDateFormat("dd.MM.yyyy", Locale.ROOT);
		format.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo"));
		Date day = DateFormats.parse(format, "04.11.2018");
		assertNotNull(day);
		assertEquals("04.11.2018", format.format(day));
	}

	/** Larger parts a format leaves out are those of the context, smaller ones the first possible. */
	public void testPartsLeftOut() throws ParseException {
		assertReadsIn("2024-07-02 00:00", "dd.MM.", "02.07.");
		assertReadsIn("2024-02-29 00:00", "dd.MM.", "29.2.");
		assertReadsIn("2024-07-02 08:15", "dd.MM. HH:mm 'Uhr'", "02.07. 08:15 Uhr");
		assertReadsIn("2024-06-15 08:15", "HH:mm", "8:15");
		assertReadsIn("2024-06-03 00:00", "dd", "3");
		assertReadsIn("2025-07-01 00:00", "MM/yyyy", "07/2025");
		assertReadsIn("2025-01-01 00:00", "yyyy", "2025");
		assertReadsIn("2025-07-02 00:00", "dd.MM.yyyy", "2.7.25");

		SimpleDateFormat dayOfMonth = new SimpleDateFormat("dd.MM.", Locale.ROOT);
		assertNull("No leap year.", DateFormats.parse(dayOfMonth, "29.02.", minutes("2023-06-15 14:30")));
		assertNull(DateFormats.parse(dayOfMonth, "31.02.", minutes("2024-06-15 14:30")));
	}

	private static void assertReadsIn(String expected, String pattern, String text) throws ParseException {
		Date result =
			DateFormats.parse(new SimpleDateFormat(pattern, Locale.ROOT), text, minutes("2024-06-15 14:30"));
		assertEquals(pattern + " reads " + text, minutes(expected), result);
	}

	private static Date minutes(String text) throws ParseException {
		return new SimpleDateFormat(MINUTES, Locale.ROOT).parse(text);
	}

	public void testNoValue() {
		DateFormat format = new SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY);
		assertTrue("A lenient format.", format.isLenient());
		for (String text : new String[] { null, "", " ", "abc", "31.02.2026", "01.06.2026x", "01.06." }) {
			assertNull(text, DateFormats.parse(format, text));
		}
		assertTrue("The format is not modified.", format.isLenient());
		assertEquals("dd.MM.yyyy", ((SimpleDateFormat) format).toPattern());
	}

	public void testFirstFormatThatReads() {
		List<DateFormat> formats =
			List.of(new SimpleDateFormat("MMM d, y", Locale.US), new SimpleDateFormat("M/d/yy", Locale.US));

		assertEquals(DateFormats.parse(formats, "Jun 1, 2026"), DateFormats.parse(formats, "6/1/26"));
		assertNotNull(DateFormats.parse(formats, "6/1/26"));
		assertNull(DateFormats.parse(formats, "1.6.26"));
	}

	private static void assertReads(String expected, String pattern, Locale locale, String text) {
		Date result = DateFormats.parse(new SimpleDateFormat(pattern, locale), text);
		assertNotNull(pattern + " reads " + text, result);
		assertEquals(pattern + " reads " + text, expected, new SimpleDateFormat(MINUTES, Locale.ROOT).format(result));
	}

}
