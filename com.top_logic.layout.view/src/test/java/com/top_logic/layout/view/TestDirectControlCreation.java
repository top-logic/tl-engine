/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.io.IOException;

import junit.framework.TestCase;

/**
 * Tests that the containers of this module build the controls of their children with
 * {@link ViewContext#createControl(UIElement)}, see {@link ControlCreationCalls}.
 */
public class TestDirectControlCreation extends TestCase {

	/**
	 * Tests that no class of this module calls {@link UIElement#createControl(ViewContext)}
	 * directly.
	 */
	public void testNoDirectCalls() throws IOException {
		ControlCreationCalls.assertNoDirectCalls(ViewContext.class);
	}

	/**
	 * Tests that the check finds a direct call.
	 */
	public void testFindsDirectCall() throws IOException {
		assertTrue(ControlCreationCalls.directCalls(ControlCreationCalls.classesDirOf(DirectCaller.class))
			.contains(DirectCaller.class.getName() + " -> " + UIElement.class.getName()));
	}

	/**
	 * Builds the control of an element directly, which {@link ControlCreationCalls} reports.
	 */
	static class DirectCaller {

		static Object build(UIElement element, ViewContext context) {
			return element.createControl(context);
		}
	}
}
