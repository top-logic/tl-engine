/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.util;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.TestControl;

import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormFactory;

/**
 * Test of {@link BusinessModelMapping}: the business object of a field is the value it displays.
 */
@SuppressWarnings("javadoc")
public class TestBusinessModelMapping extends TestControl {

	public void testStringField() {
		FormField field = FormFactory.newStringField("field");
		assertEquals("", map(field));

		field.setPlaceholder("inherited");
		assertEquals("inherited", map(field));

		field.setValue("explicit");
		assertEquals("explicit", map(field));
	}

	public void testBooleanField() {
		FormField field = FormFactory.newBooleanField("field");
		field.setValue(null);
		field.setPlaceholder(Boolean.TRUE);
		assertEquals(Boolean.TRUE, map(field));

		field.setValue(Boolean.FALSE);
		assertEquals("An explicit false hides the inherited value.", Boolean.FALSE, map(field));
	}

	public void testSingleSelection() {
		FormField field = FormFactory.newSelectField("field", List.of("a", "b"), false, false);
		assertNull(map(field));

		field.setPlaceholder(List.of("b"));
		assertEquals("b", map(field));

		field.setValue(List.of("a"));
		assertEquals("a", map(field));
	}

	public void testMultipleSelection() {
		FormField field = FormFactory.newSelectField("field", List.of("a", "b", "c"), true, false);
		assertEquals(List.of(), map(field));

		field.setPlaceholder(List.of("c", "b"));
		assertEquals("In the order of a selection.", List.of("b", "c"), map(field));

		field.setValue(List.of("a"));
		assertEquals(List.of("a"), map(field));
	}

	private static Object map(FormField field) {
		return BusinessModelMapping.INSTANCE.map(field);
	}

	public static Test suite() {
		return TestControl.suite(TestBusinessModelMapping.class);
	}

}
