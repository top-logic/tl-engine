/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl.Kind;
import com.top_logic.layout.react.control.select.EnterTextArguments;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that an input a field has rejected is held by the {@link FieldModel} together with its
 * error: the state of the control that received it and of every control created for the field later
 * shows what the user entered, until the input is corrected or given up.
 */
public class TestRejectedInput extends TestCase {

	private static final String NO_NUMBER = "abc";

	private static final NumberFormat FORMAT = NumberFormat.getInstance(Locale.GERMANY);

	/** A text that is no number stays in the number field. */
	public void testNumber() {
		AbstractFieldModel model = new AbstractFieldModel(Double.valueOf(19.5));
		assertRejected(model, () -> new ReactNumberInputControl(context(), model, FORMAT), NO_NUMBER, "19,5", "7");
		assertEquals(Long.valueOf(7), model.getValue());
	}

	/** A text that is no date stays in the date field. */
	public void testDate() {
		AbstractFieldModel model = new AbstractFieldModel(new Date(0));
		assertRejected(model, () -> new ReactDatePickerControl(context(), model, Kind.DATE,
			new SimpleDateFormat("dd.MM.yyyy")), "someday", null, "2026-12-14");
	}

	/** A text that is no address stays in the field for an URL. */
	public void testUrl() {
		AbstractFieldModel model = new AbstractFieldModel("https://example.com/");
		assertRejected(model, () -> {
			ReactTextInputControl result = new ReactTextInputControl(context(), model);
			result.setInputType(InputType.URL);
			return result;
		}, "example", "https://example.com/", "https://example.org/");
	}

	/** An input a field model rejects by itself when it is set stays in a plain text field. */
	public void testRejectedByModel() {
		AbstractFieldModel model = new AbstractFieldModel("a") {
			@Override
			public void setValue(Object value) {
				if (NO_NUMBER.equals(value)) {
					setError(I18NConstants.ERROR_INVALID_NUMBER__VALUE.fill(value));
				} else {
					setError(null);
					super.setValue(value);
				}
			}
		};
		assertRejected(model, () -> new ReactTextInputControl(context(), model), NO_NUMBER, "a", "b");
	}

	private interface Display {

		ReactFormFieldControl create();
	}

	/**
	 * Enters a text the field rejects and checks the states of the control and of one created anew;
	 * then corrects it, sets another value, withdraws the write right, and drops the input.
	 *
	 * @param initial
	 *        The display of the initial value, {@code null} if not to be checked.
	 */
	private void assertRejected(AbstractFieldModel model, Display display, String rejected, String initial,
			String accepted) {
		Object value = model.getValue();
		ReactFormFieldControl control = display.create();
		String initialShown = String.valueOf(state(control, FieldState.VALUE__PROP));
		if (initial != null) {
			assertEquals(initial, initialShown);
		}

		enter(control, rejected);
		assertEquals(value, model.getValue());
		assertNotNull(model.getInputError());
		assertTrue(model.isDirty());
		assertShows(control, rejected);
		ReactFormFieldControl rebuilt = display.create();
		assertShows(rebuilt, rejected);

		// The controls of a field that is not edited show its value.
		model.setEditable(false);
		assertEquals(initialShown, state(rebuilt, FieldState.VALUE__PROP));
		assertEquals(initialShown, state(display.create(), FieldState.VALUE__PROP));
		model.setEditable(true);
		assertShows(rebuilt, rejected);

		// Correcting the input in one control reaches the others.
		enter(rebuilt, accepted);
		assertNull(model.getInputError());
		assertNull(model.getRejectedInput());
		assertFalse(Objects.equals(value, model.getValue()));
		assertFalse(rejected.equals(state(control, FieldState.VALUE__PROP)));
		assertEquals(Boolean.FALSE, state(control, FieldState.HAS_ERROR__PROP));
		assertEquals(state(display.create(), FieldState.VALUE__PROP), state(control, FieldState.VALUE__PROP));

		// A value set by the application replaces the input, and so does giving it up.
		Object corrected = model.getValue();
		enter(control, rejected);
		model.setValue(value);
		assertNull(model.getInputError());
		assertEquals(initialShown, state(control, FieldState.VALUE__PROP));

		enter(control, rejected);
		model.discardRejectedInput();
		assertEquals(initialShown, state(control, FieldState.VALUE__PROP));
		assertFalse(control.stateAsJSON().contains('"' + rejected + '"'));
		assertEquals(Boolean.FALSE, state(control, FieldState.HAS_ERROR__PROP));

		model.setValue(corrected);
	}

