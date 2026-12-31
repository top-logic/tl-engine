/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.basic.ExceptionUtil;

import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpTransportSessionNotFoundException;

import reactor.core.publisher.Mono;

/**
 * {@link McpProtocolClient} for the revisions up to 2025-11-25, which work with a session.
 *
 * <p>
 * The client declares no capabilities: in these revisions a question of the server arrives apart
 * from the call it belongs to, so it cannot be shown in the chat of the call.
 * </p>
 */
final class SessionMcpClient implements McpProtocolClient {

	/** The time that the client gets to close, the same as in the synchronous client of the library. */
	private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(10);

	private final McpAsyncClient _client;

	/**
	 * Creates a {@link SessionMcpClient}.
	 *
	 * @param timeout
	 *        How long a request waits for its answer.
	 * @param toolsChanged
	 *        Called with the new tools when the server says that they changed.
	 */
	SessionMcpClient(McpClientTransport transport, Duration timeout, Consumer<List<McpSchema.Tool>> toolsChanged) {
		_client = McpClient.async(transport)
			.requestTimeout(timeout)
			.clientInfo(McpSchema.Implementation
				.builder(McpClientConnection.CLIENT_NAME, McpClientConnection.CLIENT_VERSION).build())
			.capabilities(McpSchema.ClientCapabilities.builder().build())
			.toolsChangeConsumer(tools -> Mono.fromRunnable(() -> toolsChanged.accept(tools)))
			.build();
	}

	@Override
	public McpServerProtocol.Kind kind() {
		return McpServerProtocol.Kind.SESSION;
	}

	@Override
	public Mono<McpSchema.InitializeResult> open() {
		return _client.initialize();
	}

	@Override
	public Mono<List<McpSchema.Tool>> listTools() {
		return _client.listTools().map(result -> result.tools() == null ? List.of() : result.tools());
	}

	@Override
	public Mono<McpToolOutcome> callTool(McpToolCall call) {
		return _client
			.callTool(McpSchema.CallToolRequest.builder(call.tool()).arguments(call.arguments()).build())
			.map(McpToolOutcome.Completed::new);
	}

	@Override
	public void watchTools() {
		// The library listens and asks for the new tools by itself.
	}

	@Override
	public boolean isOpen() {
		return _client.isInitialized();
	}

	/**
	 * The server forgot the session, as one does that has no sessions any more.
	 */
	@Override
	public boolean mayHaveChanged(RuntimeException failure) {
		return !isOpen() || ExceptionUtil.getCauseChain(failure).stream()
			.anyMatch(McpTransportSessionNotFoundException.class::isInstance);
	}

	@Override
	public void close() {
		_client.closeGracefully().block(CLOSE_TIMEOUT);
	}

}
