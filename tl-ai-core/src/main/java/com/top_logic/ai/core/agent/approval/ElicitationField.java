/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.top_logic.basic.util.ResKey;

/**
 * One field of the {@link ElicitationForm form} with which an MCP server asks a person.
 *
 * <p>
 * All texts come from the server: whoever shows them treats them as untrusted plain text.
 * </p>
 *
 * @param name
 *        The key of the value in the answer.
 * @param title
 *        What the person calls the field, the name if the server gives no title.
 * @param description
 *        An explanation of the field, <code>null</code> for none.
 * @param kind
 *        What the person enters.
 * @param required
 *        Whether the answer must have a value.
 * @param format
 *        For {@link Kind#TEXT}: one of {@link #FORMAT_EMAIL}, {@link #FORMAT_URI},
 *        {@link #FORMAT_DATE} and {@link #FORMAT_DATE_TIME}, <code>null</code> for any text.
 * @param pattern
 *        For {@link Kind#TEXT}: the regular expression that the text must contain, <code>null</code>
 *        for none.
 * @param min
 *        The lowest number, the smallest length of a text, or the smallest number of chosen options;
 *        <code>null</code> for none.
 * @param max
 *        The highest number, the greatest length of a text, or the greatest number of chosen
 *        options; <code>null</code> for none.
 * @param options
 *        For {@link Kind#CHOICE} and {@link Kind#CHOICES}: what the person can choose.
 * @param defaultValue
 *        The value the field starts with, as it goes into the answer; <code>null</code> for none.
 */
