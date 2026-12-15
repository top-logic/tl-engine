/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core;

import junit.framework.Test;

import test.com.top_logic.layout.view.TestAdministrationTabs;

/**
 * Checks the tabs of the administration as this module and its dependencies contribute them, see
 * {@link TestAdministrationTabs}.
 */
public class TestAiCoreAdministrationTabs {

	/**
	 * The test checking the administration of this module.
	 */
	public static Test suite() {
		return TestAdministrationTabs.suite(TestAiCoreAdministrationTabs.class);
	}
}
