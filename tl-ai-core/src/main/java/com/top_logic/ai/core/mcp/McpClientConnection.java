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
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
 * For each call of the client (initialize, tools/list, tools/call), the credential provider runs on
 * the thread of the caller, before the wait for the server, see {@link #send(Supplier)}.
 * </p>
 *
 * <p>
 * The library also sends requests by itself, with no caller: a new initialize after the server
 * forgot the session, or a tools/list after the server said that its tools changed. A connection
 * for all persons gives them the headers of the last call that succeeded. A connection with
 * credentials of its own, e.g. those of one person, runs its credential provider for each of them
 * on the thread of the library.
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
	 * Whether the requests that the library sends by itself are authenticated by
	 * {@link #_credentials} anew, instead of with the headers of the last call that succeeded.
	 */
	private final boolean _authenticateOwnRequests;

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
	 * The header with which a server says why it refused a request (RFC 6750).
	 */
	private static final String WWW_AUTHENTICATE = "WWW-Authenticate";

	/**
	 * The <code>scope</code> parameter of a <code>WWW-Authenticate</code> challenge.
	 */
	private static final Pattern SCOPE_PARAMETER = Pattern.compile("\\bscope=\"([^\"]*)\"");

	/**
	 * A plain scope word, as servers name their permissions, e.g. <code>write:issue</code>.
	 */
	private static final Pattern SCOPE_WORD = Pattern.compile("[A-Za-z0-9:._/-]{1,64}");

	/**
	 * How many scopes {@link #missingScope(Throwable)} names at most.
	 */
	private static final int MAX_SCOPES = 5;

	/**
	 * Creates a new connection for the given transport configuration, whose requests carry the
	 * credentials of the transport.
	 *
	 * @param serverName
	 *        Display name of the MCP server (used in log messages).
	 * @param transportConfig
	 *        The instantiated transport factory.
	 * @param toolTimeoutSeconds
	 *        Timeout in seconds for individual tool calls.
	 */
	McpClientConnection(String serverName, McpTransportConfig transportConfig, int toolTimeoutSeconds) {
		this(serverName, transportConfig, toolTimeoutSeconds,
			transportConfig instanceof HttpMcpTransport http ? http.credentials() : null, false);
	}

	/**
	 * Creates a new connection whose requests carry the given credentials, e.g. those of one
	 * person, also the requests that the library sends by itself.
	 *
	 * @param credentials
	 *        The credentials of all requests, <code>null</code> for requests without credentials.
	 */
	McpClientConnection(String serverName, HttpMcpTransport transport, int toolTimeoutSeconds,
			CredentialProvider credentials) {
		this(serverName, transport, toolTimeoutSeconds, credentials, true);
	}

	private McpClientConnection(String serverName, McpTransportConfig transportConfig, int toolTimeoutSeconds,
			CredentialProvider credentials, boolean authenticateOwnRequests) {
		_serverName = serverName;
		_transportConfig = transportConfig;
		_credentials = credentials;
		_authenticateOwnRequests = authenticateOwnRequests;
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
			public CredentialHeaders ownRequestHeaders() {
				return McpClientConnection.this.ownRequestHeaders();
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
	 * The library asks for the new list by itself, see {@link #ownRequestHeaders()}.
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
		return headers();
	}

	/**
	 * The headers of a request that the library sends by itself, on the thread of the library.
	 */
	private CredentialHeaders ownRequestHeaders() {
		if (!_authenticateOwnRequests) {
			return _lastSucceeded;
		}
		if (_credentials == null) {
			return CredentialHeaders.NONE;
		}
		try {
			return headers();
		} catch (RuntimeException ex) {
			// E.g. the person removed the sign-in. The request fails at the server, and it carries
			// the credentials of nobody else.
			return CredentialHeaders.NONE;
		}
	}

	private CredentialHeaders headers() {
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

	/**
	 * Whether the server rejected the credentials of a request of the given failure (HTTP 401).
	 */
	static boolean isUnauthorized(Throwable failure) {
		return refusalStatus(failure) == HttpURLConnection.HTTP_UNAUTHORIZED;
	}

	/**
	 * The status with which the server refused a request of the given failure: HTTP 401 for missing
	 * or rejected credentials, HTTP 403 for missing rights, 0 for a failure of another kind.
	 */
	static int refusalStatus(Throwable failure) {
		return refusal(failure)
			.map(rejection -> rejection.getResponseInfo().statusCode())
			.orElse(0);
	}

	/**
	 * The scope that the server names as missing in the refusal of the given failure, from the
	 * <code>scope</code> of its <code>WWW-Authenticate</code> header (RFC 6750, error
	 * <code>insufficient_scope</code>), or <code>null</code> if it names none.
	 *
	 * <p>
	 * Only plain scope words are kept, at most {@link #MAX_SCOPES} of them: the header is text of
	 * the server, and the name of the scope goes on to the model.
	 * </p>
	 */
	static String missingScope(Throwable failure) {
		return refusal(failure)
			.flatMap(rejection -> rejection.getResponseInfo().headers().firstValue(WWW_AUTHENTICATE))
			.map(McpClientConnection::scopeOf)
			.orElse(null);
	}

	/**
	 * The words of the <code>scope</code> parameter of the given challenge, separated by a space;
	 * <code>null</code> when it has none that is a plain scope word.
	 */
	static String scopeOf(String challenge) {
		Matcher scope = SCOPE_PARAMETER.matcher(challenge);
		if (!scope.find()) {
			return null;
		}
		String words = Pattern.compile("\\s+").splitAsStream(scope.group(1))
			.filter(word -> SCOPE_WORD.matcher(word).matches())
			.limit(MAX_SCOPES)
			.collect(Collectors.joining(" "));
		return words.isEmpty() ? null : words;
	}

	private static Optional<McpHttpClientTransportAuthorizationException> refusal(Throwable failure) {
		return ExceptionUtil.getCauseChain(failure).stream()
			.filter(McpHttpClientTransportAuthorizationException.class::isInstance)
			.map(McpHttpClientTransportAuthorizationException.class::cast)
			.filter(rejection -> rejection.getResponseInfo() != null)
			.findFirst();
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
