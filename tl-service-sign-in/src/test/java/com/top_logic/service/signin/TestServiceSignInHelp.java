/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestHelpPages;

/**
 * Checks the help of this module against its views, see {@link TestHelpPages}.
 */
public class TestServiceSignInHelp {

	/**
	 * The test checking the help of this module.
	 */
	public static Test suite() {
		return TestHelpPages.suite(TestServiceSignInHelp.class);
	}
}
