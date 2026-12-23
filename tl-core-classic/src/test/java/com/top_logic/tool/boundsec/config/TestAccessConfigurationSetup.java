/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.config;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;
import com.top_logic.util.StartupHooks;
import com.top_logic.util.StartupHooks.HookConfig;

/**
 * Test for {@link AccessConfigurationSetup}.
 */
public class TestAccessConfigurationSetup extends TestCase {

	/**
	 * An application with layouts imports its access rights exactly once and checks them against
	 * these layouts.
	 */
	public void testImportWithLayouts() throws ConfigurationException {
		StartupHooks.Config config =
			(StartupHooks.Config) ApplicationConfig.getInstance().getServiceConfiguration(StartupHooks.class);
		List<Class<?>> imports = new ArrayList<>();
		for (HookConfig hook : config.getHooks()) {
			Class<?> action = hook.getAction().getImplementationClass();
			if (AccessConfigurationSetup.class.isAssignableFrom(action)) {
				imports.add(action);
			}
		}

		assertEquals(List.of(LayoutAccessConfigurationSetup.class), imports);
	}

	/**
	 * Without layouts, rights are imported without check.
	 */
	public void testUnknownViews() {
		AccessViews views = new AccessConfigurationSetup().getAccessViews();
		assertNull(views.getCommandGroups(null));

		List<PersBoundComp> added = new ArrayList<>();
		views.addImplicitReadRights(null, added);
		assertTrue(added.isEmpty());
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestAccessConfigurationSetup.class);
	}

}
