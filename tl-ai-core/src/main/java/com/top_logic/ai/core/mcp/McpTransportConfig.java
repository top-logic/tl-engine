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
	 * Creates the transport to a server that speaks a revision of the protocol up to 2025-11-25,
	 * which works with a session.
	 *
	 * @param connection
	 *        The connection that owns the transport.
	 */
	McpClientTransport createTransport(Connection connection);

	/**
	 * Creates the transport to a server that speaks the revision 2026-07-28, which has no sessions.
	 *
	 * <p>
	 * A transport that implements {@link AutoCloseable} is closed with the connection.
	 * </p>
	 *
	 * @param connection
	 *        The connection that owns the transport.
	 * @return <code>null</code> if this kind of transport is made only for the older revisions.
	 */
	default io.modelcontextprotocol.modern.client.transport.McpClientTransport createStatelessTransport(
			Connection connection) {
		return null;
	}

}
