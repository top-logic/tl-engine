/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import org.w3c.dom.Element;

import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.model.BooleanField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.scripting.action.ApplicationAction;

/**
 * Tests the option for no value of a {@link BooleanChoiceControl}.
 */
@SuppressWarnings("javadoc")
public class TestBooleanChoiceControl extends AbstractRadioGroupTest {

	/** The call of the client-side handler: element, control ID, value, optional wait flag. */
	private static final Pattern HANDLER = Pattern.compile("handleClick\\(this,[^,]+,(null|true|false)[,)]");

	private BooleanField _field;

	private BooleanChoiceControl _control;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_field = FormFactory.newBooleanField("field");
		_control = new BooleanChoiceControl(_field);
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
		Matcher matcher = HANDLER.matcher(input.getAttribute("onclick"));
		assertTrue(matcher.find());
		String value = matcher.group(1);
		return "null".equals(value) ? null : Boolean.valueOf(value);
	}

	public void testNoInheritedValue() {
		assertLabels(yes(), no());
		assertChecked(no());
	}

	public void testNoInheritedValueResetable() {
		_control.setResetable(true);
		assertLabels(none(), yes(), no());
		assertChecked(none());
	}

	public void testInheritedValue() {
		_field.setPlaceholder(true);
		assertLabels(inherited(yes()), yes(), no());
		assertChecked(inherited(yes()));

		_field.setPlaceholder(false);
		assertLabels(inherited(no()), yes(), no());
		assertChecked(inherited(no()));

		_field.setValue(true);
		assertChecked(yes());

		_field.setValue(false);
		assertChecked(no());
	}

	public void testInheritedValueResetable() {
		_control.setResetable(true);
		_field.setPlaceholder(true);
		assertLabels(inherited(yes()), yes(), no());
		assertChecked(inherited(yes()));
	}

	/** The labels of the control are also used for the inherited value. */
	public void testCustomLabels() {
		_control.setResetable(true);
		_control.setTrueLabelKey(I18NConstants.RED_COMPONENT);
		_control.setFalseLabelKey(I18NConstants.GREEN_COMPONENT);
		_control.setNoneLabelKey(I18NConstants.BLUE_COMPONENT);
		assertLabels(text(I18NConstants.BLUE_COMPONENT), text(I18NConstants.RED_COMPONENT),
			text(I18NConstants.GREEN_COMPONENT));

		_field.setPlaceholder(true);
		assertLabels(inherited(text(I18NConstants.RED_COMPONENT)), text(I18NConstants.RED_COMPONENT),
			text(I18NConstants.GREEN_COMPONENT));
	}

	public void testMandatory() {
		_field.setMandatory(true);
		_field.setPlaceholder(true);
		assertLabels(yes(), no());
		assertChecked();
	}

	public void testChooseNoValue() {
		_field.setPlaceholder(true);
		_field.setValue(false);

		choose(inherited(yes()));
		assertTrue(_field.hasValue());
		assertNull(_field.getValue());
		assertChecked(inherited(yes()));

		choose(yes());
		assertEquals(true, _field.getValue());
		assertChecked(yes());
	}

	/** Each change of the displayed state of the field updates the display. */
	public void testFieldChanges() {
		choices();

		_field.setPlaceholder(true);
		assertUpdated();
		assertChecked(inherited(yes()));

		_field.setMandatory(true);
		assertUpdated();
		assertLabels(yes(), no());

		_field.setMandatory(false);
		assertUpdated();
		assertLabels(inherited(yes()), yes(), no());

		_field.setPlaceholder(null);
		assertUpdated();
		assertLabels(yes(), no());
		assertChecked(no());
	}

	public void testRecordAndReplay() {
		initRecording();
		_field.setPlaceholder(true);
		_field.setValue(false);

		ApplicationAction action = recordChoice(inherited(yes()));

		_field.setValue(false);
		replay(action);
		assertNull(_field.getValue());
		assertChecked(inherited(yes()));
	}

	private static String yes() {
		return text(I18NConstants.TRUE_LABEL);
	}

	private static String no() {
		return text(I18NConstants.FALSE_LABEL);
	}

	private static String none() {
		return text(I18NConstants.NONE_LABEL);
	}

	public static Test suite() {
		return radioGroupSuite(TestBooleanChoiceControl.class);
	}

}
