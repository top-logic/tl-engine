/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.http.HttpClient;

import com.top_logic.basic.config.script.NoScriptImplementation;

import io.modelcontextprotocol.spec.McpClientTransport;

/**
 * Factory for creating MCP client transports.
 *
 * @see StdioMcpTransport
 * @see HttpMcpTransport
 */
@NoScriptImplementation
public interface McpTransportConfig {

	/**
	 * The connection a transport is created for: what a transport takes from its owner.
	 */
	interface Connection {

		/**
		 * Builds the HTTP client of a transport that needs one. The connection ends each client
		 * built with it when it is closed.
		 */
		HttpClient.Builder httpClientBuilder();

	}

	/**
	 * Creates the MCP client transport for connecting to a server.
	 *
	 * @param connection
	 *        The connection that owns the transport.
	 */
	McpClientTransport createTransport(Connection connection);

}
