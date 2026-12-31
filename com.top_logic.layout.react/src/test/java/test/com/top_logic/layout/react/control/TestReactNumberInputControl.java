/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.io.IOException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Format;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.format.DurationFormat;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.NumberInputState;
import com.top_logic.layout.react.state.NumberInputState.InputMode;
import com.top_logic.layout.react.state.TypingFieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that {@link ReactNumberInputControl} writes and reads its value through the field's number
 * format, so that a value is displayed and entered in the user's locale.
 */
public class TestReactNumberInputControl extends TestCase {

	private static final NumberFormat GERMAN = NumberFormat.getInstance(Locale.GERMANY);

	private static final NumberFormat ENGLISH = NumberFormat.getInstance(Locale.UK);

	private static final NumberFormat GERMAN_INTEGER = NumberFormat.getIntegerInstance(Locale.GERMANY);

	/** Half an hour and an hour, in milliseconds. */
	private static final long NINETY_MINUTES = 5400000L;

	/**
	 * A value is written in the field's format, so the same number reads differently for a German
	 * and an English user.
	 */
	public void testValueIsFormatted() {
		assertEquals("12,5", control(GERMAN, Double.valueOf(12.5)).state());
		assertEquals("12.5", control(ENGLISH, Double.valueOf(12.5)).state());
	}

