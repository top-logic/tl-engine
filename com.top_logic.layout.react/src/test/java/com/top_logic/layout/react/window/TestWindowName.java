/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import junit.framework.TestCase;

/**
 * Tests the form of a {@link WindowName}.
 */
public class TestWindowName extends TestCase {

	/**
	 * A created name has the form a name is checked against.
	 */
	public void testCreatedNameIsValid() {
		String name = WindowName.create();
		assertEquals(1 + 2 * WindowName.BYTES, name.length());
		assertEquals(WindowName.PREFIX, name.charAt(0));
		assertTrue(name, WindowName.isValid(name));
	}

	/**
	 * Two created names differ.
	 */
	public void testCreatedNamesDiffer() {
		assertFalse(WindowName.create().equals(WindowName.create()));
	}

	/**
	 * Only the exact form is a window name.
	 */
	public void testInvalidNames() {
		assertFalse(WindowName.isValid(null));
		assertFalse(WindowName.isValid(""));
		assertFalse(WindowName.isValid("venues"));
		assertFalse(WindowName.isValid("v0123456789ABCDEF"));
		assertFalse(WindowName.isValid("v0123456789abcde"));
		assertFalse(WindowName.isValid("v0123456789abcdef0"));
		assertTrue(WindowName.isValid("v0123456789abcdef"));
	}

}
