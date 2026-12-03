/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.util.error.TopLogicException;

/**
 * A call to an MCP server in the context of the person needs a new sign-in of the person.
 *
 * <p>
 * Either the person has no sign-in at the server, and nothing was sent to it. Or the server
 * rejected the stored sign-in (HTTP 401, also after the one repeat), or the stored sign-in cannot
 * be read, see {@link #isRejected()}. In both cases the person signs in, and the same call can run
 * again.
 * </p>
 *
 * <p>
 * The message names the server only. The exception has no cause: the failure of the MCP library
 * holds the headers of the rejected request, and with them the token.
 * </p>
 *
 * @see McpServerRegistry#callTool(com.top_logic.knowledge.wrap.person.Person, String, String,
 *      java.util.Map)
 */
public class McpSignInRequiredException extends TopLogicException {

	private final String _server;

	private final boolean _rejected;

	/**
	 * Creates a {@link McpSignInRequiredException}.
	 *
	 * @param server
	 *        The name of the MCP server.
	 * @param rejected
	 *        See {@link #isRejected()}.
	 */
	McpSignInRequiredException(String server, boolean rejected) {
		super(rejected
			? I18NConstants.ERROR_SIGN_IN_REJECTED__SERVER.fill(server)
			: I18NConstants.ERROR_SIGN_IN_MISSING__SERVER.fill(server));
		_server = server;
		_rejected = rejected;
	}

	/**
	 * The name of the MCP server, as configured in the {@link McpServerRegistry}.
	 */
	public String getServer() {
		return _server;
	}

	/**
	 * Whether the person has a stored sign-in at the server that is of no use: the server rejected
	 * it, or it cannot be decrypted.
	 *
	 * <p>
	 * Such a sign-in stays stored. Whoever asks the person for a new one removes it.
	 * </p>
	 */
	public boolean isRejected() {
		return _rejected;
	}

}
