/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.mcp.HttpMcpTransport.CredentialHeaders;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.TrackingHttpClientBuilder;

import io.modelcontextprotocol.client.McpAsyncClient;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.McpHttpClientTransportAuthorizationException;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;

import reactor.core.publisher.Mono;
import reactor.util.context.Context;

/**
 * Manages a single MCP server connection.
 *
 * <p>
 * Handles transport creation, client initialization, tool discovery, and graceful shutdown.
 * Tool lists are cached and refreshed when the server sends a {@code tools/list_changed}
 * notification.
 * </p>
 *
 * <p>
 * For each call of the client (initialize, tools/list, tools/call), the credential provider of an
 * {@link HttpMcpTransport} runs on the thread of the caller, before the wait for the server, see
 * {@link #send(Supplier)}.
 * </p>
 */
class McpClientConnection {

	/** The time that the client gets to close, the same as in the synchronous client of the library. */
	private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(10);

	private final String _serverName;

	private final McpTransportConfig _transportConfig;

	/** The credentials of the requests, <code>null</code> for a transport without credentials. */
	private final CredentialProvider _credentials;

	/**
	 * The headers of the last call that succeeded, for the requests that the library sends by
	 * itself.
	 */
	private volatile CredentialHeaders _lastSucceeded = CredentialHeaders.NONE;

	/**
	 * Whether the server rejected the headers of a request (HTTP 401) since the last
	 * authentication: the next caller invalidates the credentials first.
	 */
	private final AtomicBoolean _rejected = new AtomicBoolean();

	private final int _toolTimeoutSeconds;

	private McpAsyncClient _client;

	/**
	 * The builder of the HTTP client of the transport, <code>null</code> for a transport without
	 * one. It ends the client when this connection is closed.
	 */
	private TrackingHttpClientBuilder _httpClients;

	private volatile List<McpSchema.Tool> _tools = Collections.emptyList();

	/**
	 * Creates a new connection for the given transport configuration.
	 *
	 * @param serverName
	 *        Display name of the MCP server (used in log messages).
	 * @param transportConfig
	 *        The instantiated transport factory.
	 * @param toolTimeoutSeconds
	 *        Timeout in seconds for individual tool calls.
	 */
	McpClientConnection(String serverName, McpTransportConfig transportConfig, int toolTimeoutSeconds) {
		_serverName = serverName;
		_transportConfig = transportConfig;
		_credentials = transportConfig instanceof HttpMcpTransport http ? http.credentials() : null;
		_toolTimeoutSeconds = toolTimeoutSeconds;
	}

	/**
	 * Connects to the MCP server and discovers available tools.
	 *
	 * @throws RuntimeException
	 *         if the connection or initialization fails
	 */
	void connect() {
		McpClientTransport transport = createTransport();
		Duration timeout = Duration.ofSeconds(_toolTimeoutSeconds > 0 ? _toolTimeoutSeconds : 60);

		_client = McpClient.async(transport)
			.requestTimeout(timeout)
			.clientInfo(McpSchema.Implementation.builder("tl-ai", "1.0.0").build())
			.capabilities(McpSchema.ClientCapabilities.builder().build())
			.toolsChangeConsumer(tools -> Mono.fromRunnable(() -> onToolsChanged(tools)))
			.build();

		try {
			send(_client::initialize);
			refreshTools();
		} catch (RuntimeException | Error ex) {
			// A connection that failed is not kept by anybody, so nobody else closes its client.
			close();
			throw ex;
		}

		Logger.info("Connected to MCP server '" + _serverName + "', discovered "
			+ _tools.size() + " tools.", McpClientConnection.class);
	}

	private McpClientTransport createTransport() {
		return _transportConfig.createTransport(new HttpMcpTransport.CredentialState() {
			@Override
			public CredentialHeaders lastSucceeded() {
				return _lastSucceeded;
			}

			@Override
			public void credentialsRejected() {
				_rejected.set(true);
			}

			@Override
			public HttpClient.Builder httpClientBuilder() {
				if (_httpClients == null) {
					_httpClients = new TrackingHttpClientBuilder();
				}
				return _httpClients;
			}
		});
	}

	/**
	 * Refreshes the cached tool list from the MCP server.
	 */
	private void refreshTools() {
		McpSchema.ListToolsResult result = send(_client::listTools);
		_tools = result.tools() != null ? List.copyOf(result.tools()) : Collections.emptyList();
	}

	/**
	 * Callback for the {@code tools/list_changed} notification.
	 *
	 * <p>
	 * The library asks for the new list by itself, with the headers of the last call that
	 * succeeded.
	 * </p>
	 */
	private void onToolsChanged(List<McpSchema.Tool> newTools) {
		_tools = newTools != null ? List.copyOf(newTools) : Collections.emptyList();
		Logger.info("MCP server '" + _serverName + "' tools refreshed, now "
			+ _tools.size() + " tools.", McpClientConnection.class);
	}

	/**
	 * Returns the cached list of tools from this server.
	 */
	List<McpSchema.Tool> tools() {
		return _tools;
	}

