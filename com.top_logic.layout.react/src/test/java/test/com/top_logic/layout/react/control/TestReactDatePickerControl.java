/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.text.DateFormat;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.base.office.DistinctTimeZones;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.common.UtcOffsets;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl.Kind;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DatePickerState;
import com.top_logic.layout.react.state.DatePickerState.HourCycle;
import com.top_logic.layout.react.state.DatePickerState.Precision;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that {@link ReactDatePickerControl} edits a time of day with the precision its display
 * format writes: a field whose display format writes seconds edits seconds. And that it holds a
 * typed value back until the field is left, commits edits, and states whether it may be emptied.
 * That it reads a value typed in the language of the user, and tells the client how this user writes
 * and chooses one.
 */
public class TestReactDatePickerControl extends TestCase {

	/**
	 * 2026-06-01 14:30:15 in the user's time zone.
	 */
	private static Date moment() {
		Calendar calendar = Calendar.getInstance(ThreadContext.getTimeZone(), Locale.ROOT);
		calendar.clear();
		calendar.set(2026, Calendar.JUNE, 1, 14, 30, 15);
		return calendar.getTime();
	}

	/**
	 * A time field whose display format writes seconds edits seconds and exchanges them with the
	 * client.
	 */
	public void testTimeWithSeconds() {
		DateControl field = control(Kind.TIME, format("HH:mm:ss"), moment());

		assertEquals(Precision.SECONDS.protocolName(), field.precision());
		assertEquals("14:30:15", field.value());
		assertEquals("14:30:15", field.displayValue());
	}

	/**
	 * A time field whose display format leaves out the seconds edits minutes only.
	 */
	public void testTimeWithoutSeconds() {
		DateControl field = control(Kind.TIME, format("HH:mm"), moment());

		assertEquals(Precision.MINUTES.protocolName(), field.precision());
		assertEquals("14:30", field.value());
	}

	/**
	 * A date-time field whose display format writes seconds edits seconds and exchanges them with
	 * the client.
	 */
	public void testDateTimeWithSeconds() {
		DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm:ss"), moment());

		assertEquals(Precision.SECONDS.protocolName(), field.precision());
		assertEquals("2026-06-01T14:30:15", field.value());
	}

	/**
	 * A date-time field whose display format leaves out the seconds edits minutes only.
	 */
	public void testDateTimeWithoutSeconds() {
		DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm"), moment());

		assertEquals(Precision.MINUTES.protocolName(), field.precision());
		assertEquals("2026-06-01T14:30", field.value());
	}

	/**
	 * A date field has no time of day, so it edits no seconds whatever its display format writes.
	 */
	public void testDateHasNoSeconds() {
		DateControl field = control(Kind.DATE, format("dd.MM.yyyy HH:mm:ss"), moment());

		assertEquals(Precision.MINUTES.protocolName(), field.precision());
		assertEquals("2026-06-01", field.value());
	}

	/**
	 * A time typed with seconds reaches the model with its seconds, and a time without seconds is
	 * accepted as well, whatever the precision of the field.
	 */
	public void testClientValueWithAndWithoutSeconds() {
		for (String pattern : new String[] { "HH:mm:ss", "HH:mm" }) {
			DateControl field = control(Kind.TIME, format(pattern), null);

			field.type("14:30:15");
			assertFalse(pattern, model(field).hasError());
			assertEquals(pattern, "14:30:15", format("HH:mm:ss").format((Date) field.getFieldModel().getValue()));

			field.type("09:05");
			assertFalse(pattern, model(field).hasError());
			assertEquals(pattern, "09:05:00", format("HH:mm:ss").format((Date) field.getFieldModel().getValue()));
		}
	}

	/**
	 * The value applied by the client is echoed back in the ISO form of the field's precision.
	 */
	public void testAppliedValueIsEchoedWithPrecision() {
		DateControl seconds = control(Kind.TIME, format("HH:mm:ss"), null);
		seconds.type("14:30:15");
		assertEquals("14:30:15", seconds.value());

		DateControl minutes = control(Kind.TIME, format("HH:mm"), null);
		minutes.type("14:30");
		assertEquals("14:30", minutes.value());
	}

