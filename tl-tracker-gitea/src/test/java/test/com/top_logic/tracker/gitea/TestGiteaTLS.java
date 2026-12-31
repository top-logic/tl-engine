/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.gitea;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTLSTestCase;

import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.gitea.GiteaProviderType;

/**
 * Test of the client TLS of a connection to a Gitea ({@link GiteaProviderType}).
 */
@SuppressWarnings("javadoc")
public class TestGiteaTLS extends TrackerTLSTestCase {

	public TestGiteaTLS(String name) {
		super(name, GiteaProviderType.NAME, null);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestGiteaTLS.class, TrackerService.Module.INSTANCE));
	}

}
