/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;

import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.model.form.definition.FormVisibility;

/**
 * Test of {@link FieldModeObserver#applyMode(com.top_logic.layout.form.FormMember, FormVisibility)}.
 */
public class TestFieldModeObserver extends TestCase {

	/**
	 * Every mode sets the state of a fresh field.
	 */
	public void testModes() {
		assertMode(FormVisibility.EDITABLE, true, false, false, false);
		assertMode(FormVisibility.MANDATORY, true, true, false, false);
		assertMode(FormVisibility.DISABLED, true, false, true, false);
		assertMode(FormVisibility.READ_ONLY, true, false, false, true);
	}

	/**
	 * A hidden field is not mandatory, so that it does not prevent saving the form.
	 */
	public void testHidden() {
		FormField field = FormFactory.newStringField("field");
		FieldModeObserver.applyMode(field, FormVisibility.MANDATORY);
		FieldModeObserver.applyMode(field, FormVisibility.HIDDEN);
		assertFalse(field.isVisible());
		assertFalse(field.isMandatory());
	}

	/**
	 * The default mode keeps the settings of the field.
	 */
	public void testDefault() {
		FormField field = FormFactory.newStringField("field");
		field.setMandatory(true);
		FieldModeObserver.applyMode(field, FormVisibility.DEFAULT);
		assertTrue(field.isMandatory());
		assertTrue(field.isVisible());
	}

	private static void assertMode(FormVisibility mode, boolean visible, boolean mandatory, boolean disabled,
			boolean immutable) {
		FormField field = FormFactory.newStringField("field");
		FieldModeObserver.applyMode(field, mode);
		assertEquals(mode.name(), visible, field.isVisible());
		assertEquals(mode.name(), mandatory, field.isMandatory());
		assertEquals(mode.name(), disabled, field.isDisabled());
		assertEquals(mode.name(), immutable, field.isImmutable());
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(TestFieldModeObserver.class);
	}

}
