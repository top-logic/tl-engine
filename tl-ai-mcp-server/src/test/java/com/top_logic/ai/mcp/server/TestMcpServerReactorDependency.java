/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import junit.framework.TestCase;

import com.top_logic.ai.core.mcp.ReactorRuntime;

/**
 * Tests that the {@link MCPServerService} is shut down before the {@link ReactorRuntime}, which ends
 * the threads the MCP library runs on.
 */
public class TestMcpServerReactorDependency extends TestCase {

	/**
	 * The {@link ReactorRuntime} is among the dependencies of the {@link MCPServerService}.
	 */
	public void testMcpServerDependsOnReactorRuntime() {
		assertTrue(MCPServerService.Module.INSTANCE.getDependencies().contains(ReactorRuntime.Module.class));
	}

}