	/**
	 * A format asking for a fixed number of decimal places writes them, exactly as the value is
	 * displayed elsewhere.
	 */
	public void testValueKeepsTheFormatsDigits() {
		DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.GERMANY));
		assertEquals("12,50", control(format, Double.valueOf(12.5)).state());
	}

	/**
	 * A field without a value shows nothing.
	 */
	public void testEmptyValue() {
		assertNull(control(GERMAN, null).state());
	}

	/**
	 * Typed text is read in the field's format: a German user enters a decimal fraction with a
	 * comma.
	 */
	public void testTypedValueIsParsed() {
		NumberControl field = control(GERMAN, null);

		field.type("12,5");

		assertEquals(Double.valueOf(12.5), field.getFieldModel().getValue());
		assertFalse(model(field).hasError());
	}

	/**
	 * A grouping separator is part of the number, not a stray character.
	 */
	public void testGroupedValueIsParsed() {
		NumberControl field = control(GERMAN, null);

		field.type("1.234,5");

		assertEquals(Double.valueOf(1234.5), field.getFieldModel().getValue());
	}

	/**
	 * The separators mean what they mean in the field's format: the same text is a different number
	 * for a German and an English user.
	 */
	public void testSeparatorsFollowTheFormat() {
		NumberControl german = control(GERMAN, null);
		german.type("12.5");
		assertEquals("A dot groups digits for a German user.", Long.valueOf(125), german.getFieldModel().getValue());

		NumberControl english = control(ENGLISH, null);
		english.type("12.5");
		assertEquals("A dot separates the fraction for an English user.",
			Double.valueOf(12.5), english.getFieldModel().getValue());
	}

	/**
	 * Text that is no number at all is rejected.
	 */
	public void testNonNumberIsRejected() {
		NumberControl field = control(GERMAN, Double.valueOf(1.0));

		field.type("abc");

		assertTrue(model(field).hasError());
		assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());
	}

	/**
	 * A number followed by anything else is rejected: the whole text must be the number.
	 */
	public void testTrailingTextIsRejected() {
		NumberControl field = control(GERMAN, Double.valueOf(1.0));

		field.type("12,5 kg");

		assertTrue(model(field).hasError());
		assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());
	}

	/**
	 * Clearing the field clears the value and any error the previous input left.
	 */
	public void testClearedValue() {
		NumberControl field = control(GERMAN, Double.valueOf(1.0));
		field.type("abc");
		assertTrue(model(field).hasError());

		field.type("");

		assertNull(field.getFieldModel().getValue());
		assertFalse(model(field).hasError());
	}

	/**
	 * A whole-number format never produces a fractional value: a typed fraction is not a number in
	 * it.
	 */
	public void testWholeNumberFormat() {
		NumberControl field = control(GERMAN_INTEGER, null);

		field.type("1.234");
		assertEquals(Long.valueOf(1234), field.getFieldModel().getValue());

		field.type("12,5");
		assertTrue(model(field).hasError());
		assertEquals(Long.valueOf(1234), field.getFieldModel().getValue());
	}

	/**
	 * The applied value is echoed back in the format the field writes, so the input shows the
	 * number the way it is stored.
	 */
	public void testAppliedValueIsEchoedFormatted() {
		NumberControl field = control(GERMAN, null);

		field.type("12,5");

		assertEquals("12,5", field.state());
	}

	/**
	 * A format that writes words rather than digits governs the field just the same: a duration is a
	 * number of milliseconds, displayed and entered as the text its format reads.
	 */
	public void testFormatWritingWords() {
		NumberControl field = control(DurationFormat.INSTANCE, Long.valueOf(NINETY_MINUTES));
		assertEquals("1h 30min", field.state());

		field.type("45min");
		assertEquals(Long.valueOf(2700000L), field.getFieldModel().getValue());
		assertFalse(model(field).hasError());

		field.type("abc");
		assertTrue("Text the format does not read is not a value.", model(field).hasError());
		assertEquals(Long.valueOf(2700000L), field.getFieldModel().getValue());
	}

	/**
	 * The on-screen keyboard the client asks for follows the field's format.
	 */
	public void testInputMode() {
		assertEquals(InputMode.DECIMAL.protocolName(), control(GERMAN, null).inputMode());
		assertEquals(InputMode.NUMERIC.protocolName(), control(GERMAN_INTEGER, null).inputMode());
		assertEquals("A duration is typed as words, so the full keyboard is needed.",
			InputMode.TEXT.protocolName(), control(DurationFormat.INSTANCE, null).inputMode());
	}

	/**
	 * A unit given to the field is handed to the client.
	 */
	public void testUnitInState() {
		assertEquals("min", control(GERMAN, null, "min").unit());
	}

	/**
	 * A field without a unit, or with an empty one, hands no unit to the client.
	 */
	public void testNoUnit() {
		assertNull(control(GERMAN, null).unit());
		assertNull(control(GERMAN, null, null).unit());
		assertNull(control(GERMAN, null, "").unit());
		assertNull(control(GERMAN, null, "").getUnit());
	}

	/**
	 * Setting the unit updates the state the client is handed, and an empty unit removes it.
	 */
	public void testSetUnit() {
		NumberControl field = control(GERMAN, null);

		field.setUnit("kg");
		assertEquals("kg", field.unit());
		assertEquals("kg", field.getUnit());

		field.setUnit("");
		assertNull(field.unit());
		assertNull(field.getUnit());
	}

	/**
	 * The unit is display only: the typed number is read without it, and the value text does not
	 * contain it.
	 */
	public void testUnitIsNotParsed() {
		NumberControl field = control(GERMAN, null, "min");

		field.type("45");

		assertEquals(Long.valueOf(45), field.getFieldModel().getValue());
		assertFalse(model(field).hasError());
		assertEquals("45", field.state());
	}

	/**
	 * Only a field with an explicit debounce asks its client for the number typed so far, and only as
	 * long as it has one. The value of the finished edit is held back in any case.
	 */
	public void testDebounceAsksForTypedValues() {
		NumberControl field = control(GERMAN, null);
		assertFalse(field.sendsWhileTyping());

		field.setDebounce(Long.valueOf(300));
		assertTrue(field.sendsWhileTyping());
		assertTrue(field.sendsOnBlur());

		field.setDebounce(null);
		assertFalse(field.sendsWhileTyping());
		assertTrue(field.sendsOnBlur());
	}

	/**
	 * A number typed so far is stored without sending a text back. The finished edit of the same text
	 * then sends the text the field writes.
	 */
	public void testNumberTypedSoFarIsStored() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, germanMoney(), Double.valueOf(1.0));

		field.typeSoFar("12,5");
		assertEquals(Double.valueOf(12.5), field.getFieldModel().getValue());
		assertEquals("The state of the server holds the text of the value.", "12,50", field.state());
		assertEquals("The text being typed is not touched.", List.of(), queue.values());

		field.type("12,5");
		assertEquals(Double.valueOf(12.5), field.getFieldModel().getValue());
		assertEquals(List.of("\"12,50\""), queue.values());
	}

	/**
	 * Each text on the way to a number means what the format reads in it: a trailing decimal separator
	 * the number before it, a grouping separator nothing at all.
	 */
	public void testPartsOfANumberFollowTheFormat() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, germanMoney(), null);

		field.typeSoFar("12,");
		assertEquals(Double.valueOf(12), asDouble(field));
		field.typeSoFar("1.5");
		assertEquals(Double.valueOf(15), asDouble(field));
		field.typeSoFar("1.500");
		assertEquals(Double.valueOf(1500), asDouble(field));
		assertEquals(List.of(), queue.values());
	}

	/**
	 * A text that is no number yet leaves the value as it is, without an error. Only the finished edit
	 * rejects it.
	 */
	public void testUnreadableTextIsNoErrorWhileTyping() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, germanMoney(), Double.valueOf(1.0));

		field.typeSoFar("-");
		assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());
		assertFalse(model(field).hasError());
		assertNull(model(field).getRejectedInput());
		assertEquals("Nothing is sent.", List.of(), queue.events());

		field.type("-");
		assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());
		assertTrue(model(field).hasError());
	}

	/**
	 * An empty text typed so far means no value.
	 */
	public void testEmptyTextWhileTyping() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, germanMoney(), Double.valueOf(1.0));

		field.typeSoFar("");

		assertNull(field.getFieldModel().getValue());
		assertFalse(model(field).hasError());
		assertEquals(List.of(), queue.values());
	}

	/**
	 * A number typed so far replaces an input rejected before and its error, without touching the text.
	 */
	public void testNumberTypedSoFarEndsARejection() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, germanMoney(), Double.valueOf(1.0));
		field.type("abc");
		assertTrue(model(field).hasError());
		queue.clear();

		field.typeSoFar("7");

		assertEquals(Double.valueOf(7), asDouble(field));
		assertFalse(model(field).hasError());
		assertNull(model(field).getRejectedInput());
		assertEquals("7,00", field.state());
		assertEquals(List.of(), queue.values());
	}

	/**
	 * A field that is not editable takes no number typed so far: the one of a client lagging behind is
	 * dropped, a headless one is refused.
	 */
	public void testTypedValueNeedsAnEditableField() {
		NumberControl field = control(GERMAN, Double.valueOf(1.0));
		model(field).setEditable(false);

		field.typeSoFar("2");
		assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());

		try {
			field.executeCommand(ReactFormFieldControl.CMD_VALUE_TYPED, Map.of(FieldValueArguments.VALUE, "2"));
			fail("Refused, since the field takes no input.");
		} catch (TopLogicException expected) {
			assertEquals(Double.valueOf(1.0), field.getFieldModel().getValue());
		}
	}

	/**
	 * A value the model computes from the number typed so far is sent to the client.
	 */
	public void testValueComputedWhileTypingIsSent() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		AbstractFieldModel model = replacing(Double.valueOf(100),
			value -> value instanceof Number number && number.doubleValue() > 100 ? Double.valueOf(100) : value);
		NumberControl field = displayedModel(queue, germanMoney(), model);

		field.typeSoFar("50");
		assertEquals(List.of(), queue.values());

		field.typeSoFar("500");
		assertEquals(Double.valueOf(100), model.getValue());
		List<String> values = queue.values();
		assertEquals("\"100,00\"", values.get(values.size() - 1));
	}

	/**
	 * A duration follows the typing the same way: a unit that is not complete yet leaves the value as
	 * it is.
	 */
	public void testDurationTypedSoFar() throws IOException {
		CapturingQueue queue = new CapturingQueue();
		NumberControl field = displayed(queue, DurationFormat.INSTANCE, Long.valueOf(NINETY_MINUTES));

		field.typeSoFar("60min");
		assertEquals(Long.valueOf(3600000L), field.getFieldModel().getValue());
		assertEquals(List.of(), queue.values());

		field.typeSoFar("60mi");
		assertEquals(Long.valueOf(3600000L), field.getFieldModel().getValue());
		assertFalse(model(field).hasError());

		field.type("60min");
		assertEquals(List.of("\"1h\""), queue.values());

		field.typeSoFar("");
		assertNull(field.getFieldModel().getValue());

		field.type("60mi");
		assertTrue(model(field).hasError());

		model(field).setEditable(false);
		field.typeSoFar("5min");
		assertNull(field.getFieldModel().getValue());
	}

	/**
	 * The number typed so far finishes no edit and is no step of a script.
	 */
	public void testTypedValueIsNoFinishedEdit() {
		NumberControl field = control(GERMAN, null);
		List<Object> reported = new ArrayList<>();
		field.setCommitListener(reported::add);
		field.setSubmitListener(reported::add);

		field.typeSoFar("12");

		assertEquals(List.of(), reported);
		assertFalse(field.isRecordable(ReactFormFieldControl.CMD_VALUE_TYPED));
		assertTrue(field.isRecordable(ReactFormFieldControl.CMD_VALUE_CHANGED));
		assertFalse(field.scriptingCommands().contains(ReactFormFieldControl.CMD_VALUE_TYPED));
	}

	private static Double asDouble(NumberControl field) {
		return Double.valueOf(((Number) field.getFieldModel().getValue()).doubleValue());
	}

	private static DecimalFormat germanMoney() {
		return new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.GERMANY));
	}

	/** A model holding what the given function makes of each value it is given. */
	private static AbstractFieldModel replacing(Object value, UnaryOperator<Object> replacement) {
		AbstractFieldModel result = new AbstractFieldModel(value);
		result.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				source.setValue(replacement.apply(newValue));
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Replaces values only.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// Replaces values only.
			}
		});
		return result;
	}

	private static NumberControl displayed(CapturingQueue queue, Format format, Object value) throws IOException {
		return displayedModel(queue, format, new AbstractFieldModel(value));
	}

	/** A field with a debounce whose state changes are sent to the given queue. */
	private static NumberControl displayedModel(CapturingQueue queue, Format format, AbstractFieldModel model)
			throws IOException {
		NumberControl result = new NumberControl(
			new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")), model, format);
		result.setDebounce(Long.valueOf(300));
		result.write(new TagWriter());
		queue.clear();
		return result;
	}

	private static AbstractFieldModel model(NumberControl field) {
		return (AbstractFieldModel) field.getFieldModel();
	}

	private static NumberControl control(Format format, Object value) {
		return new NumberControl(context(), new AbstractFieldModel(value), format);
	}

	private static NumberControl control(Format format, Object value, String unit) {
		return new NumberControl(context(), new AbstractFieldModel(value), format, unit);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A {@link ReactNumberInputControl} exposing its server-side value state for assertions.
	 */
	private static final class NumberControl extends ReactNumberInputControl {

		NumberControl(ReactContext context, FieldModel model, Format format) {
			super(context, model, format);
		}

		NumberControl(ReactContext context, FieldModel model, Format format, String unit) {
			super(context, model, format, unit);
		}

		Object unit() {
			return getState(NumberInputState.UNIT__PROP);
		}

		Object state() {
			return getState(FieldState.VALUE__PROP);
		}

		Object inputMode() {
			return getState(NumberInputState.INPUT_MODE__PROP);
		}

		boolean sendsWhileTyping() {
			return Boolean.TRUE.equals(getState(TypingFieldState.SEND_WHILE_TYPING__PROP));
		}

		boolean sendsOnBlur() {
			return Boolean.TRUE.equals(getState(TypingFieldState.SEND_VALUE_ON_BLUR__PROP));
		}

		void typeSoFar(String text) {
			executeClientCommand(ReactFormFieldControl.CMD_VALUE_TYPED,
				Map.of(FieldValueArguments.VALUE, text));
		}

		void type(String text) {
			executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
				Map.of(FieldValueArguments.VALUE, text));
		}
	}

	/**
	 * An {@link SSEUpdateQueue} keeping the events instead of sending them.
	 */
	private static final class CapturingQueue extends SSEUpdateQueue {

		private final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
		}

		List<SSEEvent> events() {
			return _events;
		}

		/** The values sent since the last call, as JSON. */
		List<String> values() {
			String key = "\"" + FieldState.VALUE__PROP + "\":";
			List<String> result = _events.stream()
				.filter(PatchEvent.class::isInstance)
				.map(event -> ((PatchEvent) event).getPatch())
				.filter(patch -> patch.contains(key))
				.map(patch -> patch.substring(patch.indexOf(key) + key.length()).replaceAll("^(\"[^\"]*\"|null).*", "$1"))
				.toList();
			clear();
			return result;
		}

		void clear() {
			_events.clear();
		}
	}

	/**
	 * The test suite, started with the resource bundles a rejected input needs for its message.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactNumberInputControl.class, ResourcesModule.Module.INSTANCE));
	}

}