public record ElicitationField(String name, String title, String description, Kind kind, boolean required,
		String format, String pattern, BigDecimal min, BigDecimal max, List<Option> options, Object defaultValue) {

	/**
	 * What a person enters into a field.
	 */
	public enum Kind {

		/** A text, also a date and an address. */
		TEXT,

		/** A number. */
		NUMBER,

		/** A whole number. */
		INTEGER,

		/** Yes or no. */
		BOOLEAN,

		/** One of the options. */
		CHOICE,

		/** Any number of the options. */
		CHOICES;

	}

	/**
	 * What a person can choose.
	 *
	 * @param value
	 *        What goes into the answer.
	 * @param label
	 *        What the person sees.
	 */
	public record Option(String value, String label) {
		// Pure data.
	}

	/** The {@link #format()} of an e-mail address. */
	public static final String FORMAT_EMAIL = "email";

	/** The {@link #format()} of a web address. */
	public static final String FORMAT_URI = "uri";

	/** The {@link #format()} of a date, e.g. <code>2026-07-28</code>. */
	public static final String FORMAT_DATE = "date";

	/** The {@link #format()} of a date with a time and an offset (RFC 3339). */
	public static final String FORMAT_DATE_TIME = "date-time";

	private static final Set<String> FORMATS = Set.of(FORMAT_EMAIL, FORMAT_URI, FORMAT_DATE, FORMAT_DATE_TIME);

	private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+");

	/** The longest number text that is read, so that no exponent makes a number of endless digits. */
	private static final int MAX_NUMBER_LENGTH = 100;

	/** The greatest exponent of a number that is read. */
	private static final int MAX_NUMBER_SCALE = 1000;

	/** The most options of a field. */
	private static final int MAX_OPTIONS = 1000;

	/** How many characters the check of a {@link #pattern()} reads at most, also repeatedly. */
	private static final int MAX_PATTERN_STEPS = 1_000_000;

	private static final String TYPE = "type";

	private static final String ENUM = "enum";

	private static final String ONE_OF = "oneOf";

	private static final String ANY_OF = "anyOf";

	/**
	 * Reads a property of the schema with which the server describes its form.
	 *
	 * @throws IllegalArgumentException
	 *         If the property is none that a form of the protocol may have.
	 */
	static ElicitationField parse(String name, Map<?, ?> schema, boolean required) {
		String title = text(schema.get("title"));
		String description = text(schema.get("description"));
		String type = text(schema.get(TYPE));
		Kind kind;
		String format = null;
		String pattern = null;
		BigDecimal min = null;
		BigDecimal max = null;
		List<Option> options = List.of();
		if (schema.get(ENUM) != null || schema.get(ONE_OF) != null) {
			if (type != null && !"string".equals(type)) {
				throw new IllegalArgumentException("A choice between values other than texts.");
			}
			kind = Kind.CHOICE;
			options = options(schema, ONE_OF);
		} else if ("array".equals(type)) {
			kind = Kind.CHOICES;
			if (!(schema.get("items") instanceof Map<?, ?> items)) {
				throw new IllegalArgumentException("A list without options.");
			}
			options = options(items, ANY_OF);
			min = limit(schema.get("minItems"));
			max = limit(schema.get("maxItems"));
		} else if ("string".equals(type)) {
			kind = Kind.TEXT;
			String declared = text(schema.get("format"));
			format = declared != null && FORMATS.contains(declared) ? declared : null;
			pattern = text(schema.get("pattern"));
			min = limit(schema.get("minLength"));
			max = limit(schema.get("maxLength"));
		} else if ("number".equals(type) || "integer".equals(type)) {
			kind = "number".equals(type) ? Kind.NUMBER : Kind.INTEGER;
			min = limit(schema.get("minimum"));
			max = limit(schema.get("maximum"));
		} else if ("boolean".equals(type)) {
			kind = Kind.BOOLEAN;
		} else {
			throw new IllegalArgumentException("A field of an unknown type.");
		}
		ElicitationField field = new ElicitationField(name, title == null ? name : title, description, kind, required,
			format, pattern, min, max, options, null);
		Object defaultValue = schema.get("default");
		if (defaultValue == null) {
			return field;
		}
		Map<String, Object> value = new LinkedHashMap<>();
		if (field.read(defaultValue, value) != null) {
			// A default that is no answer is no default.
			return field;
		}
		return new ElicitationField(name, field.title(), description, kind, required, format, pattern, min, max,
			options, value.get(name));
	}

	private static List<Option> options(Map<?, ?> schema, String titled) {
		List<Option> result = new ArrayList<>();
		if (schema.get(titled) instanceof List<?> entries) {
			for (Object entry : entries) {
				if (!(entry instanceof Map<?, ?> option) || !(option.get("const") instanceof String value)) {
					throw new IllegalArgumentException("An option without a text as value.");
				}
				String label = text(option.get("title"));
				result.add(new Option(value, label == null ? value : label));
			}
		} else if (schema.get(ENUM) instanceof List<?> values) {
			List<?> names = schema.get("enumNames") instanceof List<?> list && list.size() == values.size() ? list : values;
			for (int n = 0; n < values.size(); n++) {
				if (!(values.get(n) instanceof String value)) {
					throw new IllegalArgumentException("An option without a text as value.");
				}
				String label = text(names.get(n));
				result.add(new Option(value, label == null ? value : label));
			}
		}
		if (result.isEmpty() || result.size() > MAX_OPTIONS) {
			throw new IllegalArgumentException("A choice with " + result.size() + " options.");
		}
		return List.copyOf(result);
	}

	private static String text(Object value) {
		return value instanceof String text && !text.isBlank() ? text : null;
	}

	private static BigDecimal limit(Object value) {
		return value instanceof Number ? number(value) : null;
	}

	/**
	 * The given value as number, <code>null</code> if it is none.
	 */
	private static BigDecimal number(Object value) {
		if (!(value instanceof Number) && !(value instanceof String)) {
			return null;
		}
		String text = value.toString().trim();
		if (text.length() > MAX_NUMBER_LENGTH) {
			return null;
		}
		try {
			BigDecimal result = new BigDecimal(text);
			return Math.abs((long) result.scale()) > MAX_NUMBER_SCALE ? null : result;
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	/**
	 * Checks the value the person entered, and adds it to the answer.
	 *
	 * @param value
	 *        The value from the browser; a number may come as text. <code>null</code> and an empty
	 *        text for no value.
	 * @param answer
	 *        Gets the value in the type the server expects, nothing for no value.
	 * @return What is wrong with the value, <code>null</code> if nothing is.
	 */
	ResKey read(Object value, Map<String, Object> answer) {
		if (value == null || value instanceof String text && text.isEmpty() && !isEmptyOption()) {
			return required ? I18NConstants.ELICITATION_VALUE_MISSING : null;
		}
		switch (kind) {
			case TEXT:
				if (!(value instanceof String text)) {
					return I18NConstants.ELICITATION_VALUE_INVALID;
				}
				return store(answer, value, textProblem(text));
			case NUMBER:
			case INTEGER: {
				BigDecimal number = number(value);
				if (number == null) {
					return I18NConstants.ELICITATION_NO_NUMBER;
				}
				ResKey problem = rangeProblem(number);
				if (kind == Kind.NUMBER) {
					return store(answer, number, problem);
				}
				BigInteger integer;
				try {
					integer = number.toBigIntegerExact();
				} catch (ArithmeticException ex) {
					return I18NConstants.ELICITATION_NO_INTEGER;
				}
				return store(answer, integer, problem);
			}
			case BOOLEAN:
				return store(answer, value,
					value instanceof Boolean ? null : I18NConstants.ELICITATION_VALUE_INVALID);
			case CHOICE:
				return store(answer, value, isOption(value) ? null : I18NConstants.ELICITATION_VALUE_INVALID);
			case CHOICES: {
				if (!(value instanceof List<?> list) || !list.stream().allMatch(this::isOption)) {
					return I18NConstants.ELICITATION_VALUE_INVALID;
				}
				Set<Object> chosen = new LinkedHashSet<>(list);
				if (chosen.isEmpty() && !required && min != null && min.signum() > 0) {
					return null;
				}
				BigDecimal count = BigDecimal.valueOf(chosen.size());
				ResKey problem = min != null && count.compareTo(min) < 0
					? I18NConstants.ELICITATION_TOO_FEW__MIN.fill(plain(min))
					: max != null && count.compareTo(max) > 0
						? I18NConstants.ELICITATION_TOO_MANY__MAX.fill(plain(max))
						: null;
				return store(answer, List.copyOf(chosen), problem);
			}
		}
		throw new IllegalStateException("Unknown kind of field: " + kind);
	}

	private ResKey store(Map<String, Object> answer, Object value, ResKey problem) {
		if (problem == null) {
			answer.put(name, value);
		}
		return problem;
	}

	private boolean isEmptyOption() {
		return kind == Kind.CHOICE && isOption("");
	}

	private boolean isOption(Object value) {
		return options.stream().anyMatch(option -> option.value().equals(value));
	}

	private ResKey rangeProblem(BigDecimal number) {
		if (min != null && number.compareTo(min) < 0) {
			return I18NConstants.ELICITATION_TOO_SMALL__MIN.fill(plain(min));
		}
		if (max != null && number.compareTo(max) > 0) {
			return I18NConstants.ELICITATION_TOO_LARGE__MAX.fill(plain(max));
		}
		return null;
	}

	private ResKey textProblem(String text) {
		BigDecimal length = BigDecimal.valueOf(text.codePointCount(0, text.length()));
		if (min != null && length.compareTo(min) < 0) {
			return I18NConstants.ELICITATION_TOO_SHORT__MIN.fill(plain(min));
		}
		if (max != null && length.compareTo(max) > 0) {
			return I18NConstants.ELICITATION_TOO_LONG__MAX.fill(plain(max));
		}
		if (format != null) {
			ResKey problem = formatProblem(text);
			if (problem != null) {
				return problem;
			}
		}
		return pattern == null || matches(pattern, text) ? null : I18NConstants.ELICITATION_PATTERN_MISMATCH;
	}

	private ResKey formatProblem(String text) {
		switch (format) {
			case FORMAT_EMAIL:
				return EMAIL.matcher(text).matches() ? null : I18NConstants.ELICITATION_NO_EMAIL;
			case FORMAT_URI:
				try {
					return new URI(text).isAbsolute() ? null : I18NConstants.ELICITATION_NO_ADDRESS;
				} catch (URISyntaxException ex) {
					return I18NConstants.ELICITATION_NO_ADDRESS;
				}
			case FORMAT_DATE:
				try {
					LocalDate.parse(text);
					return null;
				} catch (DateTimeException ex) {
					return I18NConstants.ELICITATION_NO_DATE;
				}
			case FORMAT_DATE_TIME:
				try {
					OffsetDateTime.parse(text);
					return null;
				} catch (DateTimeException ex) {
					return I18NConstants.ELICITATION_NO_DATE;
				}
			default:
				return null;
		}
	}

	private static String plain(BigDecimal number) {
		return number.stripTrailingZeros().toPlainString();
	}

	/**
	 * Whether the text contains a match of the pattern of the server.
	 *
	 * <p>
	 * The effort is limited, because the server could send a pattern that takes forever. A pattern
	 * that cannot be evaluated accepts every text: the server checks the answer as well.
	 * </p>
	 */
	private static boolean matches(String pattern, String text) {
		try {
			return Pattern.compile(pattern).matcher(new LimitedText(text)).find();
		} catch (PatternSyntaxException | LimitExceeded | StackOverflowError ex) {
			return true;
		}
	}

	/** Ends the evaluation of a pattern that takes too long. */
	private static final class LimitExceeded extends RuntimeException {

		LimitExceeded() {
			super(null, null, false, false);
		}
	}

	/** A text whose characters can be read only a limited number of times. */
	private static final class LimitedText implements CharSequence {

		private final String _text;

		private int _steps;

		LimitedText(String text) {
			_text = text;
		}

		@Override
		public char charAt(int index) {
			if (++_steps > MAX_PATTERN_STEPS) {
				throw new LimitExceeded();
			}
			return _text.charAt(index);
		}

		@Override
		public int length() {
			return _text.length();
		}

		@Override
		public CharSequence subSequence(int start, int end) {
			return _text.subSequence(start, end);
		}

		@Override
		public String toString() {
			return _text;
		}
	}

}
