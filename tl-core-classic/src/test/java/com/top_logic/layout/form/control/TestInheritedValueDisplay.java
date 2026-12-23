/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.io.StringWriter;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import junit.framework.Test;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.basic.AbstractControlBase;
import com.top_logic.layout.form.FormConstants;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.control.IconSelectControl.DefaultBooleanTristateResourceProvider;
import com.top_logic.layout.form.model.BooleanField;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.tag.SelectionTableTag;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.Resources;

/**
 * Tests how {@link CheckboxControl}, {@link IconSelectControl}, {@link SelectTextControl} and the
 * table of a {@link SelectionTableTag} display the inherited value of a field.
 */
@SuppressWarnings("javadoc")
public class TestInheritedValueDisplay extends TestControl {

	private static final String A = "a";

	private static final String B = "b";

	/** Accepts nothing but the options, as label providers of an application do. */
	private static final LabelProvider LABELS = option -> "Label " + ((String) option);

	private static final String FIELD_TOOLTIP = "Text of the <b>field</b>";

	/** Marks the value of a field, see the CSS classes of an attribute with fallback. */
	private static final String MARKING = "tl-info";

	public void testCheckbox() {
		BooleanField field = booleanField();
		CheckboxControl control = new CheckboxControl(field);
		assertNotDescribed(checkbox(control));

		field.setPlaceholder(true);
		assertUpdated(control);
		assertDescribed(yes(), checkbox(control));
		assertFalse(checkbox(control).hasAttribute("checked"));

		// The choice of the user is not mirrored back, but the description must vanish.
		clientValue(control, BooleanField.TRUE_RAW_VALUE);
		assertUpdated(control);
		assertNotDescribed(checkbox(control));
		assertTrue(checkbox(control).hasAttribute("checked"));

		field.setValue(null);
		assertUpdated(control);
		assertDescribed(yes(), checkbox(control));

		field.setValue(false);
		assertUpdated(control);
		assertNotDescribed(checkbox(control));

		field.setValue(null);
		field.setPlaceholder(false);
		assertUpdated(control);
		assertDescribed(no(), checkbox(control));

		field.setPlaceholder(null);
		assertUpdated(control);
		assertNotDescribed(checkbox(control));
	}

	public void testCheckboxWithTooltip() {
		BooleanField field = booleanField();
		field.setPlaceholder(true);
		CheckboxControl control = new CheckboxControl(field);
		checkbox(control);

		field.setTooltip(FIELD_TOOLTIP);
		assertUpdated(control);
		assertDescribed(yes(), checkbox(control));
		assertContains(FIELD_TOOLTIP, tooltip(checkbox(control)));

		field.setValue(true);
		assertUpdated(control);
		assertNotDescribed(checkbox(control));
		assertContains(FIELD_TOOLTIP, tooltip(checkbox(control)));

		field.setTooltip((String) null);
		assertUpdated(control);
		assertFalse(checkbox(control).hasAttribute(HTMLConstants.TL_TOOLTIP_ATTR));
	}

	public void testIconSelect() {
		BooleanField field = booleanField();
		IconSelectControl control =
			new IconSelectControl(field, DefaultBooleanTristateResourceProvider.INSTANCE);
		assertNotDescribed(icon(control, 0));

		field.setPlaceholder(true);
		field.setTooltip(FIELD_TOOLTIP);
		assertUpdated(control);

		// Only the icon for no value is described, which is hidden as soon as there is a value.
		assertVisible(true, icon(control, 0));
		assertDescribed(yes(), icon(control, 0));
		assertContains(FIELD_TOOLTIP, tooltip(icon(control, 0)));
		assertNotDescribed(icon(control, 1));
		assertNotDescribed(icon(control, 2));
		assertContains(FIELD_TOOLTIP, tooltip(icon(control, 1)));
		assertContains(FIELD_TOOLTIP, tooltip(icon(control, 2)));

		field.setValue(false);
		assertVisible(false, icon(control, 0));
		assertVisible(true, icon(control, 2));
		assertNotDescribed(icon(control, 2));

		field.setValue(null);
		field.setPlaceholder(null);
		assertUpdated(control);
		assertNotDescribed(icon(control, 0));
	}

