/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.util.error.TopLogicException;

/**
 * An MCP server in the context of the person refused a call with HTTP 403: the person is signed
 * in, but the account of the person there lacks the permission for the call.
 *
 * <p>
 * A new sign-in does not help, so the sign-in stays. The message names the server and, when the
 * server says so, the missing scope. The exception has no cause: the failure of the MCP library
 * holds the headers of the refused request, and with them the token.
 * </p>
 *
 * @see McpServerRegistry#callTool(com.top_logic.knowledge.wrap.person.Person, String, String,
 *      java.util.Map)
 */
public class McpPermissionDeniedException extends TopLogicException {

	private final String _server;

	private final String _scope;

	/**
	 * Creates a {@link McpPermissionDeniedException}.
	 *
	 * @param server
	 *        The name of the MCP server.
	 * @param scope
	 *        See {@link #getScope()}.
	 */
	McpPermissionDeniedException(String server, String scope) {
		super(scope == null
			? I18NConstants.ERROR_PERMISSION_DENIED__SERVER.fill(server)
			: I18NConstants.ERROR_PERMISSION_DENIED__SERVER_SCOPE.fill(server, scope));
		_server = server;
		_scope = scope;
	}

	/**
	 * The name of the MCP server, as configured in the {@link McpServerRegistry}.
	 */
	public String getServer() {
		return _server;
	}

	/**
	 * The scope the server named as missing (RFC 6750, error <code>insufficient_scope</code>), or
	 * <code>null</code> if it named none.
	 */
	public String getScope() {
		return _scope;
	}

}
