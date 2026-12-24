/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.format.configured;

import java.math.RoundingMode;
import java.text.DateFormat;
import java.text.FieldPosition;
import java.text.Format;
import java.text.NumberFormat;
import java.text.ParseException;
import java.text.ParsePosition;
import java.util.Calendar;
import java.util.Currency;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TimeZone;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.col.MapUtil;
import com.top_logic.basic.format.FormatConfig;
import com.top_logic.basic.format.FormatDefinition;
import com.top_logic.basic.format.NumberFormatDecorator;
import com.top_logic.basic.time.CalendarUtil;

/**
 * Thread-safe access to common formats to be used consistently throughout an application.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class Formatter {

	/**
	 * Default format ID for {@link #formatNumber(Number)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String NUMBER_STYLE = "number";

	/**
	 * Default format ID for {@link #formatDouble(double)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String DOUBLE_STYLE = "double";

	/**
	 * Default format ID for {@link #formatLong(long)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String LONG_STYLE = "long";

	/**
	 * Default format ID for {@link #formatPercent(double)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String PERCENT_STYLE = "percent";

	/**
	 * Default format ID for {@link #formatDate(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String DATE_STYLE = "date";

	/**
	 * Default format ID for {@link #formatTime(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String TIME_STYLE = "time";

	/**
	 * Default format ID for {@link #formatDateTime(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String DATE_TIME_STYLE = "date-time";

	/**
	 * Default format ID for {@link #formatShortDate(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String SHORT_DATE_STYLE = "short-date";

	/**
	 * Default format ID for {@link #formatShortTime(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String SHORT_TIME_STYLE = "short-time";

	/**
	 * Default format ID for {@link #formatShortDateTime(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String SHORT_DATE_TIME_STYLE = "short-date-time";

	/**
	 * Default format ID for {@link #formatMediumDateTime(Date)}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public static final String MEDIUM_DATE_TIME_STYLE = "medium-date-time";

	/**
	 * Default format ID for {@link #getShortDateMediumTimeFormat()}.
	 *
	 * @see #getFormatNonNull(String)
	 */
	public static final String SHORT_DATE_MEDIUM_TIME_STYLE = "short-date-medium-time";

    /** Standard Formatter for number */
	private final NumberFormat _sharedNumberFormat, _wrappedNumberFormat;

	/**
	 * @see #getDoubleFormat()
	 */
	private final NumberFormat _sharedDoubleFormat, _wrappedDoubleFormat;

	/**
	 * @see #getLongFormat()
	 */
	private final NumberFormat _sharedLongFormat, _wrappedLongFormat;

    /** Formatter for percent values. */
	private final NumberFormat _sharedPercentFormat, _wrappedPercentFormat;

    /** Standard Formatter for Dates (without time) */
	private final DateFormat _sharedDateFormat, _wrappedDateFormat;
    
    /** Standard Formatter for Time */
	private final DateFormat _sharedTimeFormat, _wrappedTimeFormat;

    /** Standard Formatter for Date and Time. */
	private final DateFormat _sharedDateTimeFormat, _wrappedDateTimeFormat;

    /** Standard Formatter for short Dates (without time) */
	private final DateFormat _sharedShortDateFormat, _wrappedShortDateFormat;
    
    /** Standard Formatter for short Time */
	private final DateFormat _sharedShortTimeFormat, _wrappedShortTimeFormat;

    /** Standard Formatter for short Date and Time. */
	private final DateFormat _sharedShortDateTimeFormat, _wrappedShortDateTimeFormat;

    /** Standard Formatter for mixed Date and Time. */
	private final DateFormat _sharedMediumDateTimeFormat, _wrappedMediumDateTimeFormat;

	/** Format for a short date with a time of day including the seconds. */
	private final DateFormat _wrappedShortDateMediumTimeFormat;
    

    /** The locale this instance represents. */
	private final Locale _locale;

	private final TimeZone _timeZone;

	private final FormatConfig _formatConfig;

	private final Map<String, Format> _wrappedFormats;

	private final Map<String, Format> _sharedFormats;

    /**
	 * Initialized a concrete {@link Formatter} with its {@link Locale}.
	 * 
	 * Use {@link com.top_logic.basic.format.configured.FormatterService#getFormatter()} instead.
	 * 
	 * @param timeZone
	 *        The {@link TimeZone} of the {@link DateFormat}s encapsulated by this formatter.
	 * @param locale
	 *        The locale of the formats encapsulated by this formatter.
	 * @param formats
	 *        All defined {@link FormatDefinition}s.
	 */
	protected Formatter(FormatConfig config, TimeZone timeZone, Locale locale,
			Map<String, FormatDefinition<?>> formats) {
		_timeZone = timeZone;
		_locale = locale;
		_formatConfig = config;

		_sharedFormats = createSharedFormats(formats);
		_wrappedFormats = createWrapperFormats(formats);

		_sharedNumberFormat = sharedNumberFormatNonNull(NUMBER_STYLE);
		_wrappedNumberFormat = getNumberFormatNonNull(NUMBER_STYLE);

		_sharedDoubleFormat = sharedNumberFormatNonNull(DOUBLE_STYLE);
		_wrappedDoubleFormat = getNumberFormatNonNull(DOUBLE_STYLE);

		_sharedLongFormat = sharedNumberFormatNonNull(LONG_STYLE);
		_wrappedLongFormat = getNumberFormatNonNull(LONG_STYLE);

		_sharedPercentFormat = sharedNumberFormatNonNull(PERCENT_STYLE);
		_wrappedPercentFormat = getNumberFormatNonNull(PERCENT_STYLE);
        
		_sharedDateFormat = sharedDateFormatNonNull(DATE_STYLE);
		_wrappedDateFormat = getDateFormatNonNull(DATE_STYLE);

		_sharedTimeFormat = sharedDateFormatNonNull(TIME_STYLE);
		_wrappedTimeFormat = getDateFormatNonNull(TIME_STYLE);

		_sharedDateTimeFormat = sharedDateFormatNonNull(DATE_TIME_STYLE);
		_wrappedDateTimeFormat = getDateFormatNonNull(DATE_TIME_STYLE);

		_sharedShortDateFormat = sharedDateFormatNonNull(SHORT_DATE_STYLE);
		_wrappedShortDateFormat = getDateFormatNonNull(SHORT_DATE_STYLE);

		_sharedShortTimeFormat = sharedDateFormatNonNull(SHORT_TIME_STYLE);
		_wrappedShortTimeFormat = getDateFormatNonNull(SHORT_TIME_STYLE);

		_sharedShortDateTimeFormat = sharedDateFormatNonNull(SHORT_DATE_TIME_STYLE);
		_wrappedShortDateTimeFormat = getDateFormatNonNull(SHORT_DATE_TIME_STYLE);

		_sharedMediumDateTimeFormat = sharedDateFormatNonNull(MEDIUM_DATE_TIME_STYLE);
		_wrappedMediumDateTimeFormat = getDateFormatNonNull(MEDIUM_DATE_TIME_STYLE);

		_wrappedShortDateMediumTimeFormat = getDateFormatNonNull(SHORT_DATE_MEDIUM_TIME_STYLE);
    }

	private Map<String, Format> createSharedFormats(Map<String, FormatDefinition<?>> formats) {
		HashMap<String, Format> result = MapUtil.newMap(formats.size());
		for (Entry<String, FormatDefinition<?>> definition : formats.entrySet()) {
			Format format = definition.getValue().newFormat(_formatConfig, _timeZone, _locale);
			result.put(definition.getKey(), format);
		}
		return result;
	}

	private Map<String, Format> createWrapperFormats(Map<String, FormatDefinition<?>> formats) {
		final FormatterService service = FormatterService.getInstance();
		HashMap<String, Format> result = MapUtil.newMap(formats.size());
		for (Entry<String, FormatDefinition<?>> definition : formats.entrySet()) {
			final String id = definition.getKey();

			Format format = sharedFormatNonNull(id);

			Format wrapperFormat;
			if (format instanceof DateFormat) {
				NumberFormat numberFormat = (NumberFormat) ((DateFormat) format).getNumberFormat().clone();
				Calendar calendar = CalendarUtil.clone(((DateFormat) format).getCalendar());
				DateFormatProxy dateFormatWrapper =
					new DateFormatProxy(service, id, _timeZone, _locale, numberFormat, calendar);
				wrapperFormat = dateFormatWrapper;
			}
			else if (format instanceof NumberFormat) {
				wrapperFormat = new NumberFormatProxy(service, id, _timeZone, _locale);
			}
			else {
				wrapperFormat = new FormatProxy(service, id, _timeZone, _locale);
			}
			result.put(id, wrapperFormat);
		}
		return result;
	}

	/**
	 * The configured format with the given ID as {@link NumberFormat}.
	 * 
	 * @throws ConfigurationError
	 *         If no format is defined for the given ID, or it is not a {@link NumberFormat}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public NumberFormat getNumberFormatNonNull(String id) {
		return asNumberFormat(id, getFormatNonNull(id));
	}

	private NumberFormat asNumberFormat(String id, Format result) {
		if (!(result instanceof NumberFormat)) {
			return new NumberFormat() {
				@Override
				public Number parse(String source, ParsePosition parsePosition) {
					Object value = result.parseObject(source, parsePosition);
					if (value != null && !(value instanceof Number)) {
						throw new RuntimeException("Format with ID '" + id
							+ "' does not provide a number, but is used as number format, value: " + value);
					}
					return (Number) value;
				}

				@Override
				public StringBuffer format(long number, StringBuffer toAppendTo, FieldPosition pos) {
					return result.format(number, toAppendTo, pos);
				}

				@Override
				public StringBuffer format(double number, StringBuffer toAppendTo, FieldPosition pos) {
					return result.format(number, toAppendTo, pos);
				}
			};
		}
		return (NumberFormat) result;
	}

	/**
	 * The configured format with the given ID as {@link DateFormat}.
	 * 
	 * @throws ConfigurationError
	 *         If no format is defined for the given ID, or it is not a {@link DateFormat}.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public DateFormat getDateFormatNonNull(String id) {
		return asDateFormat(id, getFormatNonNull(id));
	}

	private DateFormat asDateFormat(String id, Format result) {
		if (!(result instanceof DateFormat)) {
			throw new ConfigurationError("Format with ID '" + id + "' is no date format: " + result);
		}
		return (DateFormat) result;
	}

	/**
	 * The configured format with the given ID.
	 * 
	 * @param id
	 *        The format ID as defined in the configuration, see
	 *        {@link FormatterService.Config#getFormats()}. Predefined formats are e.g.
	 *        {@link #NUMBER_STYLE}.
	 * 
	 * @throws ConfigurationError
	 *         If no format is defined for the given ID.
	 * 
	 * @see #getNumberFormatNonNull(String)
	 * @see #getDateFormatNonNull(String)
	 */
	public final Format getFormatNonNull(String id) {
		Format result = getFormat(id);
		if (result == null) {
			throw new ConfigurationError("The format with id '" + id + "' is not defined.");
		}
		return result;
	}

	/**
	 * Return a configured format known under given ID.
	 * 
	 * @param id
	 *        The format ID as defined in the configuration, see
	 *        {@link FormatterService.Config#getFormats()}. Predefined formats are e.g.
	 *        {@link #NUMBER_STYLE}.
	 * 
	 * @return The configured format or <code>null</code> if no format for the given ID exists.
	 * 
	 * @see #getFormatNonNull(String)
	 */
	public final Format getFormat(String id) {
		// Note: Handing out the format must create a new instance to prevent the usage of the
		// returned format from different threads: The same HTMLFormatter is used throughout the
		// calling thread. This thread may create multiple components with formats returned from
		// this method. But rendering theses components may happen in different threads
		// concurrently.
		Format format = _wrappedFormats.get(id);
		if (format == null) {
			return null;
		}
		return format;
	}

	final NumberFormat sharedNumberFormatNonNull(String id) {
		return asNumberFormat(id, sharedFormatNonNull(id));
	}

	final DateFormat sharedDateFormatNonNull(String id) {
		return asDateFormat(id, sharedFormatNonNull(id));
	}

	final Format sharedFormatNonNull(String id) {
		Format result = _sharedFormats.get(id);
		if (result == null) {
			throw new ConfigurationError("The format with id '" + id + "' is not defined.");
		}
		return result;
	}

    @Override
    public String toString() {
		return this.getClass().getSimpleName() + " for " + _locale + " and " + _timeZone;
    }
    
	/**
	 * Parses the given value using the format with the given ID.
	 * 
	 * @param formatId
	 *        The ID of the configured format to use.
	 * @param value
	 *        The string to parse.
	 * @return The parsed value, or <code>null</code>, if the value was <code>null</code> or empty,
	 *         or a {@link ParseException} occurred.
	 */
	public Object parse(String formatId, String value) {
		if (value != null && value.length() > 0) {
			try {
				return sharedFormatNonNull(formatId).parseObject(value);
			} catch (ParseException ignored) {
				// Ignore.
			}
		}
		return null;
	}

	/**
	 * Format the given value by using the format with the given ID.
	 * 
	 * @param formatId
	 *        The ID of the configured format to use.
	 * @param value
	 *        The value to format.
	 * @return The formatted value.
	 */
	public String format(String formatId, Object value) {
		if (value == null) {
			return "";
		}
		return sharedFormatNonNull(formatId).format(value);
	}

    /** 
     * Creates an Number object from the string {@code aNumber}.
     *  
     * @return If {@code aNumber} can not be parse the result will be null. 
     *
     */
    public Number parseNumber(String aNumber) {
        Number theParsedNumber = null;

        if (aNumber != null && aNumber.length() > 0) {
            try {
                theParsedNumber = _sharedNumberFormat.parse(aNumber);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }

        return theParsedNumber;
    }

    /** Format a given number by using the internal numberformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatNumber(Number aNum) {
        if (aNum != null) {
            return _sharedNumberFormat.format(aNum);
        }
        else {
            return "";
        }
    }

    /** Creates an Double object from the string {@code aNumber}. 
     *
     * @return If {@code aNumber} is not a number the result will be null 
     *
     */
    public Double parseDouble(String aNumber) {

        Number n = parseNumber(aNumber);
        if (n != null) {
            if (n instanceof Double) {
                return(Double) n;
            }
            else    
				return Double.valueOf(n.doubleValue());
        }
        return null;
    }
    
	/**
	 * Creates an <code>long</code> value from the given string.
	 * 
	 * @return If {@code text} is not a number <code>0</code> will be returned
	 */
	public long parseLongValue(String text) {
		Number number = this.parseNumber(text);

		return (number != null) ? number.longValue() : 0L;
	}

	/**
	 * Format a given number by using the internal {@link #LONG_STYLE} format.
	 * 
	 * @param aValue
	 *        The value to be formatted.
	 * @return The string representing the given value.
	 */
	public String formatLong(long aValue) {
		return _sharedLongFormat.format(aValue);
	}

    /** Creates an double value from the string {@code aNumber}. 
     *
     * @return If {@code aNumber} is not a number 0.0 will be returned
     *
     */
    public double parseDoubleValue(String aNumber) {
        Number theNumber = this.parseNumber(aNumber);
        
        return (theNumber != null) ? theNumber.doubleValue() : 0.0;
    }

    /** 
     * Format a given number by using the internal numberformat.
     * 
     * @param    aValue    The value to be formatted.
     * @return   The string representing the given value.
     */
    public String formatDouble(double aValue) {
		return _sharedDoubleFormat.format(aValue);
    }

    /**
     * Format a given number as a percentage.
     * 
     * @param    aValue    The value to be formatted.
     * @return   The string representing the given percentage.
     */
    public String formatPercent(double aValue) {
		return _sharedPercentFormat.format(aValue);
    }

    /** Creates an Integer object from the string {@code aNumber}.
     *
     * In case the number actually was something else, all
     * fractional digts will silently be discarded. 
     *
     * @return If {@code aNumber} is not a number the result will be null 
     */
    public Integer parseInteger(String aNumber) {
        Number n = parseNumber(aNumber);
        if (n != null) {
            if (n instanceof Integer) {
                return (Integer) n;
            }
            else    
				return Integer.valueOf(n.intValue());
        }
        return null;
    }

    /** Creates an int value from the string {@code aNumber}. 
     *
     * In case the number actually was something else, all
     * fractional digts will silently be discarded. 
     *
     * @return If {@code aNumber} is not a number 0 will be returned
     *
     */
    public int parseIntValue(String aNumber) {
        Number n = parseNumber(aNumber);
        if (n != null) {
            return n.intValue();
        }
        return 0;
    }
    
    /** Format a given number by using the internal numberformat.
     */
    public String formatInt(int n) {
        return _sharedNumberFormat.format(n);
    }

    /** Creates a date object from the string {@code aDate} with given style. 
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     */
    public Date parseDate(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
          try {
				return _sharedDateFormat.parse(aDate);
          }
          catch (ParseException ignored)  { /* ignored */ }
        }

        return null;
    }

    /** Format a given Date by using the internal dateformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatDate(Date aDate) {
        if (aDate != null) {
			return _sharedDateFormat.format(aDate);
        }
        return "";    
    }
    
    /** Creates a date object from the string {@code aDate} with given style.
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     */
    public Date parseTime(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedTimeFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }
    
        return null;
    }

    /** Format a given Time by using the internal timeformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatTime(Date aDate) {
        if (aDate != null) {
			return _sharedTimeFormat.format(aDate);
        }
        else
            return "";    
    }

    /** Creates a date object from the string {@code aDate} with given style. 
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     *
     */
    public Date parseDateTime(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedDateTimeFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }

        return null;
    }

    /** Format a given Date/Time by using the internal datetimeformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatDateTime(Date aDate) {
        if (aDate != null) {
			return _sharedDateTimeFormat.format(aDate);
        }
        else
            return "";    
    }

    /** Creates a date object from the string {@code aDate} with short style. 
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     */
    public Date parseShortDate(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedShortDateFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }

        return null;
    }

    /** Format a given Date by using the internal short dateformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatShortDate(Date aDate) {
        if (aDate != null) {
			return _sharedShortDateFormat.format(aDate);
        }
        return "";    
    }

    /** Creates a date object from the string {@code aDate} with short style.
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     */
    public Date parseShortTime(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedShortTimeFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }
    
        return null;
    }

    /** Format a given Time by using the short timeformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatShortTime(Date aDate) {
        if (aDate != null) {
			return _sharedShortTimeFormat.format(aDate);
        }
        return "";    
    }

    /** Creates a date object from the string {@code aDate} with short style. 
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     *
     */
    public Date parseShortDateTime(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedShortDateTimeFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }

        return null;
    }

    /** Format a given Date/Time by using the short datetimeformat.
     * 
     * null values will be converted to the empty Strings
     */
    public String formatShortDateTime(Date aDate) {
        if (aDate != null) {
			return _sharedShortDateTimeFormat.format(aDate);
        }
        return "";    
    }

    /**
     * Creates a date object from the string {@code aDate} with mixed style (medium date, short
     * time).
     *
     *  @return If {@code aDate} is in a wrong format it returns null
     *
     */
    public Date parseMixedDateTime(String aDate) {
        
        if (aDate != null && aDate.length() > 0) {
            try {
				return _sharedMediumDateTimeFormat.parse(aDate);
            }
            catch (ParseException ignored)  { /* ignored */ }
        }

        return null;
    }

    /** Format a given Date/Time by using the mixed datetimeformat (medium date, short time).
     * 
     * null values will be converted to the empty Strings
     */
    public String formatMediumDateTime(Date aDate) {
        if (aDate != null) {
			return _sharedMediumDateTimeFormat.format(aDate);
        }
        return "";    
    }

    /**
     * Accessor for the date format.
     */
    public DateFormat getDateFormat() {
		return _wrappedDateFormat;
    }

    /**
	 * Format defined by {@link NumberFormat#getNumberInstance(Locale)}.
	 * 
	 * <p>
	 * Note: The class of the objects returned by this format are polymorphic (at least either
	 * {@link Long} or {@link Double}). Use {@link #getDoubleFormat()} to be sure to get
	 * {@link Double} instances.
	 * </p>
	 * 
	 * @see #getDoubleFormat()
	 * @see #getLongFormat()
	 */
    public NumberFormat getNumberFormat() {
		return _wrappedNumberFormat;
    }
    
    /**
	 * Format defined by {@link NumberFormat#getIntegerInstance(Locale)}.
	 * 
	 * <p>
	 * Note: The resulting format parses in a normalizing way (returning always <code>long</code>
	 * instances).
	 * </p>
	 * 
	 * @see #getDoubleFormat()
	 * @see #getNumberFormat()
	 */
	public NumberFormat getLongFormat() {
		return _wrappedLongFormat;
	}

	/**
	 * Accessor for the short date format.
	 */
    public DateFormat getShortDateFormat() {
		return _wrappedShortDateFormat;
    }

	/**
	 * Medium size date-time format.
	 */
	public DateFormat getMediumDateTimeFormat() {
		return _wrappedMediumDateTimeFormat;
	}

	/**
	 * Format for a short date with a time of day including the seconds.
	 */
	public DateFormat getShortDateMediumTimeFormat() {
		return _wrappedShortDateMediumTimeFormat;
	}

    /**
     * Accessor for the short date time format.
     */
    public DateFormat getShortDateTimeFormat() {
		return _wrappedShortDateTimeFormat;
    }

    /**
     * Accessor for the short time format.
     */
    public DateFormat getShortTimeFormat() {
		return _wrappedShortTimeFormat;
    }

    /**
     * Accessor for the time format.
     */
    public DateFormat getTimeFormat() {
		return _wrappedTimeFormat;
    }

    /**
     * Accessor for the date time format.
     */
    public DateFormat getDateTimeFormat() {
		return _wrappedDateTimeFormat;
    }
    
	/**
	 * Normalizing {@link Format} using two decimal digits and guaranteeing that a {@link Double}
	 * value is returned as result no matter how many fractional digits were entered.
	 * 
	 * @see #getLongFormat()
	 * @see #getNumberFormat()
	 */
	public NumberFormat getDoubleFormat() {
		return _wrappedDoubleFormat;
	}

	/**
	 * Format for percentage values.
	 */
	public NumberFormat getPercentFormat() {
		return _wrappedPercentFormat;
	}

	/**
	 * What a proxy of a configured format stands for: two proxies are the same if they write the same
	 * configured format for the same language and time zone.
	 *
	 * @implNote The equality of the {@link Format} classes compares the settings of a format, which a
	 *           proxy holds none of: proxies writing different texts would count as equal.
	 */
	private record ProxyKey(FormatterService service, String id, TimeZone timeZone, Locale locale) {

		/** The formats of the current thread. */
		Formatter threadInstance() {
			return service.getThreadInstance(timeZone, locale);
		}
	}

	private static final class FormatProxy extends Format {
		private final ProxyKey _key;

		public FormatProxy(FormatterService service, String id, TimeZone timeZone, Locale locale) {
			_key = new ProxyKey(service, id, timeZone, locale);
		}

		@Override
		public StringBuffer format(Object obj, StringBuffer toAppendTo, FieldPosition pos) {
			return threadFormat().format(obj, toAppendTo, pos);
		}

		@Override
		public Object parseObject(String source, ParsePosition pos) {
			return threadFormat().parseObject(source, pos);
		}

		@Override
		public Object clone() {
			return threadFormat().clone();
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof FormatProxy other && _key.equals(other._key);
		}

		@Override
		public int hashCode() {
			return _key.hashCode();
		}

		private Format threadFormat() {
			return _key.threadInstance().sharedFormatNonNull(_key.id());
		}
	}

	private static final class NumberFormatProxy extends NumberFormatDecorator {

		private final ProxyKey _key;

		public NumberFormatProxy(FormatterService service, String id, TimeZone timeZone, Locale locale) {
			_key = new ProxyKey(service, id, timeZone, locale);
		}

		@Override
		public StringBuffer format(double number, StringBuffer toAppendTo, FieldPosition pos) {
			return threadFormat().format(number, toAppendTo, pos);
		}

		@Override
		public StringBuffer format(long number, StringBuffer toAppendTo, FieldPosition pos) {
			return threadFormat().format(number, toAppendTo, pos);
		}

		@Override
		public Number parse(String source, ParsePosition parsePosition) {
			return threadFormat().parse(source, parsePosition);
		}

		@Override
		public Object clone() {
			return threadFormat().clone();
		}

		@Override
		public void setCurrency(Currency currency) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setGroupingUsed(boolean newValue) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setMaximumFractionDigits(int newValue) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setMaximumIntegerDigits(int newValue) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setMinimumFractionDigits(int newValue) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setMinimumIntegerDigits(int newValue) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setParseIntegerOnly(boolean value) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setRoundingMode(RoundingMode roundingMode) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		protected NumberFormat impl() {
			return threadFormat();
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof NumberFormatProxy other && _key.equals(other._key);
		}

		@Override
		public int hashCode() {
			return _key.hashCode();
		}

		private NumberFormat threadFormat() {
			return _key.threadInstance().sharedNumberFormatNonNull(_key.id());
		}
	}

	private static final class DateFormatProxy extends DateFormat {
		private final ProxyKey _key;

		public DateFormatProxy(FormatterService service, String id, TimeZone timeZone, Locale locale,
				NumberFormat numberFormat, Calendar calendar) {
			super();
			// Make sure that the underlying DateFormat is fully initialized. Otherwise toString()
			// would fail with a NPE.
			this.numberFormat = numberFormat;
			this.calendar = calendar;
			
			_key = new ProxyKey(service, id, timeZone, locale);
		}

		@Override
		public StringBuffer format(Date date, StringBuffer toAppendTo, FieldPosition fieldPosition) {
			return threadFormat().format(date, toAppendTo, fieldPosition);
		}

		@Override
		public Date parse(String source, ParsePosition pos) {
			return threadFormat().parse(source, pos);
		}

		@Override
		public Object clone() {
			return threadFormat().clone();
		}

		@Override
		public void setTimeZone(TimeZone zone) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setCalendar(Calendar newCalendar) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setLenient(boolean lenient) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public void setNumberFormat(NumberFormat newNumberFormat) {
			throw new UnsupportedOperationException("Cannot modify default format!");
		}

		@Override
		public TimeZone getTimeZone() {
			return threadFormat().getTimeZone();
		}

		@Override
		public Calendar getCalendar() {
			return threadFormat().getCalendar();
		}

		@Override
		public boolean isLenient() {
			return threadFormat().isLenient();
		}

		@Override
		public NumberFormat getNumberFormat() {
			return threadFormat().getNumberFormat();
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof DateFormatProxy other && _key.equals(other._key);
		}

		@Override
		public int hashCode() {
			return _key.hashCode();
		}

		private DateFormat threadFormat() {
			return _key.threadInstance().sharedDateFormatNonNull(_key.id());
		}
	}

}
