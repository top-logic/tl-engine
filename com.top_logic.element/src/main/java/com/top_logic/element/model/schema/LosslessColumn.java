/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;

import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.model.migration.model.refactor.ValuesToColumnsMove;

/**
 * {@link ValuesToColumnsMove.Target} that only accepts values, which the column stores without loss.
 */
public class LosslessColumn implements ValuesToColumnsMove.Target {

	private final DBAttribute[] _column;

	/**
	 * Creates a {@link LosslessColumn}.
	 *
	 * @param column
	 *        The column to write to.
	 */
	public LosslessColumn(DBAttribute column) {
		_column = new DBAttribute[] { column };
	}

	@Override
	public DBAttribute[] getColumns() {
		return _column;
	}

	@Override
	public Object[] getColumnValues(Object value) throws SQLException {
		String problem = getProblem(value);
		if (problem != null) {
			throw new SQLException("Column '" + _column[0].getDBName() + "' cannot store a value: " + problem + ".");
		}
		return new Object[] { convert(value) };
	}

	/**
	 * The length of the given text, if it is longer than the column.
	 *
	 * @return <code>0</code>, if the value is no text or fits into the column.
	 */
	int getExcessLength(Object value) {
		return isText() && value instanceof String text && text.length() > _column[0].getSQLSize() ? text.length() : 0;
	}

	private boolean isText() {
		return switch (_column[0].getSQLType()) {
			case STRING, CHAR -> true;
			default -> false;
		};
	}

	/**
	 * Description, why the column cannot store the given value.
	 *
	 * @return <code>null</code>, if there is no problem.
	 */
	String getProblem(Object value) {
		int excess = getExcessLength(value);
		if (excess > 0) {
			return "a text with " + excess + " characters is longer than the size " + _column[0].getSQLSize();
		}
		if (value != null && convert(value) == null) {
			return "a value of the kind " + value.getClass().getSimpleName() + " cannot be stored as "
				+ _column[0].getSQLType().getExternalName() + " without loss";
		}
		return null;
	}

	/**
	 * The representation of the value in the type of the column.
	 *
	 * @return <code>null</code>, if there is none.
	 */
	private Object convert(Object value) {
		if (value == null) {
			return null;
		}
		return switch (_column[0].getSQLType()) {
			case STRING, CLOB -> value instanceof String ? value : null;
			case CHAR -> value instanceof String text && text.length() == 1 ? Character.valueOf(text.charAt(0))
				: value instanceof Character ? value : null;
			case BOOLEAN -> value instanceof Boolean ? value : null;
			case BYTE -> integer(value, Byte.MIN_VALUE, Byte.MAX_VALUE) ? Byte.valueOf(((Number) value).byteValue())
				: null;
			case SHORT -> integer(value, Short.MIN_VALUE, Short.MAX_VALUE)
				? Short.valueOf(((Number) value).shortValue()) : null;
			case INT -> integer(value, Integer.MIN_VALUE, Integer.MAX_VALUE)
				? Integer.valueOf(((Number) value).intValue()) : null;
			case LONG -> integer(value, Long.MIN_VALUE, Long.MAX_VALUE) ? Long.valueOf(((Number) value).longValue())
				: null;
			case FLOAT -> value instanceof Number number && same(number, number.floatValue())
				? Float.valueOf(number.floatValue()) : null;
			case DOUBLE -> value instanceof Number number && same(number, number.doubleValue())
				? Double.valueOf(number.doubleValue()) : null;
			case DECIMAL -> value instanceof Number number && fitsDecimal(number) ? number : null;
			case DATETIME -> value instanceof Date ? value : null;
			case DATE -> value instanceof Date date && local(date).toLocalTime().equals(LocalTime.MIDNIGHT) ? value
				: null;
			case TIME -> value instanceof Date date && local(date).toLocalDate().equals(LocalDate.EPOCH) ? value
				: null;
			default -> null;
		};
	}

	private static boolean integer(Object value, long min, long max) {
		if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
			long number = ((Number) value).longValue();
			return min <= number && number <= max;
		}
		return false;
	}

	/**
	 * Whether the given floating point number is exactly the given stored number.
	 */
	private static boolean same(Number number, double converted) {
		double value = number.doubleValue();
		if (Double.isNaN(value) || Double.isInfinite(value)) {
			return Double.compare(value, converted) == 0;
		}
		return !Double.isInfinite(converted)
			&& new BigDecimal(converted).compareTo(new BigDecimal(number.toString())) == 0
			|| Double.compare(value, converted) == 0 && !(number instanceof Long);
	}

	private boolean fitsDecimal(Number number) {
		double value = number.doubleValue();
		if (Double.isNaN(value) || Double.isInfinite(value)) {
			return false;
		}
		BigDecimal decimal = new BigDecimal(number.toString()).stripTrailingZeros();
		int scale = Math.max(0, decimal.scale());
		int precision = _column[0].getSQLPrecision();
		return scale <= precision && decimal.precision() - decimal.scale() <= _column[0].getSQLSize() - precision;
	}

	private static LocalDateTime local(Date value) {
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(value.getTime()), ZoneId.systemDefault());
	}

}