	/**
	 * A text refused as free entry of a select stays beside its value, until a text is accepted, an
	 * option is chosen, or the text is emptied.
	 */
	public void testFreeEntry() {
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(1L, List.of(1L, 2L), false);
		ReactDropdownSelectControl control = select(model);

		assertNull(enterText(control, NO_NUMBER));
		assertRefused(model, control);
		assertRefused(model, select(model));

		assertNull(enterText(control, "5"));
		assertAccepted(model, control);
		assertEquals(List.of(5L), model.getValue());

		enterText(control, NO_NUMBER);
		assertNull(enterText(control, " "));
		assertAccepted(model, control);
		assertEquals("The value stays.", List.of(5L), model.getValue());

		enterText(control, NO_NUMBER);
		assertNull(enterText(control, "2"));
		assertAccepted(model, control);
		assertEquals(List.of(2L), model.getValue());

		enterText(control, NO_NUMBER);
		control.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, List.of()));
		assertAccepted(model, control);
		assertTrue(((List<?>) model.getValue()).isEmpty());

		enterText(control, NO_NUMBER);
		control.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, List.of()));
		assertAccepted(model, control);

		enterText(control, NO_NUMBER);
		model.setEditable(false);
		assertNull(state(control, DropdownSelectState.REJECTED_TEXT__PROP));
	}

	private static void assertRefused(AbstractFieldModel model, ReactDropdownSelectControl control) {
		assertNotNull(model.getInputError());
		assertTrue(model.isDirty());
		Map<String, Object> state = control.scriptingScalarState();
		assertEquals(NO_NUMBER, state.get(DropdownSelectState.REJECTED_TEXT__PROP));
		assertEquals(Boolean.TRUE, state.get(FieldState.HAS_ERROR__PROP));
		assertNotNull(state.get(FieldState.ERROR_MESSAGE__PROP));
		assertEquals("The options chosen are still sent.", 1, ((List<?>) state.get(FieldState.VALUE__PROP)).size());
	}

	private static void assertAccepted(AbstractFieldModel model, ReactDropdownSelectControl control) {
		assertNull(model.getInputError());
		Map<String, Object> state = control.scriptingScalarState();
		assertNull(state.get(DropdownSelectState.REJECTED_TEXT__PROP));
		assertEquals(Boolean.FALSE, state.get(FieldState.HAS_ERROR__PROP));
	}

	private static TopLogicException enterText(ReactControl control, String text) {
		return CommandFailures.outcome(
			() -> control.executeCommand(EnterTextArguments.COMMAND, Map.of(EnterTextArguments.TEXT, text)));
	}

	private static ReactDropdownSelectControl select(SimpleSelectFieldModel model) {
		LabelProvider labels = String::valueOf;
		ReactDropdownSelectControl result =
			new ReactDropdownSelectControl(context(), model, labels, null, false);
		result.setFreeEntry(text -> {
			try {
				return Long.valueOf(text);
			} catch (NumberFormatException ex) {
				throw new TopLogicException(I18NConstants.ERROR_INVALID_NUMBER__VALUE.fill(text));
			}
		});
		return result;
	}

	private static void assertShows(ReactFormFieldControl control, String rejected) {
		assertEquals(rejected, state(control, FieldState.VALUE__PROP));
		assertEquals(Boolean.TRUE, state(control, FieldState.HAS_ERROR__PROP));
		assertNotNull(state(control, FieldState.ERROR_MESSAGE__PROP));
		assertTrue("Sent to the client.", control.stateAsJSON().contains('"' + rejected + '"'));
	}

	private static void enter(ReactFormFieldControl control, String text) {
		control.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, text));
	}

	private static Object state(ReactControl control, String property) {
		return control.scriptingScalarState().get(property);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * The test suite, started with the resource bundles a rejected input needs for its message.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestRejectedInput.class, ResourcesModule.Module.INSTANCE));
	}

}
