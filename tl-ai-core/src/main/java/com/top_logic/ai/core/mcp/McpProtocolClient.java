/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.List;

import io.modelcontextprotocol.spec.McpSchema;

import reactor.core.publisher.Mono;

/**
 * The client of the MCP library for one kind of protocol revision.
 *
 * <p>
 * Each call is sent when its {@link Mono} is subscribed, in the
 * {@link io.modelcontextprotocol.common.McpTransportContext} of the subscriber. The
 * {@link McpClientConnection} waits for the answers and sees to the credentials, the same way for
 * all revisions.
 * </p>
 *
 * @see SessionMcpClient
 * @see StatelessMcpClient
 */
interface McpProtocolClient {

	/** The kind of protocol revision this client speaks. */
	McpServerProtocol.Kind kind();

	/** The first request to the server, which tells whether the server speaks the revision. */
	Mono<?> open();

	/** The tools of the server. */
	Mono<List<McpSchema.Tool>> listTools();

	/**
	 * Sends one <code>tools/call</code>. A call that the server answers with questions is not
	 * repeated here.
	 */
	Mono<McpToolOutcome> callTool(McpToolCall call);

	/** Starts listening for changes of the tools, if the server announces them. */
	void watchTools();

	/** Whether the server accepted {@link #open()} and calls can be sent. */
	boolean isOpen();

	/**
	 * Whether the given failure of a call may mean that the server speaks another kind of revision
	 * by now, so that the server did not process the call.
	 */
	boolean mayHaveChanged(RuntimeException failure);

	/** Ends the client, and waits for the end no longer than a few seconds. */
	void close();

}
