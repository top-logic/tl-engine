/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.jira;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTLSTestCase;

import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.jira.JiraProviderType;

/**
 * Test of the client TLS of a connection to a Jira Data Center ({@link JiraProviderType}).
 */
@SuppressWarnings("javadoc")
public class TestJiraDataCenterTLS extends TrackerTLSTestCase {

	public TestJiraDataCenterTLS(String name) {
		super(name, JiraProviderType.NAME_DATA_CENTER, null);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestJiraDataCenterTLS.class, TrackerService.Module.INSTANCE));
	}

}
