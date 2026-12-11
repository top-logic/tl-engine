/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.TestConfigPresentation;
import com.top_logic.basic.html.SafeHTML;

/**
 * Holds the labels and help texts of the form of the {@link A2AService} to the demands of
 * {@link TestConfigPresentation}: the form can render each text, a help text is short, and it
 * carries no preformatted example.
 */
public class TestA2AConfigPresentation extends TestConfigPresentation {

	private static final String MODULE_PREFIX = "com.top_logic.ai.a2a.";

	/**
	 * The safe-HTML check needs the service that owns the tag whitelist.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestA2AConfigPresentation.class, SafeHTML.Module.INSTANCE));
	}

	@Override
	protected String modulePrefix() {
		return MODULE_PREFIX;
	}

	/**
	 * The service with its groups and its configuration, and the entries of its lists: the exposed
	 * agents with their skills, and the remote agents.
	 */
	@Override
	protected List<String> administratorPrefixes() {
		return List.of(
			MODULE_PREFIX + "A2AService.",
			MODULE_PREFIX + "A2AService$");
	}

	@Override
	protected int minimumResourceCount() {
		return 50;
	}

}