	/** In view mode, the inherited value is the value of the field. */
	public void testCheckboxViewMode() {
		checkCheckboxNotActive(field -> field.setImmutable(true));
	}

	public void testCheckboxDisabled() {
		checkCheckboxNotActive(field -> field.setDisabled(true));
	}

	private void checkCheckboxNotActive(Consumer<FormField> deactivate) {
		BooleanField field = booleanField();
		field.setTooltip(FIELD_TOOLTIP);
		field.setValue(true);
		CheckboxControl control = new CheckboxControl(field);
		assertContains(FIELD_TOOLTIP, tooltip(checkbox(control)));
		assertNoTooltip(root(control));

		deactivate.accept(field);
		assertRepainted(control);
		assertNotDescribed(root(control));
		assertContains(FIELD_TOOLTIP, tooltip(root(control)));
		assertNoTooltip(checkbox(control));

		field.setValueInherited(true);
		assertRepainted(control);
		assertDescribed(yes(), root(control));
		assertContains(FIELD_TOOLTIP, tooltip(root(control)));
		assertNoTooltip(checkbox(control));
		assertTrue(checkbox(control).hasAttribute("checked"));

		field.setValue(false);
		assertRepainted(control);
		assertDescribed(no(), root(control));

		field.setTooltip((String) null);
		assertRepainted(control);
		assertNotContains(FIELD_TOOLTIP, tooltip(root(control)));

		field.setValueInherited(false);
		assertRepainted(control);
		assertNoTooltip(root(control));
	}

	public void testIconSelectViewMode() {
		checkIconSelectNotActive(field -> field.setImmutable(true));
	}

	public void testIconSelectDisabled() {
		checkIconSelectNotActive(field -> field.setDisabled(true));
	}

	private void checkIconSelectNotActive(Consumer<FormField> deactivate) {
		BooleanField field = booleanField();
		field.setTooltip(FIELD_TOOLTIP);
		field.setValue(true);
		IconSelectControl control =
			new IconSelectControl(field, DefaultBooleanTristateResourceProvider.INSTANCE);
		assertNoTooltip(root(control));

		deactivate.accept(field);
		assertRepainted(control);
		assertNotDescribed(root(control));
		assertContains(FIELD_TOOLTIP, tooltip(root(control)));
		assertNoInnerTooltip(control);

		field.setValueInherited(true);
		assertRepainted(control);
		assertDescribed(yes(), root(control));
		assertContains(FIELD_TOOLTIP, tooltip(root(control)));
		assertNoInnerTooltip(control);

		field.setValue(false);
		assertRepainted(control);
		assertDescribed(no(), root(control));

		field.setTooltip((String) null);
		assertRepainted(control);
		assertNotContains(FIELD_TOOLTIP, tooltip(root(control)));

		field.setValueInherited(false);
		assertRepainted(control);
		assertNoTooltip(root(control));
	}

	/**
	 * The stylesheet marks the value of a radio group only in view mode, by the classes of the control
	 * tested here: in edit mode, its labels are options.
	 */
	public void testRadioGroupClasses() {
		SelectField selectField = inForm(FormFactory.newSelectField("field", List.of(A, B), false, false));
		selectField.setOptionLabelProvider(LABELS);
		checkRadioGroupClasses(selectField, new ChoiceControl(selectField), "cChoice");

		BooleanField booleanField = booleanField();
		checkRadioGroupClasses(booleanField, new BooleanChoiceControl(booleanField), "tl-boolean-choice");
	}

	private void checkRadioGroupClasses(FormField field, AbstractFormFieldControl control, String typeClass) {
		field.addCssClass(MARKING);
		List<String> edit = classes(control);
		assertTrue(edit.containsAll(List.of(typeClass, MARKING)));
		assertFalse(edit.contains(FormConstants.IMMUTABLE_CSS_CLASS));

		field.setImmutable(true);
		assertUpdated(control);
		assertTrue(classes(control).containsAll(List.of(typeClass, MARKING, FormConstants.IMMUTABLE_CSS_CLASS)));
	}

