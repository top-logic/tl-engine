/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions behind the sign-in of the logged-in person at the MCP servers that run in
 * the context of the person, in the settings of the person under "Connected applications".
 *
 * <p>
 * They act for the logged-in person only: a person signs in for themselves. The token passes
 * {@link #withToken(String, String)} on to the {@link McpServerRegistry} and goes nowhere else: not
 * into a result, an error or the log.
 * </p>
 *
 * @see McpServerRegistry#signInWithToken(Person, String, String)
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
	 * The MCP servers at which the logged-in person can sign in with a token now: the servers in
	 * the context of the person whose sign-in takes a token, at which the person has no usable
	 * sign-in.
	 *
	 * <p>
	 * Example: <code>mcpSignInServers()</code>
	 * </p>
	 *
	 * @return The names of the servers as configured, see {@link #label(String)} for what the
	 *         person calls them.
	 */
	@Label("MCP servers to sign in to with a token")
	@SideEffectFree
	public static List<String> servers() {
		McpServerRegistry registry = registry();
		Person person = TLContext.currentUser();
		if (registry == null || person == null) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (String server : registry.getServerNames()) {
			if (takesToken(registry, server) && !registry.isSignedIn(person, server)) {
				result.add(server);
			}
		}
		return result;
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

	/**
	 * Signs the logged-in person in at the given MCP server with the given token, if the server
	 * accepts it.
	 *
	 * <p>
	 * The server is asked with the token before anything is stored. An earlier sign-in of the
	 * person there is replaced.
	 * </p>
	 *
	 * <p>
	 * Example: <code>mcpSignInWithToken($server, $token)</code>
	 * </p>
	 *
	 * @param server
	 *        The name of the server as configured.
	 * @param token
	 *        The token the service issued to the person.
	 * @return Always <code>true</code>; a refusal is an error, not a <code>false</code>.
	 * @throws TopLogicException
	 *         If the server refused the token or gave no answer, or takes no sign-in with a token.
	 *         The error names the service, never the token.
	 *
	 * @see McpServerRegistry#signInWithToken(Person, String, String)
	 */
	@Label("Sign in at an MCP server with a token")
	public static boolean withToken(@Mandatory String server, String token) {
		Person person = TLContext.currentUser();
		if (person == null) {
			throw new TopLogicException(I18NConstants.ERROR_SIGN_IN_WITHOUT_PERSON);
		}
		McpServerRegistry registry = registry();
		if (registry == null || !takesToken(registry, server)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_TOKEN_SIGN_IN__SERVER.fill(server));
		}
		return switch (registry.signInWithToken(person, server, token)) {
			case ACCEPTED -> true;
			case REJECTED -> throw new TopLogicException(
				I18NConstants.ERROR_TOKEN_REJECTED__SERVICE.fill(registry.getLabel(server)));
			case FAILED -> throw new TopLogicException(
				I18NConstants.ERROR_TOKEN_NOT_CHECKED__SERVICE.fill(registry.getLabel(server)));
		};
	}

	private static boolean takesToken(McpServerRegistry registry, String server) {
		SignIn<?> signIn = registry.getSignIn(server);
		return signIn != null && signIn.getMethod() == McpSignInMethod.TOKEN;
	}

	private static McpServerRegistry registry() {
		return McpServerRegistry.Module.INSTANCE.isActive() ? McpServerRegistry.getInstance() : null;
	}

}