	/**
	 * Calls a tool on this server.
	 *
	 * @param toolName
	 *        The original MCP tool name.
	 * @param arguments
	 *        Tool arguments as a map.
	 * @return The tool call result.
	 * @throws CancellationException
	 *         See {@link #send(Supplier)}.
	 */
	McpSchema.CallToolResult callTool(String toolName, Map<String, Object> arguments) {
		McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder(toolName)
			.arguments(arguments)
			.build();

		return send(() -> _client.callTool(request));
	}

	/**
	 * Sends one call of the client and waits for its answer.
	 *
	 * <p>
	 * The credential provider runs on the thread of the caller, before the wait that a stop of the
	 * run ends. A credential provider may read the knowledge base, which such a wait must not touch,
	 * and it may take the person from the thread, which a thread of the MCP library does not have.
	 * The headers go to the transport in the {@link McpTransportContext} of the call. When the
	 * server rejects them (HTTP 401), the call is sent once more, again from the thread of the
	 * caller, and the credentials are invalidated before this repeat.
	 * </p>
	 *
	 * <p>
	 * The library repeats a rejected request only with the same {@link McpTransportContext}, so its
	 * repeat cannot carry fresh headers: these need the credential provider, which must not run on a
	 * thread of the library. The transport only marks the rejection, see
	 * {@link HttpMcpTransport#createTransport(McpTransportConfig.Connection)}.
	 * </p>
	 *
	 * @param call
	 *        Creates the call of the client. The call is sent when it is subscribed.
	 * @return The answer of the server.
	 * @throws CancellationException
	 *         If the run is stopped while the call waits for the server, or if another party
	 *         interrupts the thread. In the second case, the interrupt flag stays set.
	 */
	private <T> T send(Supplier<Mono<T>> call) {
		try {
			return await(call.get());
		} catch (CancellationException ex) {
			// A stop also ends a call that the server rejected: no repeat.
			throw ex;
		} catch (RuntimeException ex) {
			if (_credentials == null || !isUnauthorized(ex)) {
				throw ex;
			}
		}
		// The transport marked the rejection: the repeat invalidates the credentials first.
		return await(call.get());
	}

	private <T> T await(Mono<T> call) {
		CredentialHeaders credentials = authenticate();
		Context context = Context.of(McpTransportContext.KEY, credentials.context());
		T result;
		try {
			// Stopping the run ends the wait for the server.
			result = RunCancellationBinding.whileBlocked(() -> call.contextWrite(context).block());
		} catch (CancellationException ex) {
			// The stop of the run, before or during the wait. It took back its interrupt.
			throw ex;
		} catch (InterruptedException ex) {
			throw interrupted(ex);
		} catch (RuntimeException ex) {
			// When an interrupt ends a wait of the library, Reactor sets the interrupt flag again.
			if (Thread.currentThread().isInterrupted()) {
				throw interrupted(ex);
			}
			throw ex;
		}
		_lastSucceeded = credentials;
		return result;
	}

	/**
	 * The headers that the credentials set for one call.
	 *
	 * <p>
	 * After the server rejected the headers of a request, also of a request that the library sent
	 * by itself, the credentials are invalidated first: cached credentials (an access token) may
	 * have expired or been revoked.
	 * </p>
	 */
	private CredentialHeaders authenticate() {
		if (_credentials == null) {
			return CredentialHeaders.NONE;
		}
		if (_rejected.getAndSet(false)) {
			_credentials.invalidate();
		}
		Map<String, String> headers = new HashMap<>();
		_credentials.authenticate(headers::put);
		return new CredentialHeaders(headers);
	}

	private CancellationException interrupted(Exception ex) {
		// Another party than the run interrupted the thread: that party finds the flag set.
		Thread.currentThread().interrupt();
		CancellationException result =
			new CancellationException("The call to the MCP server '" + _serverName + "' was interrupted.");
		result.initCause(ex);
		return result;
	}

	private static boolean isUnauthorized(Throwable failure) {
		return ExceptionUtil.getCauseChain(failure).stream()
			.filter(McpHttpClientTransportAuthorizationException.class::isInstance)
			.map(McpHttpClientTransportAuthorizationException.class::cast)
			.anyMatch(rejection -> rejection.getResponseInfo().statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED);
	}

	/**
	 * Closes the connection gracefully.
	 */
	void close() {
		McpAsyncClient client = _client;
		_client = null;
		_tools = Collections.emptyList();
		try {
			if (client != null) {
				try {
					client.closeGracefully().block(CLOSE_TIMEOUT);
				} catch (Exception e) {
					Logger.warn("Error closing MCP client for '" + _serverName + "': "
						+ e.getMessage(), McpClientConnection.class);
				}
			}
		} finally {
			// Also when the library fails with an error: nobody else ends the HTTP client.
			closeHttpClients();
		}
	}

	/**
	 * Ends the HTTP client of the transport, which the library leaves open.
	 */
	private void closeHttpClients() {
		TrackingHttpClientBuilder httpClients = _httpClients;
		_httpClients = null;
		if (httpClients != null) {
			httpClients.close();
		}
	}

	/**
	 * Whether the client is connected and initialized.
	 */
	boolean isConnected() {
		return _client != null && _client.isInitialized();
	}
}
