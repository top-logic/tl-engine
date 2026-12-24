/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.demo.react;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestThemeReferences;

/**
 * Checks the settings of the themes of this application and all modules it uses, see
 * {@link TestThemeReferences}.
 */
public class TestDemoReactThemeReferences {

	/**
	 * The test checking the themes of this application.
	 */
	public static Test suite() {
		return TestThemeReferences.suite(TestDemoReactThemeReferences.class);
	}
}
