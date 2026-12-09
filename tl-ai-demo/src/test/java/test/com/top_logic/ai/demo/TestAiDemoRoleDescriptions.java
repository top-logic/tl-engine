/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.demo;

import junit.framework.Test;

import test.com.top_logic.base.services.TestRoleDescriptions;

/**
 * Checks that the roles this application and its modules declare are described, see
 * {@link TestRoleDescriptions}.
 */
public class TestAiDemoRoleDescriptions {

	/**
	 * The test checking the roles of this application.
	 */
	public static Test suite() {
		return TestRoleDescriptions.suite(TestAiDemoRoleDescriptions.class);
	}
}
