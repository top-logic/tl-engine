/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

import com.top_logic.basic.format.DateFormats;
import com.top_logic.basic.format.configured.Formatter;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.UtcOffsets;
import com.top_logic.layout.react.state.DatePickerState;
import com.top_logic.layout.react.state.DatePickerState.HourCycle;
import com.top_logic.layout.react.state.DatePickerState.Precision;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.mig.html.HTMLFormatter;

/**
 * A {@link ReactFormFieldControl} for fields holding a point in time: a date, a time of day, or
 * both.
 *
 * <p>
 * The value is exchanged with the client in two forms. The {@link FieldState#VALUE__PROP value} is a
 * locale-independent ISO string, the form a value chosen in a calendar is sent in. The
 * {@link DatePickerState#DISPLAY_VALUE__PROP display value} is the text the user reads and types,
 * written by the display format - the attribute's annotated format, or the user's default format for
 * the kind of value (via {@link HTMLFormatter}). Both forms speak of the same moment: they are
 * written and read in the same time zone, see {@link Kind#inTimeZone(DateFormat)}, so the value the
 * client chooses from is the one the text shows, and a chosen value is the one its text denotes.
 * </p>
 *
 * <p>
 * An input of the client is read in the first of these forms that reads it entirely: the ISO form,
 * the display format of the field, the {@link Kind#inputFormats() formats} a person is used to type
 * such a value in. It is read as {@link DateFormats#parse(DateFormat, String)} describes, so a year
 * may be typed with two digits. An input that is no value stays in the field with its error.
 * </p>
 *
 * <p>
 * The display format may leave out parts of the value. A larger part, e.g. the year of a day shown as
 * {@code 01.06.}, is the one of the current value, or of today in an empty field. A smaller part, e.g.
 * the seconds of a time shown in minutes, is the first possible, unless the input does not change what
 * the field shows: then the value is kept as it is.
 * </p>
 *
 * <p>
 * The display format also decides the {@link DatePickerState#PRECISION__PROP precision} of a time
 * of day: a field whose display format writes seconds edits seconds, exchanges its value in the ISO
 * form with seconds and tells the client so, see {@link #precision(Kind, DateFormat)}. It decides
 * as well whether the hours are {@link DatePickerState#HOUR_CYCLE__PROP counted} up to 12 or up to
 * 23, see {@link #hourCycle(Kind, DateFormat)}. The language and the first day of the week are those
 * of the user.
 * </p>
 *
 * <p>
 * A date being typed passes through texts the user never meant - the year {@code 2} on the way to
 * {@code 2027}. The field therefore {@link #setSendValueOnBlur(boolean) holds a typed value back}
 * until it is left or Enter is pressed, and {@link #commitsEdits() commits} each finished edit. A
 * chosen value is a finished edit of its own and is sent at once.
 * </p>
 */
public class ReactDatePickerControl extends ReactFormFieldControl {

	/**
	 * Which part of a point in time a field edits.
	 *
	 * <p>
	 * Chosen by the caller from the attribute's type, and decisive for all three representations:
	 * the popover the client offers, the ISO form exchanged with it, and the form the user reads and
	 * types.
	 * </p>
	 */
	public enum Kind {

		/** A date without a time of day. */
		DATE("date", "yyyy-MM-dd", "yyyy-MM-dd"),

		/** A time of day without a date. */
		TIME("time", "HH:mm", "HH:mm:ss"),