	/**
	 * A value that is no time at all is rejected and leaves the model value unchanged.
	 */
	public void testUnparsableValueIsRejected() {
		Date before = moment();
		DateControl field = control(Kind.TIME, format("HH:mm:ss"), before);

		field.type("14:3x");

		assertTrue(model(field).hasError());
		assertEquals(before, field.getFieldModel().getValue());
	}

	/**
	 * A date and time typed with seconds into a field editing seconds reaches the model with its
	 * seconds and is echoed back with them.
	 */
	public void testDateTimeEnteredWithSeconds() {
		DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm:ss"), null);

		field.type("2026-10-16T09:45:12");

		assertFalse(model(field).hasError());
		assertEquals("16.10.2026 09:45:12", format("dd.MM.yyyy HH:mm:ss").format((Date) field.getFieldModel().getValue()));
		assertEquals("2026-10-16T09:45:12", field.value());
	}

	/**
	 * A date and time typed without seconds is accepted by a field editing seconds as well.
	 */
	public void testDateTimeEnteredWithoutSeconds() {
		DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm:ss"), null);

		field.type("2026-10-16T09:45");

		assertFalse(model(field).hasError());
		assertEquals("16.10.2026 09:45:00", format("dd.MM.yyyy HH:mm:ss").format((Date) field.getFieldModel().getValue()));
	}

	/**
	 * Text following a value that no accepted pattern reads entirely is rejected and leaves the
	 * model value unchanged.
	 */
	public void testTrailingTextIsRejected() {
		Date before = moment();
		DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm:ss"), before);

		field.type("2026-10-16T09:45:12x");

		assertTrue(model(field).hasError());
		assertEquals(before, field.getFieldModel().getValue());
	}

