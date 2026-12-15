/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.layout.TestControl;

import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.SelectFieldUtils;

/**
 * Tests the display of the inherited value in a {@link DropDownControl}.
 */
@SuppressWarnings("javadoc")
public class TestDropDownControl extends TestControl {

	private static final String A = "a";

	private static final String B = "b";

	/** Accepts nothing but the options, as label providers of an application do. */
	private static final LabelProvider LABELS = option -> "Label " + ((String) option);

	private SelectField _field;

	private DropDownControl _control;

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

	private void display(boolean multiple) {
		_field = FormFactory.newSelectField("field", List.of(A, B), multiple, false);
		_field.setOptionLabelProvider(LABELS);
		_control = new DropDownControl(_field);
	}

	public void testInheritedValue() {
		assertEquals(emptyLabel(), displayed());

		_field.setPlaceholder(List.of(B));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals("Label b", displayed());

		_field.setAsSingleSelection(A);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals("Label a", displayed());

		_field.setAsSelection(List.of());
		assertEquals("Label b", displayed());

		_field.setPlaceholder(List.of());
		assertEquals(emptyLabel(), displayed());
	}

	public void testInheritedValues() {
		display(true);
		assertEquals(emptyLabel(), displayed());

		_field.setPlaceholder(List.of(A, B));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		String inherited = displayed();
		assertContains("Label a", inherited);
		assertContains("Label b", inherited);

		// The own values are displayed separately.
		_field.setAsSelection(List.of(A));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals(emptyLabel(), displayed());

		_field.setAsSelection(List.of());
		assertEquals(inherited, displayed());
	}

	public void testChooseNoValue() {
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		assertTrue(executeControlCommand(_control, DropDownControl.DropDownItemSelected.COMMAND_ID,
			Map.of("itemID", firstItemId())).isSuccess());
		assertEquals(List.of(), _field.getSelection());
		assertEquals("Label b", displayed());
	}

	private String emptyLabel() {
		return SelectFieldUtils.getEmptySelectionLabel(_field);
	}

	/** The text displayed while the list of options is closed. */
	private String displayed() {
		Element button = (Element) document().getElementsByTagName("button").item(0);
		return button.getTextContent().trim();
	}

	private String firstItemId() {
		NodeList spans = document().getElementsByTagName("span");
		for (int n = 0; n < spans.getLength(); n++) {
			Element span = (Element) spans.item(n);
			if (span.getAttribute("class").startsWith("ddwttItem ")) {
				return span.getAttribute("id");
			}
		}
		throw fail("No items.", null);
	}

	private Element document() {
		return getControlDocument(_control).getDocumentElement();
	}

	public static Test suite() {
		return TestControl.suite(TestDropDownControl.class);
	}

}
