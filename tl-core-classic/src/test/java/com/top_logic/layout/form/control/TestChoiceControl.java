/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.List;
import java.util.Set;

import junit.framework.Test;

import org.w3c.dom.Element;

import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.scripting.action.ApplicationAction;

/**
 * Tests the option for no value of a {@link ChoiceControl}.
 */
@SuppressWarnings("javadoc")
public class TestChoiceControl extends AbstractRadioGroupTest {

	private static final String A = "a";

	private static final String B = "b";

	private static final List<String> OPTIONS = List.of(A, B);

	/** Accepts nothing but the options, as label providers of an application do. */
	private static final LabelProvider LABELS = option -> "Label " + ((String) option);

	private SelectField _field;

	private ChoiceControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		display(false);
	}

	@Override
	protected void tearDown() throws Exception {
		_field = null;
		_control = null;
		super.tearDown();
	}

	@Override
	protected AbstractFormFieldControlBase control() {
		return _control;
	}

	@Override
	protected Object clientValue(Element input) {
		return List.of(input.getAttribute("value"));
	}

	private void display(boolean multiple) {
		_field = FormFactory.newSelectField("field", OPTIONS, multiple, false);
		_field.setOptionLabelProvider(LABELS);
		_control = new ChoiceControl(_field);
	}

	public void testNoValue() {
		assertLabels(noValue(), "Label a", "Label b");
		assertChecked(noValue());

		_field.setAsSingleSelection(B);
		assertLabels(noValue(), "Label a", "Label b");
		assertChecked("Label b");
	}

	public void testInheritedValue() {
		_field.setPlaceholder(List.of(B));
		assertLabels(inherited("Label b"), "Label a", "Label b");
		assertChecked(inherited("Label b"));

		_field.setAsSingleSelection(A);
		assertLabels(inherited("Label b"), "Label a", "Label b");
		assertChecked("Label a");
	}

	/** A placeholder without a value is not inherited. */
	public void testEmptyPlaceholder() {
		_field.setPlaceholder(List.of());
		assertLabels(noValue(), "Label a", "Label b");
	}

	public void testMandatory() {
		_field.setMandatory(true);
		_field.setPlaceholder(List.of(B));
		assertLabels("Label a", "Label b");
		assertChecked();
	}

	public void testMultiple() {
		display(true);
		_field.setPlaceholder(List.of(B));
		assertLabels("Label a", "Label b");
		assertChecked();
	}

	public void testChooseNoValue() {
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		choose(inherited("Label b"));
		assertEquals(List.of(), _field.getSelection());
		assertTrue(_field.hasValue());
		assertChecked(inherited("Label b"));

		choose("Label b");
		assertEquals(List.of(B), _field.getSelection());
		assertChecked("Label b");
	}

	/** Each change of the displayed state of the field updates the display. */
	public void testFieldChanges() {
		choices();

		_field.setPlaceholder(List.of(A));
		assertUpdated();
		assertLabels(inherited("Label a"), "Label a", "Label b");

		_field.setPlaceholder(null);
		assertUpdated();
		assertLabels(noValue(), "Label a", "Label b");

		_field.setMandatory(true);
		assertUpdated();
		assertLabels("Label a", "Label b");

		_field.setMandatory(false);
		assertUpdated();
		assertLabels(noValue(), "Label a", "Label b");

		_field.setAsSingleSelection(A);
		assertUpdated();
		assertChecked("Label a");

		_field.setAsSelection(List.of());
		assertUpdated();
		assertChecked(noValue());

		_field.setOptions(List.of(B));
		assertUpdated();
		assertLabels(noValue(), "Label b");

		_field.setDisabled(true);
		assertUpdated();
		assertTrue(choices().stream().allMatch(Choice::disabled));

		_field.setDisabled(false);
		assertUpdated();
		assertFalse(choices().stream().anyMatch(Choice::disabled));

		_field.setImmutable(true);
		assertUpdated();
		assertLabels();

		_field.setImmutable(false);
		assertUpdated();
		assertLabels(noValue(), "Label b");
	}

	/** A fixed option must not be deselected by choosing no value. */
	public void testFixedSelection() {
		_field.setFixedOptions(Set.of(A));
		assertFalse(choice(noValue()).disabled());

		display(false);
		_field.setAsSingleSelection(A);
		_field.setFixedOptions(Set.of(A));
		assertTrue(choice(noValue()).disabled());
	}

	public void testRecordAndReplay() {
		initRecording();
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		ApplicationAction action = recordChoice(inherited("Label b"));

		_field.setAsSingleSelection(A);
		replay(action);
		assertEquals(List.of(), _field.getSelection());
		assertChecked(inherited("Label b"));
	}

	private static String noValue() {
		return text(I18NConstants.VALUE_NONE);
	}

	public static Test suite() {
		return radioGroupSuite(TestChoiceControl.class);
	}

}