	/**
	 * The precision is derived from what a format writes, not from a pattern, so it works for a
	 * format not given by a pattern as well.
	 */
	public void testPrecisionOfLocaleFormats() {
		assertEquals(Precision.MINUTES,
			ReactDatePickerControl.precision(Kind.TIME, DateFormat.getTimeInstance(DateFormat.SHORT, Locale.GERMANY)));
		assertEquals(Precision.SECONDS,
			ReactDatePickerControl.precision(Kind.TIME, DateFormat.getTimeInstance(DateFormat.MEDIUM, Locale.GERMANY)));
		assertEquals(Precision.SECONDS, ReactDatePickerControl.precision(Kind.DATE_TIME,
			DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.GERMANY)));
		assertEquals(Precision.MINUTES, ReactDatePickerControl.precision(Kind.DATE,
			DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.GERMANY)));
	}

	/**
	 * A typed point in time is held back until the field is left or Enter is pressed: a date typed
	 * segment by segment passes through values nobody meant.
	 */
	public void testSendsValueOnBlur() {
		for (Kind kind : Kind.values()) {
			DateControl field = control(kind, format("dd.MM.yyyy HH:mm"), null);

			assertEquals(kind.name(), Boolean.TRUE, field.sendValueOnBlur());
		}
	}

	/**
	 * A date field finishes an edit with a gesture of its own and reports it once a commit listener
	 * is set.
	 */
	public void testCommitsEdits() {
		DateControl field = control(Kind.DATE, format("dd.MM.yyyy"), null);
		assertTrue(field.commitsEdits());
		assertFalse(Boolean.TRUE.equals(field.commitEdits()));

		field.setCommitListener(value -> {});

		assertEquals(Boolean.TRUE, field.commitEdits());

		field.setCommitListener(null);

		assertEquals(Boolean.FALSE, field.commitEdits());
	}

	/**
	 * A field that is not mandatory states so to the client, which offers to empty it; a mandatory
	 * one states that it must hold a value. The state follows the model when the mandatory flag
	 * changes. The same holds for a date, a time of day and both.
	 */
	public void testStatesWhetherItMayBeEmptied() {
		for (Kind kind : Kind.values()) {
			DateControl optional = control(kind, format("dd.MM.yyyy HH:mm"), moment());
			assertEquals(kind.name(), Boolean.FALSE, optional.mandatory());

			model(optional).setMandatory(true);
			assertEquals(kind.name(), Boolean.TRUE, optional.mandatory());

			AbstractFieldModel mandatoryModel = new AbstractFieldModel(moment());
			mandatoryModel.setMandatory(true);
			DateControl mandatory = controlOf(kind, format("dd.MM.yyyy HH:mm"), mandatoryModel);
			assertEquals(kind.name(), Boolean.TRUE, mandatory.mandatory());

			mandatoryModel.setMandatory(false);
			assertEquals(kind.name(), Boolean.FALSE, mandatory.mandatory());
		}
	}

	/**
	 * A date typed in the language of the user denotes the same value as its ISO form, and is shown
	 * the way the field writes it, also where the field already held that value.
	 */
	public void testGermanInput() {
		inLocale(Locale.GERMANY, () -> {
			for (DateFormat format : new DateFormat[] { null, format("dd.MM.yyyy"), format("dd.MM.yy") }) {
				DateControl field = control(Kind.DATE, format, null);
				for (String text : new String[] { "2026-06-01", "01.06.2026", "1.6.26", " 1.6.2026 " }) {
					field.type(text);
					assertAccepted(text, "2026-06-01", field);
				}
			}

			DateControl moment = control(Kind.DATE_TIME, null, null);
			for (String text : new String[] { "2026-06-01T14:30", "01.06.2026, 14:30", "1.6.26 14:30" }) {
				moment.type(text);
				assertAccepted(text, "2026-06-01T14:30", withoutSeconds(moment.value()), moment);
			}
		});
	}

	/** The same for an English user, who types a normal space before the half of the day. */
	public void testEnglishInput() {
		inLocale(Locale.US, () -> {
			DateControl day = control(Kind.DATE, null, null);
			for (String text : new String[] { "2026-06-01", "6/1/26", "6/1/2026", "Jun 1, 2026" }) {
				day.type(text);
				assertAccepted(text, "2026-06-01", day);
			}

			DateControl moment = control(Kind.DATE_TIME, null, null);
			for (String text : new String[] { "6/1/26 2:30 PM", "6/1/26, 2:30\u202FPM", "6/1/2026 2:30 pm" }) {
				moment.type(text);
				assertAccepted(text, "2026-06-01T14:30", withoutSeconds(moment.value()), moment);
			}
		});
	}

	/** A date typed with dashes starting with the day is none in the ISO form. */
	public void testDayFirstWithDashes() {
		DateControl field = control(Kind.DATE, format("dd-MM-yyyy"), null);
		field.type("1-6-26");
		assertAccepted("1-6-26", "2026-06-01", field);
		assertEquals("01-06-2026", field.displayValue());
	}

	/**
	 * A text that is no date is rejected: the field shows it as it was typed, and the value again as
	 * soon as it is typed correctly, also if it did not change.
	 */
	public void testRejectedText() {
		inLocale(Locale.GERMANY, () -> {
			for (String text : new String[] { "31.02.2026", "abc", "01.06.2026x", "2026-02-31" }) {
				Date before = moment();
				DateControl field = control(Kind.DATE, format("dd.MM.yyyy"), before);

				field.type(text);
				assertTrue(text, model(field).hasError());
				assertEquals(text, before, model(field).getValue());
				assertEquals(text, model(field).getRejectedInput());
				assertEquals(text, field.displayValue());

				field.type("1.6.26");
				assertAccepted(text, "2026-06-01", field);
				assertEquals("01.06.2026", field.displayValue());

				field.type(text);
				field.type("");
				assertFalse(model(field).hasError());
				assertNull(model(field).getValue());
				assertNull(field.displayValue());
			}
		});
	}

	/** A field built again for a rejected input shows this input. */
	public void testRejectedTextInControlBuiltAgain() {
		DateControl field = control(Kind.DATE, format("dd.MM.yyyy"), moment());
		field.type("abc");

		assertEquals("abc", controlOf(Kind.DATE, format("dd.MM.yyyy"), field.getFieldModel()).displayValue());
	}

	/**
	 * A text denoting the value the field already holds is sent back the way the field writes it.
	 */
	public void testUnchangedValueIsWrittenAnew() {
		List<String> sent = new ArrayList<>();
		DateControl field = new DateControl(context(), new AbstractFieldModel(moment()), Kind.TIME, format("HH:mm:ss")) {
			@Override
			protected void putState(String key, Object value) {
				super.putState(key, value);
				if (DatePickerState.DISPLAY_VALUE__PROP.equals(key)) {
					sent.add((String) value);
				}
			}
		};
		field.type("14:30:15");
		sent.clear();
		field.type(" 14:30:15 ");

		assertEquals(List.of("14:30:15"), sent);
	}

	/**
	 * A chosen day the model refuses is sent back the way the field writes it: the client has chosen
	 * it in ISO form and shows the text written for it, together with the error.
	 */
	public void testChosenValueRefusedByModel() {
		AbstractFieldModel model = new AbstractFieldModel(moment()) {
			@Override
			public void setValue(Object value) {
				setError(ResKey.text("Refused"));
			}
		};
		List<String> sent = new ArrayList<>();
		DateControl field = new DateControl(context(), model, Kind.DATE, format("dd.MM.yyyy")) {
			private boolean _silent;

			@Override
			protected void displayRejectedInput(Object input) {
				// Recorded in the state without sending it, the client holds the input already.
				_silent = true;
				super.displayRejectedInput(input);
				_silent = false;
			}

			@Override
			protected void putState(String key, Object value) {
				super.putState(key, value);
				if (DatePickerState.DISPLAY_VALUE__PROP.equals(key) && !_silent) {
					sent.add((String) value);
				}
			}
		};
		sent.clear();
		field.type("2026-06-15");

		assertEquals(moment(), model.getValue());
		assertEquals("2026-06-15", model.getRejectedInput());
		assertEquals("15.06.2026", field.displayValue());
		assertEquals(List.of("15.06.2026"), sent);
		assertEquals("15.06.2026", controlOf(Kind.DATE, format("dd.MM.yyyy"), model).displayValue());
	}

	/** A year the field does not show is the one of its value, or the current one in an empty field. */
	public void testYearNotShown() {
		SimpleDateFormat full = format("dd.MM.yyyy");
		DateControl field = control(Kind.DATE, format("dd.MM."), date(full, "15.06.2024"));
		field.type("29.2.");
		assertEquals("29.02.2024", full.format(model(field).getValue()));
		field.type("2025-02-28");
		assertEquals("28.02.2025", full.format(model(field).getValue()));
		field.type("28.02.");
		assertEquals("28.02.2025", full.format(model(field).getValue()));
		field.type("2026-02-28");
		assertEquals("A chosen day is the one of its year, also if it is shown alike.", "28.02.2026",
			full.format(model(field).getValue()));
		field.type("29.02.");
		assertTrue("2026 is no leap year.", model(field).hasError());

		DateControl empty = control(Kind.DATE, format("dd.MM."), null);
		empty.type("2.6.");
		assertEquals("02.06." + format("yyyy").format(new Date()), full.format(model(empty).getValue()));

		DateControl month = control(Kind.DATE, format("MM/yyyy"), date(full, "15.06.2024"));
		month.type("06/2024");
		assertEquals("15.06.2024", full.format(model(month).getValue()));
		month.type("07/2024");
		assertEquals("01.07.2024", full.format(model(month).getValue()));
	}

	/**
	 * Leaving a field without changing what it shows keeps the parts of the value it does not show,
	 * whichever form the client sends.
	 */
	public void testHiddenPartsAreKept() {
		for (String text : new String[] { "01.06.2026 14:30", "1.6.26 14:30", "2026-06-01T14:30" }) {
			DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm"), moment());
			field.type(text);
			assertEquals(text, moment(), model(field).getValue());
			assertFalse(model(field).isDirty());
		}
		DateControl time = control(Kind.TIME, format("HH:mm"), moment());
		time.type("14:30");
		assertEquals(moment(), model(time).getValue());

		DateControl day = control(Kind.DATE, format("dd.MM.yyyy"), moment());
		day.type("01.06.2026");
		assertEquals(moment(), model(day).getValue());

		DateControl changed = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm"), moment());
		changed.type("01.06.2026 14:31");
		assertEquals("14:31:00", format("HH:mm:ss").format(model(changed).getValue()));
	}

	/**
	 * A day or a minute chosen in the popover of a field hiding the seconds names a point in time up to
	 * the minute, as the same value typed does: it starts with the minute.
	 */
	public void testChosenValueStartsWithTheMinute() {
		SimpleDateFormat full = format("dd.MM.yyyy HH:mm:ss");
		for (String[] choice : new String[][] {
			{ "2026-06-02T14:30", "02.06.2026 14:30:00" },
			{ "2026-06-01T14:31", "01.06.2026 14:31:00" },
			// The day and the minute the value already has are no change.
			{ "2026-06-01T14:30", "01.06.2026 14:30:15" },
		}) {
			DateControl field = control(Kind.DATE_TIME, format("dd.MM.yyyy HH:mm"), moment());
			field.type(choice[0]);
			assertEquals(choice[0], choice[1], full.format(model(field).getValue()));
		}

		DateControl time = control(Kind.TIME, format("HH:mm"), moment());
		time.type("14:31");
		assertEquals("14:31:00", format("HH:mm:ss").format(model(time).getValue()));
	}

	/** The date and the time of day of a point in time may each be typed in the long or the short form. */
	public void testDateAndTimeAreShortenedIndependently() {
		for (Locale locale : new Locale[] { Locale.GERMANY, Locale.US, Locale.UK, Locale.FRANCE, Locale.JAPAN,
			new Locale("pl", "PL") }) {
			inLocale(locale, () -> {
				for (int dateStyle : new int[] { DateFormat.MEDIUM, DateFormat.SHORT }) {
					for (int timeStyle : new int[] { DateFormat.MEDIUM, DateFormat.SHORT }) {
						DateFormat written = DateFormat.getDateTimeInstance(dateStyle, timeStyle, locale);
						written.setTimeZone(ThreadContext.getTimeZone());
						DateControl field = control(Kind.DATE_TIME, null, null);
						String text = written.format(moment());
						field.type(text);
						assertFalse(locale + ": " + text, model(field).hasError());
						assertEquals(locale + ": " + text,
							timeStyle == DateFormat.MEDIUM ? "2026-06-01T14:30:15" : "2026-06-01T14:30:00", field.value());
					}
				}
			});
		}
		inLocale(Locale.US, () -> {
			DateControl field = control(Kind.DATE_TIME, null, null);
			for (String text : new String[] { "6/2/26 1:02:03 AM", "Jun 2, 2026 1:02:03 AM" }) {
				field.type(text);
				assertAccepted(text, "2026-06-02T01:02:03", field);
			}
			for (String text : new String[] { "6/2/26 1:02 AM", "Jun 2, 2026 1:02 AM" }) {
				field.type(text);
				assertAccepted(text, "2026-06-02T01:02:00", field);
			}
			field.type("2/31/26 1:02:03 AM");
			assertTrue(model(field).hasError());
		});
	}

	/** The error names what the field holds. */
	public void testErrorFitsTheKind() {
		assertRefusedWith(Kind.DATE, I18NConstants.ERROR_INVALID_DATE__VALUE);
		assertRefusedWith(Kind.TIME, I18NConstants.ERROR_INVALID_TIME__VALUE);
		assertRefusedWith(Kind.DATE_TIME, I18NConstants.ERROR_INVALID_DATE_TIME__VALUE);
	}

	private static void assertRefusedWith(Kind kind, ResKey1 error) {
		DateControl field = control(kind, null, null);
		field.type("abc");
		assertEquals(error.fill("abc"), model(field).getInputError());
	}

	/** Seconds the field shows are no hidden part: a time typed without them has none. */
	public void testShownSecondsAreReplaced() {
		DateControl field = control(Kind.TIME, format("HH:mm:ss"), moment());
		field.type("14:30");
		assertEquals("14:30:00", format("HH:mm:ss").format(model(field).getValue()));
	}

	private static Date date(SimpleDateFormat format, String text) {
		return format.parse(text, new ParsePosition(0));
	}

	/** The client learns the language and the first day of the week of the user. */
	public void testLocaleState() {
		inLocale(Locale.GERMANY, () -> {
			DateControl field = control(Kind.DATE, null, null);
			assertEquals("de-DE", field.state(DatePickerState.LOCALE__PROP));
			assertEquals(Integer.valueOf(1), field.state(DatePickerState.FIRST_DAY_OF_WEEK__PROP));
		});
		inLocale(Locale.US, () -> {
			DateControl field = control(Kind.DATE, null, null);
			assertEquals("en-US", field.state(DatePickerState.LOCALE__PROP));
			assertEquals(Integer.valueOf(0), field.state(DatePickerState.FIRST_DAY_OF_WEEK__PROP));
		});
	}

	/** The hours are counted the way the display format of the field writes them. */
	public void testHourCycle() {
		for (Kind kind : new Kind[] { Kind.TIME, Kind.DATE_TIME }) {
			inLocale(Locale.GERMANY, () -> {
				assertEquals(HourCycle.H_23.protocolName(), control(kind, null, null).hourCycle());
				assertEquals("The format of the field decides.", HourCycle.H_12.protocolName(),
					control(kind, format("h:mm a"), null).hourCycle());
			});
			inLocale(Locale.US, () -> {
				assertEquals(HourCycle.H_12.protocolName(), control(kind, null, null).hourCycle());
				assertEquals("The format of the field decides.", HourCycle.H_23.protocolName(),
					control(kind, format("HH:mm"), null).hourCycle());
			});
			assertEquals(HourCycle.H_12.protocolName(), control(kind, format("KK:mm a"), null).hourCycle());
			assertEquals("No half of the day is written.", HourCycle.H_23.protocolName(),
				control(kind, format("hh:mm"), null).hourCycle());
		}
		inLocale(Locale.US, () -> assertEquals(HourCycle.H_23.protocolName(), control(Kind.DATE, null, null).hourCycle()));
	}

	/**
	 * A day is midnight in the system time zone for every user: chosen in the calendar or typed, it is
	 * the same value, and the day sent to the calendar is the one displayed. This does not depend on
	 * the time zone of the display format.
	 */
	public void testDayInSystemTimeZone() {
		inDistinctTimeZones(() -> {
			for (LocalDate day : List.of(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 7, 1))) {
				Date expected = DistinctTimeZones.inSystemZone(day.atStartOfDay());
				String iso = day.toString();
				String text = day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
				for (DateFormat format : new DateFormat[] { null, format("dd.MM.yyyy"),
					inSystemZone("dd.MM.yyyy") }) {
					for (String input : List.of(iso, text)) {
						DateControl field = control(Kind.DATE, format, null);
						field.type(input);
						assertEquals(input, expected, model(field).getValue());
						assertEquals(input, iso, field.value());
						assertEquals(input, text, field.displayValue());
					}
					DateControl stored = control(Kind.DATE, format, expected);
					assertEquals(iso, stored.value());
					assertEquals(text, stored.displayValue());
				}
			}
		});
	}

	/** A point in time and a time of day are entered and displayed in the time zone of the user. */
	public void testTimeInUserTimeZone() {
		inDistinctTimeZones(() -> {
			LocalDateTime local = LocalDateTime.of(2026, 12, 24, 0, 30);
			for (String input : List.of("2026-12-24T00:30", "24.12.2026 00:30")) {
				DateControl moment = control(Kind.DATE_TIME, null, null);
				moment.type(input);
				assertEquals(DistinctTimeZones.inUserZone(local), model(moment).getValue());
				assertEquals("2026-12-24T00:30", withoutSeconds(moment.value()));
				String text = (String) moment.displayValue();
				assertTrue(text, text.startsWith("24.12.2026") && text.contains("00:30"));
			}

			DateControl time = control(Kind.TIME, null, null);
			time.type("14:30");
			assertEquals("14:30", format("HH:mm").format((Date) model(time).getValue()));
			assertTrue(((String) time.value()).startsWith("14:30"));
			assertTrue(((String) time.displayValue()).startsWith("14:30"));
		});
	}

	/**
	 * A field displaying a point in time in the system time zone reads it there as well, whether it is
	 * chosen, typed the way it is displayed, or typed in a default format.
	 */
	public void testPointInTimeDisplayedInSystemTimeZone() {
		inDistinctTimeZones(() -> {
			Date expected = DistinctTimeZones.inSystemZone(LocalDateTime.of(2026, 12, 24, 14, 30));
			for (String input : List.of("2026-12-24T14:30", "2026/12/24 14:30", "24.12.2026 14:30", "24.12.26 14:30")) {
				DateControl field = control(Kind.DATE_TIME, inSystemZone("yyyy/MM/dd HH:mm"), null);
				field.type(input);
				assertEquals(input, expected, model(field).getValue());
				assertEquals(input, "2026-12-24T14:30", field.value());
				assertEquals(input, "2026/12/24 14:30", field.displayValue());
			}
		});
	}

	/**
	 * What the client takes for today and for the current time is read in the time zone the field
	 * edits in: the one a date is stored in, and that of the display for a time of day and a point in
	 * time. An agent does not see how.
	 */
	public void testOffsetsOfTheEditedTimeZone() {
		inDistinctTimeZones(() -> {
			TimeZone user = ThreadContext.getTimeZone();
			TimeZone system = TimeZones.systemTimeZone();
			assertOffsets(system, control(Kind.DATE, null, null));
			assertOffsets(system, control(Kind.DATE, format("dd.MM.yyyy"), null));
			assertOffsets(user, control(Kind.TIME, null, null));
			assertOffsets(user, control(Kind.DATE_TIME, null, null));
			assertOffsets(system, control(Kind.DATE_TIME, inSystemZone("dd.MM.yyyy HH:mm"), null));
		});
	}

	private static void assertOffsets(TimeZone expected, DateControl field) {
		assertEquals(UtcOffsets.fromNow(expected), field.state(UtcOffsets.UTC_OFFSETS));
		assertNull(field.scriptingScalarState().get(UtcOffsets.UTC_OFFSETS));
	}

	/**
	 * Runs the given check for a German user east and one west of the system time zone.
	 */
	private static void inDistinctTimeZones(Runnable check) {
		inLocale(Locale.GERMANY, () -> DistinctTimeZones.forEachUser(check));
	}

	private static SimpleDateFormat inSystemZone(String pattern) {
		SimpleDateFormat result = format(pattern);
		result.setTimeZone(TimeZones.systemTimeZone());
		return result;
	}

	private static void assertAccepted(String text, String expected, DateControl field) {
		assertAccepted(text, expected, field.value(), field);
	}

	private static void assertAccepted(String text, String expected, Object actual, DateControl field) {
		assertFalse(text, model(field).hasError());
		assertEquals(text, expected, actual);
		assertEquals(text, field.writtenValue(), field.displayValue());
	}

	/** The given date and time of day up to the minutes, whatever the precision of the default format. */
	private static String withoutSeconds(Object iso) {
		return ((String) iso).substring(0, "2026-06-01T14:30".length());
	}

	/** Runs the given check with the given language of the user. */
	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	private static SimpleDateFormat format(String pattern) {
		SimpleDateFormat result = new SimpleDateFormat(pattern, Locale.ROOT);
		result.setTimeZone(ThreadContext.getTimeZone());
		return result;
	}

	private static AbstractFieldModel model(DateControl field) {
		return (AbstractFieldModel) field.getFieldModel();
	}

	private static DateControl control(Kind kind, DateFormat displayFormat, Date value) {
		return controlOf(kind, displayFormat, new AbstractFieldModel(value));
	}

	private static DateControl controlOf(Kind kind, DateFormat displayFormat, FieldModel model) {
		return new DateControl(context(), model, kind, displayFormat);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A {@link ReactDatePickerControl} exposing its server-side state for assertions.
	 */
	private static class DateControl extends ReactDatePickerControl {

		private final DateFormat _format;

		DateControl(ReactContext context, FieldModel model, Kind kind, DateFormat displayFormat) {
			super(context, model, kind, displayFormat);
			_format = displayFormat == null ? kind.displayFormat() : displayFormat;
		}

		Object value() {
			return getState(FieldState.VALUE__PROP);
		}

		Object displayValue() {
			return getState(DatePickerState.DISPLAY_VALUE__PROP);
		}

		/** The value of the model in the display format. */
		String writtenValue() {
			return _format.format((Date) getFieldModel().getValue());
		}

		Object state(String key) {
			return getState(key);
		}

		Object hourCycle() {
			return getState(DatePickerState.HOUR_CYCLE__PROP);
		}

		Object precision() {
			return getState(DatePickerState.PRECISION__PROP);
		}

		Object sendValueOnBlur() {
			return getState(TypingFieldState.SEND_VALUE_ON_BLUR__PROP);
		}

		Object commitEdits() {
			return getState(TypingFieldState.COMMIT_EDITS__PROP);
		}

		Object mandatory() {
			return getState(FieldState.MANDATORY__PROP);
		}

		void type(String text) {
			executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
				Map.of(FieldValueArguments.VALUE, text));
		}
	}

	/**
	 * The test suite, started with the context holding the language of the user, the resource
	 * bundles a rejected input needs for its message, and the formats of a language.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactDatePickerControl.class, ThreadContextManager.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, FormatterService.Module.INSTANCE, TimeZones.Module.INSTANCE));
	}

}
