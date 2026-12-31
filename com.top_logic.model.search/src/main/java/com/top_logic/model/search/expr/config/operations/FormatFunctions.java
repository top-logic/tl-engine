/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Format;
import java.text.MessageFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.format.FormatDefinition;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions formatting and parsing values.
 */
@ScriptPrefix("")
public class FormatFunctions extends TLScriptFunctions {

	/**
	 * Constructs a number format with the given pattern for either {@link #parse parse()} or
	 * {@link #format format()} calls.
	 *
	 * <p>
	 * See <a
	 * href="https://docs.oracle.com/javase/8/docs/api/java/text/DecimalFormat.html">DecimalFormat</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Format with #</b>
	 * </p>
	 *
	 * <pre>numberFormat("###,###.###").format(123456.59874)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 123.456,599
	 * </p>
	 *
	 * <p>
	 * <b>Format with # and 0</b>
	 * </p>
	 *
	 * <pre>numberFormat("###,###.000").format(123456.5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 123.456,500
	 * </p>
	 *
	 * <p>
	 * <b>Less characters</b>
	 * </p>
	 *
	 * <pre>numberFormat("###,###.###").format(123456.5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 123.456,5
	 * </p>
	 *
	 * @param pattern
	 *        The pattern in which to format. It is specified as follows:
	 *
	 *        <ul>
	 *        <li>0 - a number, if present, otherwise 0</li>
	 *        <li># - a number, if present, otherwise nothing</li>
	 *        <li>. - Specifies where to place the decimal separator.</li>
	 *        <li>, - specifies where the grouping separator should be placed</li>
	 *        <li>for other symbols see <a
	 *        href="https://docs.oracle.com/javase/8/docs/api/java/text/DecimalFormat.html">DecimalFormat</a></li>
	 *        </ul>
	 * @return A number format that can now be used for {@link #parse parse()} or
	 * {@link #format format()} calls.
	 */
	@Label("Number format")
	@SideEffectFree
	@CallDependent(CallProperties.ConstantForNull.class)
	public static Format numberFormat(@Mandatory String pattern) {
		return pattern == null ? null
			: new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(ThreadContext.getLocale()));
	}

	/**
	 * Constructs a date format with the given pattern for either {@link #parse parse()} or
	 * {@link #format format()} calls.
	 *
	 * <p>
	 * See <a
	 * href="https://docs.oracle.com/javase/8/docs/api/java/text/SimpleDateFormat.html">SimpleDateFormat</a>.
	 * </p>
	 *
	 * <p>
	 * By default, the format renders values in the current user's time zone. When a
	 * <code>timeZone</code> is given, the value is rendered in that time zone instead. This matters
	 * when formatting a {@link DateFunctions#toSystemCalendar calendar} value: passing its
	 * {@link CalendarFunctions#timeZone time zone} renders the
	 * instant as the day it represents in that zone, avoiding a day/month/year shift when the
	 * calendar's time zone differs from the user's time zone.
	 * </p>
	 *
	 * <p>
	 * <b>Format</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy").format(date(2012, 11, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 05-12-2012
	 * </p>
	 *
	 * <p>
	 * <b>Parse</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy").parse("04-12-12")</pre>
	 *
	 * <p>
	 * <b>Output:</b> 04.12.2012
	 * </p>
	 *
	 * <p>
	 * <b>Format a calendar in its own time zone</b>
	 * </p>
	 *
	 * <pre>cal = date(2025, 11, 1).toSystemCalendar();
	 * dateFormat("yyyy-MM-dd", $cal.timeZone()).format($cal.toDate())</pre>
	 *
	 * <p>
	 * <b>Output:</b> 2025-12-01
	 * </p>
	 *
	 * @param pattern
	 *        The pattern in which to format. The following characters are possible:
	 *
	 *        <ul>
	 *        <li>y - year</li>
	 *        <li>M - month in year</li>
	 *        <li>d - day in month</li>
	 *        <li>for other symbols see <a
	 *        href="https://docs.oracle.com/javase/8/docs/api/java/text/SimpleDateFormat.html">SimpleDateFormat</a>.</li>
	 *        </ul>
	 * @param timeZone
	 *        The time zone in which to render the value. Accepts a time-zone id string (e.g.
	 *        <code>"Asia/Tokyo"</code>), the string <code>"system"</code> for the application's configured
	 *        system time zone, the string <code>"user"</code> for the current user's time zone, or the
	 *        {@link CalendarFunctions#timeZone time zone} of a calendar. Type: String / Business
	 *        Object. Default: Current user's
	 *        time zone.
	 * @return A date format which can now be used for {@link #parse parse()} or
	 * {@link #format format()} calls.
	 */
	@Label("Date format")
	@SideEffectFree
	public static Format dateFormat(@Mandatory String pattern, Object timeZone) {
		if (pattern == null) {
			return null;
		}
		SimpleDateFormat format = new SimpleDateFormat(pattern, ThreadContext.getLocale());
		format.setTimeZone(timeZone != null ? asTimeZone(CALL, timeZone) : ThreadContext.getTimeZone());
		return format;
	}

	/**
	 * Constructs a message format with the specified pattern for either {@link #parse parse()} or
	 * {@link #format format()} calls.
	 *
	 * <p>
	 * See <a
	 * href="https://docs.oracle.com/javase/8/docs/api/java/text/MessageFormat.html">MessageFormat</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Simple formatting</b>
	 * </p>
	 *
	 * <pre>messageFormat("Good {0}, {1}! Today we have {2} degrees.").format("Morning", "Sir", 19)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"Good Morning Sir! Today we have 19 degrees."</code>
	 * </p>
	 *
	 * <p>
	 * With {@link #fill fill()} applied directly to the format string, the same formatting can be
	 * achieved without explicitly creating a format.
	 * </p>
	 *
	 * <pre>"Good {0}, {1}! Today we have {2} degrees."fill("Morning", "Sir", 19)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"Good Morning Sir! Today we have 19 degrees."</code>
	 * </p>
	 *
	 * <p>
	 * <b>Formatting with format type</b>
	 * </p>
	 *
	 * <pre>messageFormat("At {1,time} on {1,date}, there was {2} on planet {0,number,integer}.").format(7, now(), "a disturbance in the Force")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"At 15:36:40 on 11.10.2021, there was a disturbance in the Force on
	 * planet 7."</code>
	 * </p>
	 *
	 * <p>
	 * The date is used several times in this message and formatted accordingly using time and date.
	 * </p>
	 *
	 * <p>
	 * <b>Parse</b>
	 * </p>
	 *
	 * <pre>messageFormat("Good {0}!").parse("Good Morning!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> List of parse results, here <code>["Morning"]</code>.
	 * </p>
	 *
	 * @param pattern
	 *        The pattern in which formatting is to take place. Placeholders can be defined
	 *        (<code>{0}</code>, <code>{1}</code> etc.), which are then filled with parameters during
	 *        formatting. These placeholders can also define format types and subformat types in order to
	 *        additionally format the parameters (<code>{0, number, integer}</code>, <code>{1,
	 *        date</code><code>}</code> etc.). For more information on possible patterns, see <a
	 *        href="https://docs.oracle.com/javase/8/docs/api/java/text/MessageFormat.html">MessageFormat</a>.
	 * @return A message format that can now be used for {@link #parse parse()} or
	 * {@link #format format()} calls.
	 */
	@Label("Message format")
	@SideEffectFree
	public static Format messageFormat(@Mandatory String pattern) {
		return pattern == null ? null : new MessageFormat(pattern, ThreadContext.getLocale());
	}

	/**
	 * Retrieves a format instance via its configuration ID and initializes it. This function enables
	 * access to preconfigured formatting defined in the Service Editor under "Format configurations"
	 * and can be used for {@link #parse parse()} or {@link #format format()} calls.
	 *
	 * <p>
	 * <b>Use of a configured date format</b>
	 * </p>
	 *
	 * <pre>configuredFormat("short-date").format(date(2012, 11, 31))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 31.12.12
	 * </p>
	 *
	 * <p>
	 * <b>Use of a configured currency format</b>
	 * </p>
	 *
	 * <pre>configuredFormat("euro").format(123456.5)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 123,456.50 €
	 * </p>
	 *
	 * <p>
	 * <b>Parsing a formatted number</b>
	 * </p>
	 *
	 * <pre>configuredFormat("number").parse("1.234,56")</pre>
	 *
	 * <p>
	 * <b>Output:</b> 1,234.56
	 * </p>
	 *
	 * @param id
	 *        The configuration ID of the format to be retrieved.
	 * @return A format instance that can be used for {@link #parse parse()} or {@link #format format()}
	 * calls.
	 *         Throws an error message for invalid input, with references to available format definitions.
	 */
	@Label("Format configuration")
	@SideEffectFree
	public static Format configuredFormat(@Mandatory String id) {
		if (StringServices.isEmpty(id)) {
			throw new TopLogicException(I18NConstants.ERROR_EMPTY_FORMAT_ID);
		}
		FormatterService formatterService = FormatterService.getInstance();
		FormatDefinition<?> formatDefinition = formatterService.getFormatDefinition(id);
		if (formatDefinition == null) {
			String call = "configuredFormat(\"" + id + "\")";
			String availableFormats = String.join(", ", formatterService.getFormats());
			throw new TopLogicException(I18NConstants.ERROR_INVALID_FORMAT_ID.fill(call, availableFormats));
		}
		return formatDefinition.newFormat(formatterService.getConfig(), ThreadContext.getTimeZone(),
			ThreadContext.getLocale());
	}

	/**
	 * Formats the given objects in the specified format. If more than one value is given, the format
	 * is called with an array of these values as argument (useful for
	 * {@link #messageFormat messageFormat()}).
	 *
	 * <p>
	 * <b>Number format</b>
	 * </p>
	 *
	 * <pre>numberFormat("###,###.###").format(123456.59874)</pre>
	 *
	 * <p>
	 * <b>Output:</b> 123.456,599
	 * </p>
	 *
	 * <p>
	 * See {@link #numberFormat Number format}
	 * </p>
	 *
	 * <p>
	 * <b>Date format</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy").format(date(2012, 11, 5))</pre>
	 *
	 * <p>
	 * <b>Output:</b> 05-12-2012
	 * </p>
	 *
	 * <p>
	 * See {@link #dateFormat Date format}
	 * </p>
	 *
	 * <p>
	 * <b>Message Format</b>
	 * </p>
	 *
	 * <pre>messageFormat("Good {0}, {1}! Today we have {2} degrees.").format("Morning", "Sir", 19)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Good Morning Sir! Today we have 19 degrees.
	 * </p>
	 *
	 * <p>
	 * Multiple values for <a class="tlObject" href="?page=Format">format()</a> are supplied here so that they can all be
	 * inserted
	 * into the placeholders in <code>MessageFormat</code>. See {@link #messageFormat Message format}.
	 * </p>
	 *
	 * @param format
	 *        The format to be used (e.g. {@link #numberFormat Number format},
	 *        {@link #dateFormat Date format} or
	 *        {@link #messageFormat Message format})
	 * @param value
	 *        The object to be formatted.
	 * @return A string representing the object in the given format. Type: String.
	 */
	@Label("Formatting")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.STRING_TYPE)
	public static Object format(@Mandatory Format format, Object... value) {
		if (value.length == 1) {
			Object input = value[0];
			if (input == null) {
				return null;
			}
			if (format instanceof MessageFormat messageFormat) {
				return formatMessage(messageFormat, input);
			}
			return formatValue(format, input);
		} else {
			if (format instanceof MessageFormat) {
				return format.format(value);
			}
			return formatEach(format, Arrays.asList(value));
		}
	}

	private static String formatMessage(MessageFormat format, Object input) {
		Object[] args;
		if (input instanceof Collection<?> collection) {
			args = collection.toArray();
		} else if (input instanceof Object[] array) {
			args = array;
		} else {
			args = new Object[] { input };
		}
		return format.format(args);
	}

	private static Object formatValue(Format format, Object input) {
		if (input instanceof Collection<?> collection) {
			return formatEach(format, collection);
		} else if (input instanceof Object[] array) {
			return formatEach(format, Arrays.asList(array));
		}
		return format.format(input);
	}

	private static List<String> formatEach(Format format, Collection<?> collection) {
		List<String> result = new ArrayList<>(collection.size());
		for (Object element : collection) {
			result.add(element == null ? null : format.format(element));
		}
		return result;
	}

	/**
	 * Uses the specified format to parse the given text and returns the value read in this way.
	 *
	 * <p>
	 * <b>Date format</b>
	 * </p>
	 *
	 * <pre>dateFormat("dd-MM-yy").parse("04-12-12")</pre>
	 *
	 * <p>
	 * <b>Output:</b> 04.12.2012
	 * </p>
	 *
	 * <p>
	 * Returns a date object. See {@link #dateFormat Date format}
	 * </p>
	 *
	 * <p>
	 * <b>Message format</b>
	 * </p>
	 *
	 * <pre>messageFormat("Good {0}!").parse("Good Morning!")</pre>
	 *
	 * <p>
	 * <b>Output:</b> Message object
	 * </p>
	 *
	 * <p>
	 * See {@link #messageFormat Message format}
	 * </p>
	 *
	 * @param format
	 *        The format to be used (e.g. {@link #numberFormat Number format},
	 *        {@link #dateFormat Date format},
	 *        {@link #messageFormat Message format})
	 * @param string
	 *        The string to be parsed.
	 * @return The parsed string.
	 */
	@Label("Parse")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.STRING_TYPE)
	public static Object parse(@Mandatory Format format, @Mandatory String string) {
		String text = asString(string);
		try {
			return normalizeValue(format.parseObject(text));
		} catch (ParseException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_INVALID_FORMAT__STR_EXPR_MSG.fill(text, CALL, ExceptionUtil.reasonKey(ex)));
		}
	}

	/**
	 * Dynamic values can be embedded in a text. The syntax for this is defined via the <a
	 * href="https://docs.oracle.com/javase/8/docs/api/java/text/MessageFormat.html">Java message
	 * format</a>. If a text contains such placeholders (<code>{0}</code>, <code>{1}</code>,...),
	 * these can be assigned using the function <code>fill(...)</code>.
	 *
	 * <p>
	 * <b>Example with internationalized text</b>
	 * </p>
	 *
	 * <pre>#("Die Antwort lautet {0}."&#64;de, "{0} is the answer."&#64;en).fill(42)</pre>
	 *
	 * <p>
	 * <b>Output German:</b> <code>"Die Antwort lautet 42."</code>
	 * </p>
	 *
	 * <p>
	 * <b>Output English:</b> <code>"42 is the answer."</code>
	 * </p>
	 *
	 * <p>
	 * <b>Example with simple character string</b>
	 * </p>
	 *
	 * <pre>"{0} is the answer.".fill(42)</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"42 is the answer.</code>
	 * </p>
	 *
	 * <p>
	 * If many texts are to be generated with the same pattern, the variant with
	 * {@link #messageFormat message format} is more efficient.
	 * </p>
	 *
	 * @param input
	 *        A text with at least one parameter that can be filled dynamically. Type: String or
	 *        internationalized text.
	 * @param values
	 *        Dynamic values for the placeholders to be replaced. Type: Number/string/object.
	 * @return Text with inserted parameters. Type: String or internationalized text (depending on the type
	 *         of input).
	 */
	@Label("Texts with dynamic values")
	@SideEffectFree
	@Unfiltered
	public static Object fill(@Mandatory Object input, Object... values) {
		if (input instanceof ResKey key) {
			return key.asResKeyN().fill(values);
		}
		if (input instanceof String pattern) {
			return new MessageFormat(pattern, TLContext.getLocale()).format(values);
		}
		return input;
	}

}
