/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.col.Equality;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.model.BooleanField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.SelectFieldUtils;
import com.top_logic.layout.provider.BooleanLabelProvider;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.Resources;

/**
 * Tests the display of the inherited value in a {@link DropDownControl}.
 */
@SuppressWarnings("javadoc")
public class TestDropDownControl extends TestControl {

	private static final String A = "a";

	private static final String B = "b";

	/** Accepts nothing but the options, as label providers of an application do. */
	private static final LabelProvider LABELS = option -> "Label " + ((String) option);

	private static final String FIELD_TOOLTIP = "Text of the <b>field</b>";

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
		assertTrue(displaysPlaceholder());

		_field.setAsSingleSelection(A);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals("Label a", displayed());
		assertFalse(displaysPlaceholder());

		_field.setAsSelection(List.of());
		assertEquals("Label b", displayed());
		assertTrue(displaysPlaceholder());

		_field.setPlaceholder(List.of());
		assertEquals(emptyLabel(), displayed());
		assertFalse(displaysPlaceholder());
	}

	public void testInheritedValues() {
		display(true);
		assertEquals(emptyLabel(), displayed());

		_field.setPlaceholder(List.of(A, B));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		String inherited = displayed();
		assertContains("Label a", inherited);
		assertContains("Label b", inherited);
		assertTrue(displaysPlaceholder());

		// The own values are displayed separately.
		_field.setAsSelection(List.of(A));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals(emptyLabel(), displayed());
		assertFalse(displaysPlaceholder());

		_field.setAsSelection(List.of());
		assertEquals(inherited, displayed());
	}

	public void testTooltip() {
		assertNotDescribed(button());

		_field.setPlaceholder(List.of(B));
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertDescribed("Label b", button());
		assertDescribed("Label b", items().get(0));
		assertNotDescribed(items().get(1));

		_field.setTooltip(FIELD_TOOLTIP);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertDescribed("Label b", button());
		assertContains(FIELD_TOOLTIP, tooltip(button()));

		_field.setAsSingleSelection(A);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertNotDescribed(button());
		assertContains("Label a", tooltip(button()));

		_field.setAsSelection(List.of());
		_field.setPlaceholder(null);
		assertNotDescribed(button());
		assertNotDescribed(items().get(0));
	}

	public void testTooltipOfInheritedValues() {
		display(true);
		_field.setPlaceholder(List.of(A, B));
		assertDescribed(SelectFieldUtils.getPlaceholderLabel(_field), button());

		_field.setAsSelection(List.of(A));
		assertNotDescribed(button());
	}

	public void testTooltipWhileDisabled() {
		_field.setTooltip(FIELD_TOOLTIP);
		_field.setAsSingleSelection(A);
		assertContains("Label a", tooltip(button()));
		assertNoTooltip(root());

		_field.setDisabled(true);
		assertRepainted();
		assertNotDescribed(root());
		assertContains("Label a", tooltip(root()));
		assertNoTooltip(button());

		_field.setValueInherited(true);
		assertRepainted();
		assertDescribed("Label a", root());
		assertContains(FIELD_TOOLTIP, tooltip(root()));
		assertNoTooltip(button());

		_field.setAsSingleSelection(B);
		assertRepainted();
		assertDescribed("Label b", root());

		_field.setTooltip((String) null);
		assertRepainted();
		assertFalse(tooltip(root()).contains(FIELD_TOOLTIP));

		_field.setValueInherited(false);
		_field.setDisabled(false);
		assertRepainted();
		assertNoTooltip(root());
		assertContains("Label b", tooltip(button()));
	}

	public void testTooltipOfInheritedValuesWhileDisabled() {
		display(true);
		_field.setAsSelection(List.of(A, B));
		_field.setDisabled(true);
		assertNoTooltip(root());

		_field.setValueInherited(true);
		assertRepainted();
		assertDescribed(SelectFieldUtils.getValueLabel(_field, List.of(A, B)), root());
		assertNoTooltip(button());
	}

	/** A partial update does not change the attributes of the top-level element. */
	private void assertRepainted() {
		assertTrue("Top-level element is not updated.", _control.isRepaintRequested());
	}

	private static void assertNoTooltip(Element element) {
		assertNotDescribed(element);
		assertFalse(element.hasAttribute(HTMLConstants.TL_TOOLTIP_ATTR));
	}

	private static void assertDescribed(String label, Element element) {
		String inherited = Resources.getInstance().getString(I18NConstants.VALUE_INHERITED__VALUE.fill(label));
		assertEquals(inherited, element.getAttribute(HTMLConstants.ARIA_DESCRIPTION_ATTR));
		assertContains(inherited, tooltip(element));
	}

	private static void assertNotDescribed(Element element) {
		assertFalse(element.hasAttribute(HTMLConstants.ARIA_DESCRIPTION_ATTR));
	}

	private static String tooltip(Element element) {
		return element.getAttribute(HTMLConstants.TL_TOOLTIP_ATTR);
	}

	public void testChooseNoValue() {
		_field.setPlaceholder(List.of(B));
		_field.setAsSingleSelection(A);

		assertTrue(executeControlCommand(_control, DropDownControl.DropDownItemSelected.COMMAND_ID,
			Map.of("itemID", firstItemId())).isSuccess());
		assertEquals(List.of(), _field.getSelection());
		assertEquals("Label b", displayed());
	}

	/** Without an empty entry, there would be no way back to the inherited value. */
	public void testBooleanWithoutEmptyEntry() {
		BooleanField field = FormFactory.newBooleanField("field");
		SelectFieldUtils.setOptions(field, List.of(true, false));
		SelectFieldUtils.setOptionLabelProvider(field, BooleanLabelProvider.INSTANCE);
		SelectFieldUtils.setOptionComparator(field, Equality.INSTANCE);
		String yes = BooleanLabelProvider.INSTANCE.getLabel(true);
		String no = BooleanLabelProvider.INSTANCE.getLabel(false);
		String empty = SelectFieldUtils.getEmptySelectionLabel(field);

		_control = new DropDownControl(field, true);
		assertEquals(List.of(yes, no), itemLabels());

		field.setPlaceholder(true);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals(List.of(empty, yes, no), itemLabels());
		assertEquals(yes, displayed());
		assertDescribed(yes, button());
		assertDescribed(yes, items().get(0));

		field.setValue(false);
		assertEquals(no, displayed());
		assertNotDescribed(button());
		assertTrue(executeControlCommand(_control, DropDownControl.DropDownItemSelected.COMMAND_ID,
			Map.of("itemID", firstItemId())).isSuccess());
		assertNull(field.getValue());
		assertEquals(yes, displayed());

		field.setMandatory(true);
		assertTrue("Change is not displayed.", hasUpdates(_control));
		assertEquals(List.of(yes, no), itemLabels());
	}

	private String emptyLabel() {
		return SelectFieldUtils.getEmptySelectionLabel(_field);
	}

	/** The text displayed while the list of options is closed. */
	private String displayed() {
		return button().getTextContent().trim();
	}

	/** Whether the {@link #displayed()} text has the look of a placeholder. */
	private boolean displaysPlaceholder() {
		NodeList spans = button().getElementsByTagName("span");
		for (int n = 0; n < spans.getLength(); n++) {
			if (List.of(((Element) spans.item(n)).getAttribute("class").split(" ")).contains("ddwttPlaceholder")) {
				return true;
			}
		}
		return false;
	}

	private Element button() {
		return (Element) document().getElementsByTagName("button").item(0);
	}

	/** The element surrounding the button, which receives the mouse while the button is disabled. */
	private Element root() {
		return (Element) button().getParentNode();
	}

	private String firstItemId() {
		return items().get(0).getAttribute("id");
	}

	private List<String> itemLabels() {
		return items().stream().map(item -> item.getTextContent().trim()).toList();
	}

	private List<Element> items() {
		List<Element> result = new ArrayList<>();
		NodeList spans = document().getElementsByTagName("span");
		for (int n = 0; n < spans.getLength(); n++) {
			Element span = (Element) spans.item(n);
			if (span.getAttribute("class").startsWith("ddwttItem ")) {
				result.add(span);
			}
		}
		return result;
	}

	private Element document() {
		return getControlDocument(_control).getDocumentElement();
	}

	public static Test suite() {
		return TestControl.suite(TestDropDownControl.class);
	}

}