		/** A date with a time of day. */
		DATE_TIME("datetime-local", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd'T'HH:mm:ss");

		private final String _inputType;

		private final String _minutesPattern;

		private final String _secondsPattern;

		private Kind(String inputType, String minutesPattern, String secondsPattern) {
			_inputType = inputType;
			_minutesPattern = minutesPattern;
			_secondsPattern = secondsPattern;
		}

		/** The {@link DatePickerState#INPUT_TYPE__PROP name} the client knows such a value by. */
		public String inputType() {
			return _inputType;
		}

		/**
		 * Whether a value of this kind has a time of day, and therefore a {@link Precision}.
		 */
		public boolean hasTime() {
			return this != DATE;
		}

		/**
		 * The ISO pattern a value is written in for a field of the given precision.
		 *
		 * <p>
		 * A time of day is written with its seconds for {@link Precision#SECONDS}, without them for
		 * {@link Precision#MINUTES}. A date without a time of day is written the same for both.
		 * </p>
		 */
		public String isoPattern(Precision precision) {
			return precision == Precision.SECONDS ? _secondsPattern : _minutesPattern;
		}

		/**
		 * The patterns accepted when reading a value back, the {@link #isoPattern(Precision) ISO
		 * pattern} of {@link Precision#MINUTES} first.
		 *
		 * <p>
		 * A time of day is read with and without seconds, whatever the precision of the field: a
		 * client may drop zero seconds, and it is the same value either way.
		 * </p>
		 */
		public List<String> parsePatterns() {
			if (_minutesPattern.equals(_secondsPattern)) {
				return List.of(_minutesPattern);
			}
			return List.of(_minutesPattern, _secondsPattern);
		}

		/**
		 * The given format in the time zone a value of this kind is read, written and shown in.
		 *
		 * <p>
		 * A {@link #DATE date without a time of day} is stored as midnight in the
		 * {@link TimeZones#systemTimeZone() system time zone}, so every format of such a value uses
		 * that time zone: read in another one, the value may be another day. A time of day and a
		 * point in time are read, written and shown in the time zone of the given format, by default
		 * the one of the user.
		 * </p>
		 *
		 * @param format
		 *        The format to use. It is not modified.
		 * @return The given format, or a copy of it in the time zone to use.
		 */
		public DateFormat inTimeZone(DateFormat format) {
			return this == DATE ? withTimeZone(format, TimeZones.systemTimeZone()) : format;
		}

		private static DateFormat withTimeZone(DateFormat format, TimeZone zone) {
			if (zone.equals(format.getTimeZone())) {
				return format;
			}
			// The formats of the user cannot be modified, their copy can.
			DateFormat result = (DateFormat) format.clone();
			result.setTimeZone(zone);
			return result;
		}

		/** The default format the value is shown in. */
		public DateFormat displayFormat() {
			return inputFormats().get(0);
		}

		/**
		 * The formats a value may be typed in, e.g. as the bound of a table filter:
		 * {@link #displayFormat()} first, then its shorter variants - someone who leaves the seconds
		 * off a time means the same time.
		 *
		 * <p>
		 * The date of a {@link #DATE_TIME point in time} and its time of day are shortened
		 * independently of each other: a short date may be followed by a time with seconds.
		 * </p>
		 */
		public List<DateFormat> inputFormats() {
			return defaultFormats().stream().map(this::inTimeZone).toList();
		}

		/**
		 * The formats a value shown in the given format may be typed in: this format first, then the
		 * {@link #inputFormats() default ones}.
		 *
		 * <p>
		 * All of them have the time zone of the display, see {@link #inTimeZone(DateFormat)}: a text
		 * denotes the same value, whichever of them reads it.
		 * </p>
		 *
		 * @param displayFormat
		 *        The format the value is shown in, {@code null} for the {@link #displayFormat()
		 *        default one}.
		 */
		public List<DateFormat> inputFormats(DateFormat displayFormat) {
			List<DateFormat> defaultFormats = inputFormats();
			if (displayFormat == null) {
				return defaultFormats;
			}
			DateFormat first = inTimeZone(displayFormat);
			List<DateFormat> result = new ArrayList<>();
			result.add(first);
			for (DateFormat defaultFormat : defaultFormats) {
				DateFormat format = withTimeZone(defaultFormat, first.getTimeZone());
				if (!result.contains(format)) {
					result.add(format);
				}
			}
			return result;
		}

		private List<DateFormat> defaultFormats() {
			Formatter formatter = HTMLFormatter.getInstance();
			switch (this) {
				case TIME:
					return List.of(formatter.getTimeFormat(), formatter.getShortTimeFormat());
				case DATE_TIME:
					return List.of(formatter.getDateTimeFormat(), formatter.getMediumDateTimeFormat(),
						formatter.getShortDateMediumTimeFormat(), formatter.getShortDateTimeFormat());
				case DATE:
				default:
					return List.of(formatter.getDateFormat(), formatter.getShortDateFormat());
			}
		}

		/**
		 * The error reported for a text that denotes no value of this kind.
		 *
		 * @param text
		 *        The text entered.
		 */
		public ResKey invalidInput(String text) {
			switch (this) {
				case TIME:
					return I18NConstants.ERROR_INVALID_TIME__VALUE.fill(text);
				case DATE_TIME:
					return I18NConstants.ERROR_INVALID_DATE_TIME__VALUE.fill(text);
				case DATE:
				default:
					return I18NConstants.ERROR_INVALID_DATE__VALUE.fill(text);
			}
		}

	}

	/**
	 * A moment at second 10 of a minute in every time zone whose offset is a whole number of
	 * minutes (2026-06-01T12:00:10Z).
	 */
	private static final long PROBE_MOMENT = 1780315210000L;

	/** The least number of digits of the year in an ISO form. */
	private static final int ISO_YEAR_DIGITS = 4;

	private final Kind _kind;

	private final DateFormat _displayFormat;

	private final Precision _precision;

	/**
	 * Creates a {@link ReactDatePickerControl} for a date without a time of day.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 */
	public ReactDatePickerControl(ReactContext context, FieldModel model) {
		this(context, model, Kind.DATE);
	}

