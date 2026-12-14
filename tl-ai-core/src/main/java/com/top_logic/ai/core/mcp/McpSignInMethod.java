/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;

/**
 * How a person signed in at an MCP server that runs in the person's context.
 *
 * <p>
 * The values of the datatype <code>tl.ai.mcp:McpSignInMethod</code>.
 * </p>
 *
 * @see McpSignInConnection#getMethod()
 */
@Label("MCP sign-in method")
public enum McpSignInMethod {

	/**
	 * The person entered a token the service issued to them.
	 */
	@Label("Token")
	TOKEN(I18NConstants.CONNECTION_KIND_TOKEN),

	/**
	 * The person signed in at the service with OAuth.
	 */
	@Label("OAuth")
	OAUTH(I18NConstants.CONNECTION_KIND_OAUTH);

	private final ResKey _connectionKind;

	McpSignInMethod(ResKey connectionKind) {
		_connectionKind = connectionKind;
	}

	/**
	 * How the list of connected applications names a sign-in with this method.
	 */
	public ResKey getConnectionKind() {
		return _connectionKind;
	}

}
