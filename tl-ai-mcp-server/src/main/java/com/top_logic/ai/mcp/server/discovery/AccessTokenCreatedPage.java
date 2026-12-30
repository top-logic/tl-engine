/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.discovery;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;

/**
 * The functions of this module's part of the dialog <code>access-token-created.view.xml</code>,
 * which shows a person a new access token once: whether an MCP client connects with the token, and
 * how.
 *
 * <p>
 * The URL is that of the application as the current request reaches it, see
 * {@link DiscoveryContext#current()}.
 * </p>
 *
 * @implNote The properties of the dialog reference the public methods (<code>class#method</code>).
 *           They do not check the rights of the current user: who holds the token holds what they
 *           tell about it.
 */
public class AccessTokenCreatedPage {

	/** Name of the input holding the access token as text. */
	public static final String TOKEN = "token";

	/**
	 * Whether an MCP client connects to this application with the new access token: the MCP server
	 * runs, its authentications accept access tokens, and the token grants at least one tool group
	 * of the agent endpoints, see {@link AgentEndpointPermissions}.
	 *
	 * @param inputs
	 *        The inputs of the dialog, of which {@link #TOKEN} is read.
	 * @return Whether a client connects to the MCP endpoint with this token.
	 */
	public static boolean acceptsAccessToken(InputValues inputs) {
		MCPServerService service = MCPServerService.getInstance();
		if (service == null || !service.acceptsAccessTokens()
			|| !(inputs.get(TOKEN) instanceof String token) || !AccessTokens.hasFormat(token)) {
			return false;
		}
		AccessToken stored = AccessTokens.find(token);
		return stored != null && AgentEndpointPermissions.admits(stored);
	}

	/**
	 * The command that adds the MCP endpoint of this application to Claude Code, authenticated by
	 * the new access token, e.g.
	 * <code>claude mcp add --transport http --scope user my-app https://host/app/mcp --header "Authorization: Bearer tlpat_..."</code>.
	 *
	 * @param inputs
	 *        The inputs of the dialog, of which {@link #TOKEN} is read.
	 * @return The command on a single line, or <code>null</code> while the MCP server does not run
	 *         or without a token.
	 */
	public static String claudeCommand(InputValues inputs) {
		MCPServerService service = MCPServerService.getInstance();
		if (service == null || !(inputs.get(TOKEN) instanceof String token) || token.isEmpty()) {
			return null;
		}
		return McpConnectionGuide.claudeMcpAdd(service.getConfig(), DiscoveryContext.current(),
			EndpointCredential.AUTHORIZATION_HEADER, AccessTokenAuthentication.headerValue(token), " ");
	}

}
