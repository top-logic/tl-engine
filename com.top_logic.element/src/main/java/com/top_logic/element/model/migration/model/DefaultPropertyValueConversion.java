/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model;

import java.math.BigDecimal;
import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.XmlDateTimeFormat;
import com.top_logic.basic.sql.DBType;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.instance.exporter.Resolvers;

/**
 * {@link PropertyValueConversion} between text, number, date, and boolean.
 *
 * <p>
 * A value is only converted, if the result represents the same value:
 * </p>
 *
 * <ul>
 * <li>A number in a text has a decimal point and no thousands separator. A number with a fraction is
 * no integer. The precision of a floating point number may change.</li>
 * <li>A date in a text has the format <code>2026-01-15T14:30:00.000Z</code>, a day the format
 * <code>2026-01-15</code>, and a time the format <code>14:30:00</code>. The number of a date are the
 * milliseconds since 1970-01-01 UTC.</li>
 * <li>A boolean in a text is <code>true</code> or <code>false</code>, as number <code>1</code> or
 * <code>0</code>.</li>
 * <li>A value with another application type is converted to and from text, if the type has a
 * configuration format.</li>
 * <li>An empty text is no value of another data type.</li>
 * </ul>
 */
public class DefaultPropertyValueConversion implements PropertyValueConversion {

	@Override
	public Object convert(TLPrimitive sourceType, TLPrimitive targetType, Object value) {
		Class<?> resultType = targetType.getStorageMapping().getApplicationType();
		if (resultType == String.class) {
			return toText(sourceType, value);
		}
		Object source = value;
		if (source instanceof String text) {
			source = text.strip();
			if (text.isBlank()) {
				return null;
			}
		}
		if (resultType == Boolean.class || resultType == boolean.class) {
			return toBoolean(source);
		}
		if (resultType == Date.class) {
			return toDate(targetType.getDBType(), source);
		}
		if (Number.class.isAssignableFrom(resultType)) {
			return toNumber(targetType.getDBType(), resultType, source);
		}
		return parse(targetType, toText(sourceType, value));
	}

	private static String toText(TLPrimitive type, Object value) {
		if (value instanceof String || value instanceof Number || value instanceof Boolean) {
			return value.toString();
		}
		if (value instanceof Date date) {
			return switch (type.getDBType()) {
				case DATE -> local(date).toLocalDate().toString();
				case TIME -> DateTimeFormatter.ISO_LOCAL_TIME.format(local(date));
				default -> XmlDateTimeFormat.INSTANCE.format(date);
			};
		}
		ConfigurationValueProvider<Object> format = format(type);
		if (!format.isLegalValue(value)) {
			throw notConvertible("the value has no text format");
		}
		return format.getSpecification(value);
	}

	private static Object parse(TLPrimitive type, String text) {
		try {
			return format(type).getValue(type.getName(), text);
		} catch (ConfigurationException ex) {
			throw new IllegalArgumentException(ex.getMessage(), ex);
		}
	}

	@SuppressWarnings("unchecked")
	private static ConfigurationValueProvider<Object> format(TLPrimitive type) {
		ConfigurationValueProvider<?> format;
		try {
			format = Resolvers.format(type);
		} catch (ConfigurationException ex) {
			throw new IllegalArgumentException(ex.getMessage(), ex);
		}
		if (format == null) {
			throw notConvertible("the data type '" + type.getName() + "' has no text format");
		}
		return (ConfigurationValueProvider<Object>) format;
	}

	private static Boolean toBoolean(Object value) {
		if (value instanceof Boolean result) {
			return result;
		}
		if (value instanceof String text) {
			if (Boolean.TRUE.toString().equalsIgnoreCase(text)) {
				return Boolean.TRUE;
			}
			if (Boolean.FALSE.toString().equalsIgnoreCase(text)) {
				return Boolean.FALSE;
			}
		}
		if (value instanceof Number number) {
			if (number.doubleValue() == 1) {
				return Boolean.TRUE;
			}
			if (number.doubleValue() == 0) {
				return Boolean.FALSE;
			}
		}
		throw notConvertible("no boolean");
	}

