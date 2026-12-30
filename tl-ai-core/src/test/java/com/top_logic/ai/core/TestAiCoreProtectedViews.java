/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestProtectedViews;

/**
 * Checks that the page on the tool access of the agents demands the right of an administrator
 * itself, see {@link TestProtectedViews}.
 */
public class TestAiCoreProtectedViews {

	/** The package of the page class of the tool access. */
	private static final String REPORT_PACKAGE = "com.top_logic.ai.core.security.report.";

	/**
	 * The test checking the views of this module.
	 */
	public static Test suite() {
		return TestProtectedViews.suite(TestAiCoreProtectedViews.class, REPORT_PACKAGE);
	}
}