	/**
	 * Creates a {@link ReactDatePickerControl}.
	 *
	 * @param kind
	 *        Which part of a point in time the field edits.
	 * @see #ReactDatePickerControl(ReactContext, FieldModel)
	 */
	public ReactDatePickerControl(ReactContext context, FieldModel model, Kind kind) {
		this(context, model, kind, null);
	}

	/**
	 * Creates a {@link ReactDatePickerControl} showing the value in the given format.
	 *
	 * @param displayFormat
	 *        The format the value is shown and typed in, or {@code null} for the
	 *        {@link Kind#displayFormat() default format} of the kind. Used in the time zone the
	 *        kind prescribes, see {@link Kind#inTimeZone(DateFormat)}.
	 * @see #ReactDatePickerControl(ReactContext, FieldModel, Kind)
	 */
	public ReactDatePickerControl(ReactContext context, FieldModel model, Kind kind, DateFormat displayFormat) {
		super(context, model, "TLDatePicker");
		_kind = kind;
		_displayFormat = displayFormat == null ? kind.displayFormat() : kind.inTimeZone(displayFormat);
		_precision = precision(kind, _displayFormat);
		putState(DatePickerState.INPUT_TYPE__PROP, kind.inputType());
		putState(DatePickerState.PRECISION__PROP, _precision.protocolName());
		putState(DatePickerState.HOUR_CYCLE__PROP, hourCycle(kind, _displayFormat).protocolName());
		Locale locale = ThreadContext.getLocale();
		putState(DatePickerState.LOCALE__PROP, locale.toLanguageTag());
		putState(DatePickerState.FIRST_DAY_OF_WEEK__PROP,
			Integer.valueOf(Calendar.getInstance(locale).getFirstDayOfWeek() - Calendar.SUNDAY));
		putState(UtcOffsets.UTC_OFFSETS, UtcOffsets.fromNow(_displayFormat.getTimeZone()));
		// The base constructor seeded the raw Date into the value state.
		showValue(model.getValue());
		showRejectedInput();
		setSendValueOnBlur(true);
	}

	/**
	 * A typed point in time is committed when the field is left or Enter is pressed, a chosen one
	 * at once.
	 */
	@Override
	public boolean commitsEdits() {
		return true;
	}