	/** A field that is not part of a form has neither resources for its tooltip nor for a caption. */
	public void testFieldOutsideForm() {
		for (boolean immutable : new boolean[] { false, true }) {
			for (String tooltip : new String[] { null, FIELD_TOOLTIP }) {
				CheckboxControl checkbox =
					new CheckboxControl(inheriting(FormFactory.newBooleanField("field"), true, immutable, tooltip));
				Element describedBox = immutable ? root(checkbox) : checkbox(checkbox);
				assertDescribed(yes(), describedBox);
				assertTooltip(tooltip, describedBox);
				assertNoTooltip(immutable ? checkbox(checkbox) : root(checkbox));

				IconSelectControl icon =
					new IconSelectControl(inheriting(FormFactory.newBooleanField("field"), true, immutable, tooltip),
						DefaultBooleanTristateResourceProvider.INSTANCE);
				Element describedIcon = immutable ? root(icon) : icon(icon, 0);
				assertDescribed(yes(), describedIcon);
				assertTooltip(tooltip, describedIcon);
				if (immutable) {
					assertNoInnerTooltip(icon);
				} else {
					assertNoTooltip(root(icon));
				}

				assertContains(yes(), text(new BooleanChoiceControl(
					inheriting(FormFactory.newBooleanField("field"), true, immutable, tooltip))));

				SelectField options = FormFactory.newSelectField("field", List.of(A, B), false, false);
				options.setOptionLabelProvider(LABELS);
				assertContains("Label b", text(new ChoiceControl(
					inheriting(options, List.of(B), immutable, tooltip))));
			}
		}
	}

	/** In view mode, the inherited value is the value of the field, the placeholder otherwise. */
	private static <T extends FormField> T inheriting(T field, Object inherited, boolean immutable, String tooltip) {
		field.setTooltip(tooltip);
		if (immutable) {
			field.setImmutable(true);
			field.setValue(inherited);
			field.setValueInherited(true);
		} else {
			field.setPlaceholder(inherited);
		}
		return field;
	}

	private static void assertTooltip(String expected, Element element) {
		if (expected != null) {
			assertContains(expected, tooltip(element));
		}
	}

	public void testSelectText() {
		SelectField field = selectField();
		SelectTextControl control = new SelectTextControl(field);
		assertEquals("", text(control));

		field.setPlaceholder(List.of(A, B));
		assertUpdated(control);
		assertContains("Label a", text(control));
		assertContains("Label b", text(control));

		field.setAsSelection(List.of(B));
		assertUpdated(control);
		assertEquals("Label b", text(control));

		// Removing the last option shows the inherited value again.
		assertTrue(executeControlCommand(control, "clearSelection", Map.of("option", field.getOptionID(B)))
			.isSuccess());
		assertEquals(List.of(), field.getSelection());
		StringWriter updates = new StringWriter();
		revalidate(control, updates);
		assertContains("Label a", updates.toString());
		assertContains("Label a", text(control));

		field.setPlaceholder(null);
		assertEquals("", text(control));
	}

	public void testTable() {
		SelectField field = selectField();
		AbstractControlBase control = (AbstractControlBase) new SelectionTableTag().createControl(field);
		assertNotContains(inherited(""), writeControl(control));

		field.setPlaceholder(List.of(A, B));
		assertUpdated(control);
		String table = writeControl(control);
		assertContains(inherited("Label a"), table);
		assertContains("Label b", table);

		field.setAsSelection(List.of(B));
		assertNotContains(inherited(""), writeControl(control));

		field.setAsSelection(List.of());
		assertContains(inherited("Label a"), writeControl(control));

		field.setPlaceholder(List.of(B));
		assertUpdated(control);
		assertContains(inherited("Label b"), writeControl(control));
	}

	private static void assertNotContains(String unexpected, String actual) {
		assertFalse("Unexpected '" + unexpected + "' in: " + actual, actual.contains(unexpected));
	}

	private static BooleanField booleanField() {
		return inForm(FormFactory.newBooleanField("field"));
	}

	private static SelectField selectField() {
		SelectField field = FormFactory.newSelectField("field", List.of(A, B), true, false);
		field.setOptionLabelProvider(LABELS);
		return inForm(field);
	}

