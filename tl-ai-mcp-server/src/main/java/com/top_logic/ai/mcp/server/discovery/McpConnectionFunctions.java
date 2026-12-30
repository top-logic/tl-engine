/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.discovery;

import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script function telling where an MCP client reaches this application, e.g. in the dialog that
 * shows a new access token once.
 *
 * <p>
 * The URL is that of the application as the current request reaches it, see
 * {@link DiscoveryContext#current()}.
 * </p>
 */
@ScriptPrefix("mcp")
public class McpConnectionFunctions extends TLScriptFunctions {

	/**
	 * The absolute URL of the MCP endpoint of this application, e.g.
	 * <code>https://host/app/mcp</code>.
	 *
	 * <p>
	 * Example: <code>mcpEndpointUrl()</code>
	 * </p>
	 *
	 * @return The URL, or nothing while the MCP server does not run.
	 */
	@SideEffectFree
	public static String endpointUrl() {
		if (MCPServerService.getInstance() == null) {
			return null;
		}
		return DiscoveryContext.current().url(MCPServerService.MCP_ENDPOINT);
	}

}
