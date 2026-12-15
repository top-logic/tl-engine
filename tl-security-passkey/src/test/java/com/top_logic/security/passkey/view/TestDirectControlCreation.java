/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.passkey.view;

import java.io.IOException;

import junit.framework.TestCase;

import com.top_logic.layout.view.ControlCreationCalls;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;

/**
 * Tests that the elements of this module build the controls of their children with
 * {@link ViewContext#createControl(UIElement)}, see {@link ControlCreationCalls}.
 */
public class TestDirectControlCreation extends TestCase {

	/**
	 * Tests that no class of this module calls {@link UIElement#createControl(ViewContext)}
	 * directly.
	 */
	public void testNoDirectCalls() throws IOException {
		ControlCreationCalls.assertNoDirectCalls(PasskeyCeremonyElement.class);
	}
}