	private static Date toDate(DBType dbType, Object value) {
		Date result;
		if (value instanceof Date date) {
			result = date;
		} else if (value instanceof Number number) {
			result = new Date(((Long) toNumber(DBType.LONG, Long.class, number)).longValue());
		} else if (value instanceof String text) {
			result = parseDate(dbType, text);
		} else {
			throw notConvertible("no date");
		}
		if (dbType == DBType.DATE && !local(result).toLocalTime().equals(LocalTime.MIDNIGHT)) {
			throw notConvertible("a day has no time");
		}
		if (dbType == DBType.TIME && !local(result).toLocalDate().equals(LocalDate.EPOCH)) {
			throw notConvertible("a time has no day");
		}
		return result;
	}

	private static Date parseDate(DBType dbType, String text) {
		try {
			if (dbType == DBType.TIME) {
				return date(LocalTime.parse(text).atDate(LocalDate.EPOCH));
			}
			return date(LocalDate.parse(text).atStartOfDay());
		} catch (DateTimeParseException ex) {
			try {
				return (Date) XmlDateTimeFormat.INSTANCE.parseObject(text);
			} catch (ParseException inner) {
				throw new IllegalArgumentException("no date", inner);
			}
		}
	}

	private static Date date(LocalDateTime value) {
		return Date.from(value.atZone(ZoneId.systemDefault()).toInstant());
	}

	private static LocalDateTime local(Date value) {
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(value.getTime()), ZoneId.systemDefault());
	}

	private static Object toNumber(DBType dbType, Class<?> resultType, Object value) {
		if (value instanceof Double || value instanceof Float) {
			double number = ((Number) value).doubleValue();
			if (Double.isNaN(number) || Double.isInfinite(number)) {
				if (resultType == Double.class) {
					return Double.valueOf(number);
				}
				if (resultType == Float.class) {
					return Float.valueOf((float) number);
				}
			}
		}
		BigDecimal number = toDecimal(value);
		try {
			switch (dbType) {
				case BYTE -> number.byteValueExact();
				case SHORT -> number.shortValueExact();
				case INT -> number.intValueExact();
				case LONG -> number.longValueExact();
				default -> {
					// No integer.
				}
			}
			if (resultType == Byte.class) {
				return Byte.valueOf(number.byteValueExact());
			}
			if (resultType == Short.class) {
				return Short.valueOf(number.shortValueExact());
			}
			if (resultType == Integer.class) {
				return Integer.valueOf(number.intValueExact());
			}
			if (resultType == Long.class) {
				return Long.valueOf(number.longValueExact());
			}
		} catch (ArithmeticException ex) {
			throw new IllegalArgumentException("no integer in the range of the data type", ex);
		}
		if (resultType == Float.class) {
			return checkFloating(value, number, Float.valueOf(number.floatValue()));
		}
		if (resultType == Double.class || resultType == Number.class) {
			return checkFloating(value, number, Double.valueOf(number.doubleValue()));
		}
		if (resultType == BigDecimal.class) {
			return number;
		}
		throw notConvertible("the kind of number '" + resultType.getName() + "' is not supported");
	}

	private static BigDecimal toDecimal(Object value) {
		if (value instanceof Boolean flag) {
			return flag.booleanValue() ? BigDecimal.ONE : BigDecimal.ZERO;
		}
		if (value instanceof Date date) {
			return BigDecimal.valueOf(date.getTime());
		}
		if (value instanceof Number || value instanceof String) {
			try {
				return new BigDecimal(value.toString());
			} catch (NumberFormatException ex) {
				throw new IllegalArgumentException("no number", ex);
			}
		}
		throw notConvertible("no number");
	}

	/**
	 * Checks that a floating point number is in the range of the data type, and that an integer is
	 * not changed.
	 */
	private static Number checkFloating(Object value, BigDecimal number, Number result) {
		double converted = result.doubleValue();
		if (Double.isInfinite(converted)) {
			throw notConvertible("the number is out of the range of the data type");
		}
		boolean integer = !(value instanceof Double || value instanceof Float || value instanceof BigDecimal)
			&& number.stripTrailingZeros().scale() <= 0;
		if (integer && new BigDecimal(converted).compareTo(number) != 0) {
			throw notConvertible("the data type cannot represent the integer exactly");
		}
		return result;
	}

	private static IllegalArgumentException notConvertible(String reason) {
		return new IllegalArgumentException(reason);
	}

}
