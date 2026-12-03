/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.util.List;
import java.util.concurrent.CancellationException;

import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.knowledge.wrap.person.Person;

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
final class McpUserContextServer {

	private final String _name;

	private final HttpMcpTransport _transport;

	private final int _toolTimeoutSeconds;

	private final Object _probeLock = new Object();

	/**
	 * What the server listed without sign-in, empty when it refused. <code>null</code> before it
	 * answered.
	 */
	private volatile List<McpSchema.Tool> _anonymousTools;

	/**
	 * Creates a {@link McpUserContextServer}.
	 *
	 * @param name
	 *        The name of the server as configured.
	 * @param transport
	 *        The transport of the server, with a {@link HttpMcpTransport#signIn() sign-in}.
	 * @param toolTimeoutSeconds
	 *        The timeout of a call to the server.
	 */
	McpUserContextServer(String name, HttpMcpTransport transport, int toolTimeoutSeconds) {
		_name = name;
		_transport = transport;
		_toolTimeoutSeconds = toolTimeoutSeconds;
	}

	/**
	 * The name of the server as configured.
	 */
	String name() {
		return _name;
	}

	/**
	 * How a person signs in at the server.
	 */
	SignIn<?> signIn() {
		return _transport.signIn();
	}

	/**
	 * A new connection of the given person to this server, not yet connected. Each of its requests
	 * carries the sign-in of the person and of nobody else.
	 */
	McpClientConnection newConnection(Person person) {
		return new McpClientConnection(_name, _transport, _toolTimeoutSeconds, signIn().credentials(person, _name));
	}

	/**
	 * The tools the server lists without sign-in.
	 *
	 * <p>
	 * The server is asked once, with a connection of its own that sends no credentials and is
	 * closed right after. Only when it gives no answer, e.g. because it is not reachable, the next
	 * call asks again.
	 * </p>
	 *
	 * @return The tools, empty when the server refused the request (HTTP 401 or 403) or listed no
	 *         tools. <code>null</code> when the server gave no answer.
	 */
	List<McpSchema.Tool> anonymousTools() {
		List<McpSchema.Tool> result = _anonymousTools;
		if (result != null) {
			return result;
		}
		synchronized (_probeLock) {
			if (_anonymousTools == null) {
				_anonymousTools = probe();
			}
			return _anonymousTools;
		}
	}

	/**
	 * Asks the server with the given token whether it accepts it: one connect, which opens an MCP
	 * session and lists the tools, then the connection is closed again.
	 *
	 * <p>
	 * The token goes into no log line. A failure of the library may hold the request with its
	 * headers, so only the kind of such a failure is logged.
	 * </p>
	 *
	 * @param token
	 *        The token the person entered.
	 * @return How the server answered.
	 */
	McpServerRegistry.TokenCheck checkToken(String token) {
		McpClientConnection connection = new McpClientConnection(_name, _transport, _toolTimeoutSeconds,
			request -> request.setHeader(CredentialProvider.AUTHORIZATION, CredentialProvider.BEARER + " " + token));
		try {
			connection.connect();
			return McpServerRegistry.TokenCheck.ACCEPTED;
		} catch (CancellationException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			int status = McpClientConnection.refusalStatus(ex);
			if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
				Logger.info("MCP server '" + _name + "' did not accept a token (HTTP " + status + ").",
					McpUserContextServer.class);
				return McpServerRegistry.TokenCheck.REJECTED;
			}
			Logger.warn("Failed to check a token at MCP server '" + _name + "': " + ex.getClass().getName(),
				McpUserContextServer.class);
			return McpServerRegistry.TokenCheck.FAILED;
		} finally {
			connection.close();
		}
	}

	private List<McpSchema.Tool> probe() {
		McpClientConnection connection = new McpClientConnection(_name, _transport, _toolTimeoutSeconds, null);
		try {
			connection.connect();
			return connection.tools();
		} catch (CancellationException ex) {
			// The run was stopped: no answer.
			throw ex;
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
