/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeoutException;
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
import com.top_logic.service.signin.PersonalConnectionPool;

import io.modelcontextprotocol.client.transport.McpHttpClientTransportAuthorizationException;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.modern.client.McpTimeoutException;
import io.modelcontextprotocol.modern.client.transport.McpClientTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpStatusException;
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
 * The connection finds out which kind of protocol revision the server speaks, see
 * {@link McpServerProtocol}. It first asks with a request of the revision 2026-07-28
 * (<code>server/discover</code>). When the answer shows that the server does not know this
 * revision, or a server that runs as a process does not answer, it opens a session
 * (<code>initialize</code>).
 * </p>
 *
 * <p>
 * For each call of the client (server/discover, initialize, tools/list, tools/call), the credential
 * provider runs on the thread of the caller, before the wait for the server, see
 * {@link #send(Supplier)}.
 * </p>
 *
 * <p>
 * The library also sends requests by itself, with no caller: a new initialize after the server
 * forgot the session, the subscription to changes of the tools, or a tools/list after the server
 * said that its tools changed. A connection
 * for all persons gives them the headers of the last call that succeeded. A connection with
 * credentials of its own, e.g. those of one person, runs its credential provider for each of them
 * on the thread of the library.
 * </p>
 */
class McpClientConnection implements PersonalConnectionPool.Connection {

	/** The name with which the application introduces itself to a server. */
	static final String CLIENT_NAME = "tl-ai";

	/** The version with which the application introduces itself to a server. */
	static final String CLIENT_VERSION = "1.0.0";

	/** The timeout of a request to a server without a configured timeout. */
	private static final int DEFAULT_TIMEOUT_SECONDS = 60;

	/**
	 * The longest time a server that runs as a process gets to answer <code>server/discover</code>:
	 * one of an older revision may ignore a request before <code>initialize</code>.
	 */
	private static final Duration PROCESS_PROBE_TIMEOUT = Duration.ofSeconds(20);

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

	/** What is known about the server, shared by all connections to it. */
	private final McpServerProtocol _protocol;

	/** The client, <code>null</code> while not connected. */
	private volatile McpProtocolClient _client;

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
			transportConfig instanceof HttpMcpTransport http ? http.credentials() : null, false,
			new McpServerProtocol());
	}

	/**
	 * Creates a new connection whose requests carry the given credentials, e.g. those of one
	 * person, also the requests that the library sends by itself.
	 *
	 * @param credentials
	 *        The credentials of all requests, <code>null</code> for requests without credentials.
	 * @param protocol
	 *        What is known about the server, shared by all connections to it.
	 */
	McpClientConnection(String serverName, HttpMcpTransport transport, int toolTimeoutSeconds,
			CredentialProvider credentials, McpServerProtocol protocol) {
		this(serverName, transport, toolTimeoutSeconds, credentials, true, protocol);
	}

	private McpClientConnection(String serverName, McpTransportConfig transportConfig, int toolTimeoutSeconds,
			CredentialProvider credentials, boolean authenticateOwnRequests, McpServerProtocol protocol) {
		_serverName = serverName;
		_transportConfig = transportConfig;
		_credentials = credentials;
		_authenticateOwnRequests = authenticateOwnRequests;
		_protocol = protocol;
		_toolTimeoutSeconds = toolTimeoutSeconds;
	}

	/**
	 * Connects to the MCP server and discovers available tools.
	 *
	 * @throws RuntimeException
	 *         if the connection or initialization fails
	 */
	@Override
	public void connect() {
		try {
			_client = openClient();
			refreshTools();
			_client.watchTools();
		} catch (RuntimeException | Error ex) {
			// A connection that failed is not kept by anybody, so nobody else closes its client.
			close();
			throw ex;
		}

		Logger.info("Connected to MCP server '" + _serverName + "', discovered "
			+ _tools.size() + " tools.", McpClientConnection.class);
	}

	/**
	 * Opens a client of the revision the server speaks, and finds out first which one that is if it
	 * is not known.
	 */
	private McpProtocolClient openClient() {
		boolean knownSession = _protocol.kind() == McpServerProtocol.Kind.SESSION;
		if (!knownSession) {
			McpProtocolClient stateless = openStateless();
			if (stateless != null) {
				return stateless;
			}
		}
		try {
			return openSession();
		} catch (CancellationException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			if (!knownSession || refusalStatus(ex) != 0) {
				throw ex;
			}
			// The server may have been updated since: it no longer knows sessions.
			_protocol.setKind(null);
			McpProtocolClient stateless = openStateless();
			if (stateless == null) {
				throw ex;
			}
			return stateless;
		}
	}

	/**
	 * Opens a client of the revision 2026-07-28.
	 *
	 * @return <code>null</code> if the server or the transport does not know this revision.
	 */
	private McpProtocolClient openStateless() {
		McpClientTransport transport = _transportConfig.createStatelessTransport(new TransportOwner());
		if (transport == null) {
			return null;
		}
		boolean process = !(_transportConfig instanceof HttpMcpTransport);
		StatelessMcpClient client =
			new StatelessMcpClient(_serverName, transport, requestTimeout(), this::onToolsChanged);
		try {
			if (process) {
				send(() -> client.open().timeout(probeTimeout()));
			} else {
				send(client::open);
			}
		} catch (CancellationException | Error ex) {
			closeClient(client);
			throw ex;
		} catch (RuntimeException ex) {
			closeClient(client);
			if (StatelessMcpClient.isOtherRevision(ex) || process && isTimeout(ex)) {
				return null;
			}
			throw ex;
		}
		_protocol.setKind(client.kind());
		return client;
	}

	/**
	 * Opens a session of a revision up to 2025-11-25.
	 */
	private McpProtocolClient openSession() {
		SessionMcpClient client = new SessionMcpClient(_transportConfig.createTransport(new TransportOwner()),
			requestTimeout(), this::onToolsChanged);
		try {
			send(client::open);
		} catch (RuntimeException | Error ex) {
			closeClient(client);
			throw ex;
		}
		_protocol.setKind(client.kind());
		return client;
	}

	private Duration requestTimeout() {
		return Duration.ofSeconds(_toolTimeoutSeconds > 0 ? _toolTimeoutSeconds : DEFAULT_TIMEOUT_SECONDS);
	}

	private Duration probeTimeout() {
		Duration timeout = requestTimeout();
		return timeout.compareTo(PROCESS_PROBE_TIMEOUT) < 0 ? timeout : PROCESS_PROBE_TIMEOUT;
	}

	private static boolean isTimeout(RuntimeException failure) {
		return ExceptionUtil.getCauseChain(failure).stream().anyMatch(
			cause -> cause instanceof TimeoutException || cause instanceof McpTimeoutException);
	}

	/**
	 * What the transports of this connection take from it.
	 */
	private final class TransportOwner implements HttpMcpTransport.CredentialState {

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
			synchronized (McpClientConnection.this) {
				if (_httpClients == null) {
					_httpClients = new TrackingHttpClientBuilder();
				}
				return _httpClients;
			}
		}
	}

	/**
	 * Refreshes the cached tool list from the MCP server.
	 */
	private void refreshTools() {
		_tools = List.copyOf(send(_client::listTools));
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
	 * Sends a call of a tool to this server.
	 *
	 * <p>
	 * When the server turns out to speak another kind of revision than before, e.g. after an
	 * update, the connection opens anew and sends the call once more: a server does not process a
	 * call of a revision it does not know. A call that goes on with an earlier one is not sent anew,
	 * because its answers belong to a revision the server no longer speaks.
	 * </p>
	 *
	 * @return The result, or the questions of the server.
	 * @throws CancellationException
	 *         See {@link #send(Supplier)}.
	 */
	McpToolOutcome callTool(McpToolCall call) {
		McpProtocolClient client = _client;
		if (client == null) {
			throw new IllegalStateException("The connection to MCP server '" + _serverName + "' is closed.");
		}
		try {
			return send(() -> client.callTool(call));
		} catch (CancellationException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			if (call.isContinuation() || refusalStatus(ex) != 0 || !client.mayHaveChanged(ex)) {
				throw ex;
			}
			McpProtocolClient other = otherClient(client);
			if (other == null) {
				throw ex;
			}
			return send(() -> other.callTool(call));
		}
	}

	/**
	 * Replaces the given client, whose call failed, if the server speaks another kind of revision by
	 * now.
	 *
	 * @return The client to use from now on, <code>null</code> if the server did not change, or if
	 *         that cannot be found out.
	 */
	private McpProtocolClient otherClient(McpProtocolClient failed) {
		McpProtocolClient current = _client;
		if (current != failed) {
			// Another call found out already, or the connection was closed.
			return current;
		}
		McpProtocolClient other;
		try {
			other = openStateless();
			if (other == null && failed.kind() == McpServerProtocol.Kind.STATELESS) {
				other = openSession();
			}
		} catch (CancellationException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			// The failure of the call tells more.
			return null;
		}
		if (other == null || other.kind() == failed.kind()) {
			closeClient(other);
			return null;
		}
		McpProtocolClient unused;
		synchronized (this) {
			if (_client == failed) {
				_client = other;
				unused = failed;
			} else {
				unused = other;
				other = _client;
			}
		}
		closeClient(unused);
		if (other != null && unused == failed) {
			Logger.info("MCP server '" + _serverName + "' speaks another protocol revision by now.",
				McpClientConnection.class);
			refreshTools();
			other.watchTools();
		}
		return other;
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
			.map(Refusal::status)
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
			.flatMap(rejection -> rejection.headers().firstValue(WWW_AUTHENTICATE))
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

	/** The answer with which a server refused a request for missing credentials or rights. */
	private record Refusal(int status, HttpHeaders headers) {
		// Pure data.
	}

	private static Optional<Refusal> refusal(Throwable failure) {
		for (Throwable cause : ExceptionUtil.getCauseChain(failure)) {
			if (cause instanceof McpHttpClientTransportAuthorizationException answer
				&& answer.getResponseInfo() != null) {
				return Optional.of(
					new Refusal(answer.getResponseInfo().statusCode(), answer.getResponseInfo().headers()));
			}
			if (cause instanceof McpHttpStatusException answer && StatelessMcpClient.isRefusal(answer)) {
				return Optional.of(new Refusal(answer.statusCode(), answer.headers()));
			}
		}
		return Optional.empty();
	}

	/**
	 * Closes the connection gracefully.
	 */
	@Override
	public void close() {
		McpProtocolClient client;
		synchronized (this) {
			client = _client;
			_client = null;
		}
		_tools = Collections.emptyList();
		try {
			closeClient(client);
		} finally {
			// Also when the library fails with an error: nobody else ends the HTTP client.
			closeHttpClients();
		}
	}

	/**
	 * Closes the given client, <code>null</code> for none.
	 */
	private void closeClient(McpProtocolClient client) {
		if (client == null) {
			return;
		}
		try {
			client.close();
		} catch (Exception e) {
			Logger.warn("Error closing MCP client for '" + _serverName + "': "
				+ e.getMessage(), McpClientConnection.class);
		}
	}

	/**
	 * Ends the HTTP clients of the transports, which the library leaves open.
	 */
	private void closeHttpClients() {
		TrackingHttpClientBuilder httpClients;
		synchronized (this) {
			httpClients = _httpClients;
			_httpClients = null;
		}
		if (httpClients != null) {
			httpClients.close();
		}
	}

	/**
	 * The kind of protocol revision the open client speaks, <code>null</code> while not connected.
	 */
	McpServerProtocol.Kind kind() {
		McpProtocolClient client = _client;
		return client == null ? null : client.kind();
	}

	/**
	 * Whether the client is connected and initialized.
	 */
	@Override
	public boolean isConnected() {
		McpProtocolClient client = _client;
		return client != null && client.isOpen();
	}
}