	/** The offsets only let the client read the current time. */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), UtcOffsets.UTC_OFFSETS);
	}

	/**
	 * The smallest unit of a time of day a field of the given kind edits when its value is shown in
	 * the given format.
	 *
	 * <p>
	 * {@link Precision#SECONDS} if the format writes seconds, {@link Precision#MINUTES} otherwise
	 * and for a {@link Kind kind} without a time of day. Whether the format writes seconds is
	 * decided by formatting two moments of the same minute one second apart: the format writes
	 * seconds if it writes them differently. This holds for every {@link DateFormat}, not only one
	 * given by a pattern.
	 * </p>
	 *
	 * @param kind
	 *        Which part of a point in time the field edits.
	 * @param displayFormat
	 *        The format the value is shown in.
	 */
	public static Precision precision(Kind kind, DateFormat displayFormat) {
		if (!kind.hasTime()) {
			return Precision.MINUTES;
		}
		// Each copy is formatted from one thread only, a shared format may not be.
		DateFormat format = (DateFormat) displayFormat.clone();
		String first = format.format(new Date(PROBE_MOMENT));
		String second = format.format(new Date(PROBE_MOMENT + 1000));
		return first.equals(second) ? Precision.MINUTES : Precision.SECONDS;
	}

	/**
	 * How a field of the given kind counts the hours when its value is shown in the given format.
	 *
	 * <p>
	 * {@link HourCycle#H_12} if the format writes the hour from 1 to 12 together with the half of the
	 * day, {@link HourCycle#H_23} otherwise and for a {@link Kind kind} without a time of day. This is
	 * decided by formatting two moments of the same day twelve hours apart: such a format writes the
	 * same digits for both, but not the same text. This holds for every {@link DateFormat}, not only
	 * one given by a pattern.
	 * </p>
	 *
	 * @param kind
	 *        Which part of a point in time the field edits.
	 * @param displayFormat
	 *        The format the value is shown in.
	 */
	public static HourCycle hourCycle(Kind kind, DateFormat displayFormat) {
		if (!kind.hasTime()) {
			return HourCycle.H_23;
		}
		// Each copy is formatted from one thread only, a shared format may not be.
		DateFormat format = (DateFormat) displayFormat.clone();
		Calendar calendar = Calendar.getInstance(format.getTimeZone(), Locale.ROOT);
		calendar.setTimeInMillis(PROBE_MOMENT);
		calendar.set(Calendar.HOUR_OF_DAY, 1);
		String morning = format.format(calendar.getTime());
		calendar.set(Calendar.HOUR_OF_DAY, 13);
		String afternoon = format.format(calendar.getTime());
		return !morning.equals(afternoon) && digits(morning).equals(digits(afternoon)) ? HourCycle.H_12 : HourCycle.H_23;
	}

	private static String digits(String text) {
		return text.codePoints()
			.filter(Character::isDigit)
			.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
			.toString();
	}

	/**
	 * The smallest unit of a time of day this field edits.
	 *
	 * @see #precision(Kind, DateFormat)
	 */
	public Precision getPrecision() {
		return _precision;
	}

	@Override
	protected void applyRawClientValue(Object rawValue) {
		FieldModel model = getFieldModel();
		if (rawValue == null || rawValue.toString().trim().isEmpty()) {
			model.discardRejectedInput();
			model.setValue(null);
			return;
		}

		Date parsed = parse(rawValue.toString());
		if (parsed == null) {
			// Shown in the chrome and as red border on the input.
			model.rejectInput(_kind.invalidInput(rawValue.toString()), rawValue);
			return;
		}
		model.discardRejectedInput();
		model.setValue(parsed);
		if (parsed.equals(model.getValue()) || model.getInputError() != null) {
			// The value may be the one the field held before, which is no change the control is told
			// about, while the client still shows it the way it was typed. A value the model refuses
			// is none either, while the client does not know how a chosen one is written.
			putState(DatePickerState.DISPLAY_VALUE__PROP, formatLocalized(parsed));
		}
	}

	@Override
	protected Object parseClientValue(Object rawValue) {
		if (rawValue instanceof Date) {
			return rawValue;
		}
		if (rawValue == null || rawValue.toString().trim().isEmpty()) {
			return null;
		}
		return parse(rawValue.toString());
	}

	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		showValue(newValue);
	}

	/** Shows the given value of the field in both its forms. */
	private void showValue(Object value) {
		putState(FieldState.VALUE__PROP, formatIso(value));
		putState(DatePickerState.DISPLAY_VALUE__PROP, formatLocalized(value));
	}

	@Override
	protected void displayRejectedInput(Object input) {
		super.displayRejectedInput(input);
		Date refused = parse(input.toString());
		putState(DatePickerState.DISPLAY_VALUE__PROP, refused == null ? input.toString() : formatLocalized(refused));
	}

	@Override
	protected String formatElement(Object value) {
		return formatLocalized(value);
	}

	private String formatIso(Object value) {
		if (value instanceof Date) {
			return isoFormat(_kind.isoPattern(_precision)).format((Date) value);
		}
		return null;
	}

	private String formatLocalized(Object value) {
		if (value instanceof Date) {
			return _displayFormat.format((Date) value);
		}
		return null;
	}

	/**
	 * The value the given text denotes in one of the forms the field reads, {@code null} for none.
	 *
	 * @see DateFormats#parse(DateFormat, String, Date)
	 */
	private Date parse(String text) {
		String trimmed = text.trim();
		Date current = getFieldModel().getValue() instanceof Date date ? date : null;
		if (current != null && trimmed.equals(formatLocalized(current))) {
			return current;
		}
		Date context = _kind == Kind.TIME ? null : current != null ? current : new Date();
		for (DateFormat format : formats(trimmed)) {
			Date result = DateFormats.parse(format, trimmed, context);
			if (result != null) {
				boolean unchanged = current != null
					&& isWrittenAlike(format, result, current) && isWrittenAlike(_displayFormat, result, current);
				return unchanged ? current : result;
			}
		}
		return null;
	}

	private static boolean isWrittenAlike(DateFormat format, Date first, Date second) {
		return format.format(first).equals(format.format(second));
	}

	/** The formats the given text may be written in, in the order they are tried. */
	private List<DateFormat> formats(String text) {
		List<DateFormat> result = new ArrayList<>();
		// A date typed with dashes may start with the day, or have a year of two digits.
		if (_kind == Kind.TIME || text.indexOf('-') >= ISO_YEAR_DIGITS) {
			for (String pattern : _kind.parsePatterns()) {
				result.add(isoFormat(pattern));
			}
		}
		result.addAll(_kind.inputFormats(_displayFormat));
		return result;
	}

	/**
	 * A format for the locale-independent ISO form exchanged with the client.
	 *
	 * <p>
	 * In the time zone of the display format, which the kind of value decides, see
	 * {@link Kind#inTimeZone(DateFormat)}: a value shown as 14:30 reaches the client as {@code 14:30}
	 * and not as the same moment in another zone, and a day chosen in the calendar is the day the
	 * field shows for it.
	 * </p>
	 */
	private SimpleDateFormat isoFormat(String pattern) {
		SimpleDateFormat result = CalendarUtil.newSimpleDateFormat(pattern, Locale.ROOT);
		result.setTimeZone(_displayFormat.getTimeZone());
		return result;
	}

}
