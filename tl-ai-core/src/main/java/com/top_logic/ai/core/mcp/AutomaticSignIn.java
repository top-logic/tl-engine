/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Sign-in in the way the server expects: with OAuth, if the server names an authorization server
 * (MCP authorization, RFC 9728), else with a token the person enters.
 *
 * <p>
 * The application asks the server once, when a person first needs the sign-in. A configured
 * {@link Config#getIssuer() issuer} means OAuth without asking. The options of
 * {@link OAuthSignIn} apply to a sign-in with OAuth, the {@link Config#getHint() hint} to one with a
 * token.
 * </p>
 *
 * <pre>
 * &lt;transport url="https://mcp.example.com/mcp"&gt;
 *   &lt;sign-in/&gt;
 * &lt;/transport&gt;
 * </pre>
 */
@InApp
@Label("Detect automatically")
public class AutomaticSignIn extends OAuthSignIn {

	/**
	 * Configuration options for {@link AutomaticSignIn}.
	 */
	@DisplayOrder({ Config.LABEL, Config.DESCRIPTION, Config.HINT, Config.ISSUER, Config.SCOPE, Config.CLIENT_ID,
		Config.CLIENT_AUTHENTICATION })
	public interface Config<I extends AutomaticSignIn> extends OAuthSignIn.Config<I>, TokenHintConfig {
		// Options of both ways.
	}

	/** How the server expects a person to sign in, <code>null</code> until it was asked. */
	private volatile McpSignInMethod _method;

	/**
	 * Creates an {@link AutomaticSignIn} from configuration.
	 */
	@CalledByReflection
	public AutomaticSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	SignIn<?> effective(McpUserContextServer server) {
		if (_method == null) {
			McpSignInMethod method =
				authorization(server).issuer() != null ? McpSignInMethod.OAUTH : McpSignInMethod.TOKEN;
			Logger.info("MCP server '" + server.name() + "' takes a sign-in with " + method + ".",
				AutomaticSignIn.class);
			_method = method;
		}
		return this;
	}

	/**
	 * @throws IllegalStateException
	 *         Before the server was asked, see {@link #effective(McpUserContextServer)}.
	 */
	@Override
	public McpSignInMethod getMethod() {
		McpSignInMethod method = _method;
		if (method == null) {
			throw new IllegalStateException("The server was not asked for its sign-in yet.");
		}
		return method;
	}

	@Override
	ResKey hint() {
		return _method == McpSignInMethod.TOKEN ? super.hint() : null;
	}

	@Override
	CredentialProvider credentials(Person person, McpUserContextServer server) {
		return getMethod() == McpSignInMethod.TOKEN ? tokenCredentials(person, server)
			: super.credentials(person, server);
	}

}
