/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.net.HttpURLConnection;
import java.util.concurrent.CancellationException;
import java.util.function.Function;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.PersonalConnectionPool;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.SignInRequiredException;

/**
 * The open connections of persons to MCP servers in the context of the person, one per person and
 * server, each with an MCP session of its own.
 */
final class McpUserConnectionPool extends PersonalConnectionPool<McpClientConnection> {

	/**
	 * Creates a pool of at most the given number of connections, over all persons and servers, each
	 * closing after the given seconds without use.
	 */
	McpUserConnectionPool(int maxConnections, int idleSeconds) {
		super("tl-ai-mcp-user-connections", maxConnections, idleSeconds);
	}

	/**
	 * Runs the given action with the connection of the given person to the given server.
	 *
	 * <p>
	 * When the person has no usable sign-in, or the server rejects it (HTTP 401), the connection
	 * closes, so that the next call after a new sign-in starts a new session.
	 * </p>
	 *
	 * @throws SignInRequiredException
	 *         If the person has no usable sign-in at the server, or the server rejected it.
	 * @throws McpPermissionDeniedException
	 *         If the account of the person lacks a permission (HTTP 403).
	 * @see #use(Person, PersonalService, String, java.util.function.Supplier, Function)
	 */
	<T> T use(Person person, McpUserContextServer server, Function<McpClientConnection, T> action) {
		return use(person, server, null, () -> server.newConnection(person), action);
	}

	@Override
	protected RuntimeException failure(PersonalService service, RuntimeException ex) {
		if (ex instanceof SignInRequiredException || ex instanceof CancellationException) {
			return ex;
		}
		// Without the failure of the library as cause: it holds the token.
		return switch (McpClientConnection.refusalStatus(ex)) {
			case HttpURLConnection.HTTP_UNAUTHORIZED -> new SignInRequiredException(service.name(), null, true);
			// The sign-in is valid and the connection stays: the account lacks a permission.
			case HttpURLConnection.HTTP_FORBIDDEN ->
				new McpPermissionDeniedException(service.name(), McpClientConnection.missingScope(ex));
			default -> ex;
		};
	}

}
