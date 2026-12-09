/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.demo.react;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestAdministrationTabs;

/**
 * Checks the tabs of the administration as the modules of this application contribute them, see
 * {@link TestAdministrationTabs}.
 */
public class TestDemoReactAdministrationTabs {

	/**
	 * The test checking the administration of this application.
	 */
	public static Test suite() {
		return TestAdministrationTabs.suite(TestDemoReactAdministrationTabs.class);
	}
}
