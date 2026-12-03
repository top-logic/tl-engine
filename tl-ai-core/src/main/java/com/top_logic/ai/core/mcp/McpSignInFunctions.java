/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;

/**
 * TL-Script functions that describe the sign-in of the logged-in person at the MCP servers that run
 * in the context of the person, for the settings of the person under "Connected applications".
 *
 * <p>
 * They only read: which servers there are, what a person calls them, how a person signs in there
 * and where a person gets a token. None of them takes or returns a token, and none of them starts
 * or completes a sign-in. A script runs as the person, also the script of an agent, so a function
 * that stored a sign-in would let an agent store a token of an account of its choice for the
 * person. The dialog of the settings signs in through the {@link McpSignInWithTokenAction} and the
 * {@link McpSignInWithOAuthAction} instead.
 * </p>
 */
@ScriptPrefix("mcpSignIn")
public class McpSignInFunctions extends TLScriptFunctions {

	/**
	 * Whether the application has an MCP server that runs in the context of the person, at which a
	 * person signs in.
	 *
	 * <p>
	 * Example: <code>mcpSignInAvailable()</code>
	 * </p>
	 *
	 * @return Whether a person can sign in at a server here, now or later.
	 */
	@Label("Whether there are MCP servers to sign in to")
	@SideEffectFree
	public static boolean available() {
		McpServerRegistry registry = registry();
		return registry != null && registry.getServerNames().stream().anyMatch(registry::isUserContext);
	}

	/**
	 * The MCP servers at which the logged-in person can sign in now: the servers in the context of
	 * the person at which the person has no usable sign-in.
	 *
	 * <p>
	 * Example: <code>mcpSignInServers()</code>
	 * </p>
	 *
	 * @return The names of the servers as configured, see {@link #label(String)} for what the
	 *         person calls them.
	 */
	@Label("MCP servers to sign in to")
	@SideEffectFree
	public static List<String> servers() {
		McpServerRegistry registry = registry();
		Person person = TLContext.currentUser();
		if (registry == null || person == null) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (String server : registry.getServerNames()) {
			if (registry.isUserContext(server) && !registry.isSignedIn(person, server)) {
				result.add(server);
			}
		}
		return result;
	}

	/**
	 * Whether a person signs in at the given MCP server with a token. Otherwise the sign-in opens
	 * the page of the service (OAuth).
	 *
	 * <p>
	 * Example: <code>mcpSignInTakesToken($server)</code>
	 * </p>
	 *
	 * @param server
	 *        The name of the server as configured.
	 * @return <code>false</code> also for a server that does not run in the context of the person.
	 */
	@Label("Whether the sign-in at an MCP server takes a token")
	@SideEffectFree
	public static boolean takesToken(String server) {
		McpServerRegistry registry = registry();
		return registry != null && server != null && registry.takesToken(server);
	}

	/**
	 * What a person calls the given MCP server.
	 *
	 * <p>
	 * Example: <code>mcpSignInLabel($server)</code>
	 * </p>
	 *
	 * @param server
	 *        The name of the server as configured.
	 * @return The label of the sign-in of the server, else its name.
	 */
	@Label("Name of an MCP server for the person")
	@SideEffectFree
	public static ResKey label(String server) {
		McpServerRegistry registry = registry();
		return registry == null ? ResKey.text(server) : registry.getLabel(server);
	}

	/**
	 * Where a person gets the token or account to sign in at the given MCP server with.
	 *
	 * <p>
	 * Example: <code>mcpSignInHint($server)</code>
	 * </p>
	 *
	 * @param server
	 *        The name of the server as configured.
	 * @return The hint of the sign-in of the server, <code>null</code> if it has none.
	 */
	@Label("Hint for the sign-in at an MCP server")
	@SideEffectFree
	public static ResKey hint(String server) {
		McpServerRegistry registry = registry();
		SignIn<?> signIn = registry == null || server == null ? null : registry.getSignIn(server);
		return signIn == null ? null : signIn.getConfig().getHint();
	}

	private static McpServerRegistry registry() {
		return McpServerRegistry.Module.INSTANCE.isActive() ? McpServerRegistry.getInstance() : null;
	}

}