	/** Some controls display the qualified name of the field. */
	private static <T extends FormMember> T inForm(T field) {
		new FormContext("form", ResPrefix.forTest("test")).addMember(field);
		field.setLabel("Field");
		return field;
	}

	private void clientValue(AbstractFormFieldControlBase control, Object value) {
		assertTrue(executeControlCommand(control, AbstractFormFieldControlBase.ValueChanged.COMMAND_ID,
			Collections.singletonMap(AbstractFormFieldControlBase.ValueChanged.VALUE_ARG, value)).isSuccess());
	}

	private void assertUpdated(AbstractControlBase control) {
		assertTrue("Change is not displayed.", hasUpdates(control));
	}

	private void assertDescribed(String label, Element element) {
		assertEquals(inherited(label), element.getAttribute(HTMLConstants.ARIA_DESCRIPTION_ATTR));
		assertContains(inherited(label), tooltip(element));
	}

	private void assertNotDescribed(Element element) {
		assertFalse(element.hasAttribute(HTMLConstants.ARIA_DESCRIPTION_ATTR));
		assertNotContains(inherited(""), tooltip(element));
	}

	private static void assertNoTooltip(Element element) {
		assertFalse(element.hasAttribute(HTMLConstants.ARIA_DESCRIPTION_ATTR));
		assertFalse(element.hasAttribute(HTMLConstants.TL_TOOLTIP_ATTR));
	}

	private void assertNoInnerTooltip(AbstractControlBase control) {
		NodeList inner = root(control).getElementsByTagName("*");
		assertTrue(inner.getLength() > 0);
		for (int n = 0; n < inner.getLength(); n++) {
			assertNoTooltip((Element) inner.item(n));
		}
	}

	/** A partial update does not change the attributes of the top-level element. */
	private void assertRepainted(AbstractControlBase control) {
		assertTrue("Top-level element is not updated.", control.isRepaintRequested());
	}

	private void assertVisible(boolean expected, Element icon) {
		assertEquals(expected, ((Element) icon.getParentNode()).getAttribute("style").contains("inline"));
	}

	private static String tooltip(Element element) {
		return element.getAttribute(HTMLConstants.TL_TOOLTIP_ATTR);
	}

	private Element checkbox(CheckboxControl control) {
		return (Element) document(control).getElementsByTagName("input").item(0);
	}

	/** The icon with the given index, where 0 is the one for no value. */
	private Element icon(IconSelectControl control, int index) {
		NodeList spans = document(control).getElementsByTagName("span");
		int found = 0;
		for (int n = 0; n < spans.getLength(); n++) {
			Element span = (Element) spans.item(n);
			if (span.hasAttribute("data-value") && found++ == index) {
				NodeList children = span.getChildNodes();
				for (int c = 0; c < children.getLength(); c++) {
					if (children.item(c) instanceof Element icon) {
						return icon;
					}
				}
			}
		}
		throw fail("No such icon: " + index, null);
	}

	/** The top-level element of the control, which receives the mouse while the input is disabled. */
	private Element root(AbstractControlBase control) {
		return firstChild(document(control));
	}

	private static Element firstChild(Element parent) {
		NodeList children = parent.getChildNodes();
		for (int n = 0; n < children.getLength(); n++) {
			if (children.item(n) instanceof Element child) {
				return child;
			}
		}
		throw fail("No child element.", null);
	}

	private List<String> classes(AbstractControlBase control) {
		return List.of(root(control).getAttribute(HTMLConstants.CLASS_ATTR).split(" "));
	}

	private String text(AbstractControlBase control) {
		return document(control).getTextContent().trim();
	}

	private Element document(AbstractControlBase control) {
		return getControlDocument(control).getDocumentElement();
	}

	private static String yes() {
		return text(I18NConstants.TRUE_LABEL);
	}

	private static String no() {
		return text(I18NConstants.FALSE_LABEL);
	}

	private static String inherited(String label) {
		return text(I18NConstants.VALUE_INHERITED__VALUE.fill(label));
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	public static Test suite() {
		return TestControl.suite(TestInheritedValueDisplay.class);
	}

}
