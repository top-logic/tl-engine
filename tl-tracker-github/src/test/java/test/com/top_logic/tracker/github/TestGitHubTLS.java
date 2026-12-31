/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.github;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTLSTestCase;

import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.github.GitHubProviderType;

/**
 * Test of the client TLS of a connection to a GitHub Enterprise Server ({@link GitHubProviderType}).
 */
@SuppressWarnings("javadoc")
public class TestGitHubTLS extends TrackerTLSTestCase {

	public TestGitHubTLS(String name) {
		super(name, GitHubProviderType.NAME, null);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestGitHubTLS.class, TrackerService.Module.INSTANCE));
	}

}
