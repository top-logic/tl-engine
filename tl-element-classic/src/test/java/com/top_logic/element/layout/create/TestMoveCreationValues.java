/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.create;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.AttributeFormFactory;
import com.top_logic.element.meta.form.overlay.FormObjectOverlay;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.FormField;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the values {@link CreateFormBuilder} keeps when another type to create is chosen, for
 * attributes with fallback.
 */
@SuppressWarnings("javadoc")
public class TestMoveCreationValues extends TestWithModelExtension {

	private static final String MODULE = TestMoveCreationValues.class.getName();

	private static final List<String> TEXTS = List.of("first", "last");

	private AttributeFormContext _form;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_form = new AttributeFormContext(ResPrefix.forTest(MODULE));
	}

	@Override
	protected void tearDown() throws Exception {
		_form = null;
		super.tearDown();
	}

	public void testInheritedValue() {
		assertMoved(null);
	}

	/** The storage attributes have no field. */
	public void testEnteredValue() {
		assertMoved("own");
	}

	private void assertMoved(String entered) {
		FormObjectOverlay a = _form.createObject(type("A"), "a");
		FormObjectOverlay b = _form.createObject(type("B"), "b");
		for (String text : TEXTS) {
			field(a, text + "Fallback").setValue("inherited");
			field(a, text).setValue(entered);
			field(b, text + "Fallback");
			field(b, text);
			assertEquals(entered == null ? "inherited" : entered, a.tValueByName(text));
		}

		CreateFormBuilder.moveValues(a, b);

		for (String text : TEXTS) {
			assertEquals("inherited", b.tValueByName(text + "Fallback"));
			assertEquals(text, entered == null ? "" : entered, String.valueOf(explicit(b, text)));
			assertEquals(text, entered == null ? "inherited" : entered, b.tValueByName(text));
		}
	}

	private static Object explicit(FormObjectOverlay object, String text) {
		Object value = object.tValueByName(text + "Storage");
		return value == null ? "" : value;
	}

	private FormField field(FormObjectOverlay object, String attribute) {
		return (FormField) AttributeFormFactory.getInstance().toFormMember(
			object.newCreateUpdate(object.tType().getPartOrFail(attribute)), _form.getAttributeUpdateContainer());
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(new TestSuite(TestMoveCreationValues.class),
			TestMoveCreationValues.class));
	}

}
