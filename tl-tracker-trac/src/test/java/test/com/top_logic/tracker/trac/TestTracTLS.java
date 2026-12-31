/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.trac;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTLSTestCase;

import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.trac.TracProviderType;

/**
 * Test of the client TLS of a connection to a Trac ({@link TracProviderType}).
 */
@SuppressWarnings("javadoc")
public class TestTracTLS extends TrackerTLSTestCase {

	public TestTracTLS(String name) {
		super(name, TracProviderType.NAME, "user");
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTracTLS.class, TrackerService.Module.INSTANCE));
	}

}
