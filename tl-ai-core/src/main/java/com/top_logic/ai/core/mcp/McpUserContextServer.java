/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceAuthorization;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInCheck;
import com.top_logic.service.signin.SignInCredentials;
import com.top_logic.service.signin.SignInMethod;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * An MCP server in the context of the person, an HTTP server with a {@link SignIn}.
 *
 * <p>
 * The server has no connection for all persons. Each person gets a connection of their own, see
 * {@link McpUserConnectionPool}. A person without a sign-in gets what the server lists without
 * sign-in, which the server is asked for only once, see {@link #anonymousTools()}.
 * </p>
 */
final class McpUserContextServer implements PersonalService {

	/**
	 * The longest time the check of a token the person entered waits for the server, see
	 * {@link #checkToken(String)}.
	 */
	static final Duration TOKEN_CHECK_TIMEOUT = Duration.ofSeconds(10);

	/**
	 * The longest time the build of an agent waits for the answer of the server to the question
	 * which tools it lists without a sign-in, see {@link #anonymousTools()}.
	 */
	static final Duration PROBE_TIMEOUT = Duration.ofSeconds(10);

	/**
	 * How long the server is not asked again after it gave no answer to this question, see
	 * {@link #anonymousTools()}.
	 */
	static final Duration PROBE_RETRY = Duration.ofMinutes(1);

	private final String _name;

	private final HttpMcpTransport _transport;

	private final int _toolTimeoutSeconds;

	/** The open connections of the persons. */
	private final McpUserConnectionPool _connections;

	/** The protocol revision the server speaks, for the connections of all persons. */
	private final McpServerProtocol _protocol = new McpServerProtocol();

	/**
	 * Guards the probe of the server. Never held while the server is asked, so that a server
	 * without an answer holds up no caller longer than {@link #probeTimeout()}.
	 */
	private final Object _probeLock = new Object();

	/**
	 * What the server listed without sign-in, empty when it refused. <code>null</code> before it
	 * answered.
	 */
	private volatile List<McpSchema.Tool> _anonymousTools;

	/**
	 * The probe that asks the server right now, <code>null</code> if none. Guarded by
	 * {@link #_probeLock}.
	 */
	private FutureTask<List<McpSchema.Tool>> _probe;

	/**
	 * When the last probe without an answer ended, in the time of {@link System#nanoTime()}.
	 * Guarded by {@link #_probeLock}; meaningless while {@link #_probeFailed} is false.
	 */
	private long _probeFailedAt;

	/** Whether a probe ended without an answer. Guarded by {@link #_probeLock}. */
	private boolean _probeFailed;

	/**
	 * Creates a {@link McpUserContextServer} for a transport with a {@link HttpMcpTransport#signIn()
	 * sign-in}.
	 *
	 * @param connections
	 *        The pool with the connections of the persons to this server.
	 */
	McpUserContextServer(String name, HttpMcpTransport transport, int toolTimeoutSeconds,
			McpUserConnectionPool connections) {
		_name = name;
		_transport = transport;
		_toolTimeoutSeconds = toolTimeoutSeconds;
		_connections = connections;
	}

	@Override
	public String name() {
		return _name;
	}

	@Override
	public SignIn<?> signIn() {
		return _transport.signIn();
	}

	@Override
	public ResKey kind() {
		return I18NConstants.SERVICE_KIND;
	}

	/**
	 * The address the stored sign-ins are bound to: the {@link #resource() address} of the endpoint.
	 */
	@Override
	public String address() {
		return resource().toString();
	}

	@Override
	public ServiceAuthorization discoverAuthorization() throws IOException {
		McpAuthorizationDiscovery.Result answer = _transport.discoverAuthorization();
		return new ServiceAuthorization(answer.issuer(), answer.scope(), answer.refused());
	}

	/**
	 * The address of the server as a resource for which an authorization server issues a token
	 * (RFC 8707): the address of its endpoint without query and fragment, which a resource
	 * indicator must not have.
	 */
	@Override
	public URI resource() {
		String url = _transport.url();
		int end = url.length();
		for (char separator : new char[] { '?', '#' }) {
			int index = url.indexOf(separator);
			if (index >= 0 && index < end) {
				end = index;
			}
		}
		return URI.create(url.substring(0, end));
	}

	/**
	 * A new connection of the given person to this server, not yet connected. Each of its requests
	 * carries the sign-in of the person and of nobody else.
	 */
	McpClientConnection newConnection(Person person) {
		return new McpClientConnection(_name, _transport, _toolTimeoutSeconds,
			effectiveSignIn().credentials(person, this, null), _protocol);
	}

	/**
	 * The tools the server lists without sign-in.
	 *
	 * <p>
	 * The server is asked once, without credentials. Only when it gives no answer is it asked again,
	 * but not before {@link #PROBE_RETRY} has passed: the build of every agent with this server asks
	 * for its tools. Callers that come while the question runs wait for the same answer, each at
	 * most {@link #probeTimeout()}. An answer that comes later counts for the next caller.
	 * </p>
	 *
	 * @return The tools, empty when the server refused the request (HTTP 401 or 403) or listed no
	 *         tools. <code>null</code> when the server gave no answer in time.
	 * @throws CancellationException
	 *         If the run of the caller was stopped while it waited.
	 */
	List<McpSchema.Tool> anonymousTools() {
		List<McpSchema.Tool> result = _anonymousTools;
		if (result != null) {
			return result;
		}
		FutureTask<List<McpSchema.Tool>> probe;
		synchronized (_probeLock) {
			if (_anonymousTools != null) {
				return _anonymousTools;
			}
			if (_probe == null) {
				if (_probeFailed && System.nanoTime() - _probeFailedAt < PROBE_RETRY.toNanos()) {
					return null;
				}
				_probe = startProbe();
			}
			probe = _probe;
		}
		Duration timeout = probeTimeout();
		try {
			return RunCancellationBinding.await(probe, timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException ex) {
			Logger.warn("MCP server '" + _name + "' did not say within " + timeout.toSeconds()
				+ " seconds which tools it lists without a sign-in.", McpUserContextServer.class);
			return null;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new CancellationException("The wait for the tools of MCP server '" + _name + "' was interrupted.");
		} catch (ExecutionException ex) {
			// The probe answers every failure of a request; this is an error of the MCP client.
			Throwable failure = ex.getCause();
			if (failure instanceof Error error) {
				throw error;
			}
			throw (RuntimeException) failure;
		}
	}

	/**
	 * The longest time a caller waits for the answer to the probe: {@link #PROBE_TIMEOUT}, or the
	 * timeout of a call to this server if that is shorter.
	 */
	private Duration probeTimeout() {
		if (_toolTimeoutSeconds > 0 && _toolTimeoutSeconds < PROBE_TIMEOUT.toSeconds()) {
			return Duration.ofSeconds(_toolTimeoutSeconds);
		}
		return PROBE_TIMEOUT;
	}

	private FutureTask<List<McpSchema.Tool>> startProbe() {
		FutureTask<List<McpSchema.Tool>> task = new FutureTask<>(this::probeAndRemember);
		Thread thread = new Thread(task, "mcp-probe");
		thread.setDaemon(true);
		thread.start();
		return task;
	}

	private List<McpSchema.Tool> probeAndRemember() {
		List<McpSchema.Tool> tools = null;
		try {
			tools = probe();
			return tools;
		} finally {
			synchronized (_probeLock) {
				_probe = null;
				if (tools != null) {
					_anonymousTools = tools;
				} else {
					_probeFailed = true;
					_probeFailedAt = System.nanoTime();
				}
			}
		}
	}

	/**
	 * Tests a token the person entered with one connect. The tokens of a sign-in with OAuth were just
	 * issued for this server, so they are taken as they are.
	 */
	@Override
	public SignInCheck check(Person person, String account, SignInCredentials credentials) {
		return effectiveSignIn().getMethod() == SignInMethod.TOKEN
			? checkToken(credentials.secret())
			: SignInCheck.ACCEPTED;
	}

	@Override
	public void disconnect(Person person, String account) {
		_connections.close(person, _name, null);
	}

	/**
	 * Waits for the renewal of a sign-in until the run of the calling thread is stopped.
	 */
	@Override
	public <T> T await(Future<T> result, long timeout, TimeUnit unit)
			throws InterruptedException, ExecutionException, TimeoutException {
		return RunCancellationBinding.await(result, timeout, unit);
	}

	/**
	 * Asks the server with one connect whether it accepts the given token.
	 *
	 * <p>
	 * The person waits for the answer in a window that handles no other command meanwhile. So the
	 * wait ends after {@link #TOKEN_CHECK_TIMEOUT}, or the timeout of a call to this server if that
	 * is shorter. A failure of the library may hold the request with its headers, so only the kind
	 * of such a failure is logged.
	 * </p>
	 *
	 * @return How the server answered. {@link SignInCheck#FAILED} also when the
	 *         server did not answer in time, and when the MCP client cannot run at all, e.g. because
	 *         the application has no JSON mapper of the MCP library on its class path.
	 * @throws CancellationException
	 *         If the waiting thread is interrupted. Its interrupt flag stays set.
	 */
	private SignInCheck checkToken(String token) {
		Duration timeout = tokenCheckTimeout();
		FutureTask<SignInCheck> check = new FutureTask<>(() -> connectWithToken(token));
		Thread thread = new Thread(check, "mcp-token-check");
		thread.setDaemon(true);
		thread.start();
		try {
			return check.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException ex) {
			check.cancel(true);
			Logger.warn("MCP server '" + _name + "' did not answer the check of a token within "
				+ timeout.toSeconds() + " seconds.", McpUserContextServer.class);
			return SignInCheck.FAILED;
		} catch (InterruptedException ex) {
			check.cancel(true);
			Thread.currentThread().interrupt();
			throw new CancellationException("The check of a token at MCP server '" + _name + "' was interrupted.");
		} catch (ExecutionException ex) {
			Throwable failure = ex.getCause();
			if (failure instanceof ServiceConfigurationError) {
				// The MCP client finds no implementation of a service of the library, e.g. no JSON
				// mapper. The message names the service, no request.
				Logger.error("Cannot check a token at MCP server '" + _name + "': " + failure.getMessage(),
					McpUserContextServer.class);
				return SignInCheck.FAILED;
			}
			if (failure instanceof Error error) {
				throw error;
			}
			throw (RuntimeException) failure;
		}
	}

	private Duration tokenCheckTimeout() {
		if (_toolTimeoutSeconds > 0 && _toolTimeoutSeconds < TOKEN_CHECK_TIMEOUT.toSeconds()) {
			return Duration.ofSeconds(_toolTimeoutSeconds);
		}
		return TOKEN_CHECK_TIMEOUT;
	}

	private SignInCheck connectWithToken(String token) {
		McpClientConnection connection = new McpClientConnection(_name, _transport, _toolTimeoutSeconds,
			request -> request.setHeader(CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER + " " + token),
			_protocol);
		try {
			connection.connect();
			return SignInCheck.ACCEPTED;
		} catch (CancellationException ex) {
			// The time of the check is up. Nobody waits for the thread any more, but it still closes
			// its connection, which needs the interrupt flag cleared.
			Thread.interrupted();
			throw ex;
		} catch (RuntimeException ex) {
			int status = McpClientConnection.refusalStatus(ex);
			if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
				Logger.info("MCP server '" + _name + "' did not accept a token (HTTP " + status + ").",
					McpUserContextServer.class);
				return SignInCheck.REJECTED;
			}
			Logger.warn("Failed to check a token at MCP server '" + _name + "': " + ex.getClass().getName(),
				McpUserContextServer.class);
			return SignInCheck.FAILED;
		} finally {
			connection.close();
		}
	}

	private List<McpSchema.Tool> probe() {
		McpClientConnection connection =
			new McpClientConnection(_name, _transport, (int) probeTimeout().toSeconds(), null, _protocol);
		try {
			connection.connect();
			return connection.tools();
		} catch (RuntimeException ex) {
			int status = McpClientConnection.refusalStatus(ex);
			if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
				Logger.info("MCP server '" + _name + "' lists its tools only after a sign-in.",
					McpUserContextServer.class);
				return List.of();
			}
			Logger.warn("Failed to ask MCP server '" + _name + "' for its tools without a sign-in: "
				+ ex.getMessage(), ex, McpUserContextServer.class);
			return null;
		} finally {
			connection.close();
		}
	}

}
