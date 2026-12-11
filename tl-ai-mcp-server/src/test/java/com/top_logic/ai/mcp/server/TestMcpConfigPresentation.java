/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.TestConfigPresentation;
import com.top_logic.basic.html.SafeHTML;

/**
 * Holds the labels and help texts of the form of the {@link MCPServerService} to the demands of
 * {@link TestConfigPresentation}: the form can render each text, a help text is short, and it
 * carries no preformatted example.
 */
public class TestMcpConfigPresentation extends TestConfigPresentation {

	private static final String MODULE_PREFIX = "com.top_logic.ai.mcp.server.";

	/**
	 * The safe-HTML check needs the service that owns the tag whitelist.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestMcpConfigPresentation.class, SafeHTML.Module.INSTANCE));
	}

	@Override
	protected String modulePrefix() {
		return MODULE_PREFIX;
	}

	/**
	 * The service with its configuration, and the entries of its lists: the published tools and
	 * skills, and the resources.
	 */
	@Override
	protected List<String> administratorPrefixes() {
		return List.of(
			MODULE_PREFIX + "MCPServerService",
			MODULE_PREFIX + "tools.ExposedTool",
			MODULE_PREFIX + "skills.ExposedSkill",
			MODULE_PREFIX + "dynamic.ConfigurableResourceTemplate",
			MODULE_PREFIX + "dynamic.ResourceTemplateConfig");
	}

	@Override
	protected int minimumResourceCount() {
		return 50;
	}

}
