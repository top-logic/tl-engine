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
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Sign-in in the way the server expects: with OAuth, if the server names an authorization server
 * (MCP authorization, RFC 9728), else with a token the person enters if the server refuses a
 * request without one, else none.
 *
 * <p>
 * The application asks the server once, when the server is first used. A configured
 * {@link Config#getIssuer() issuer} means OAuth without asking. The options of
 * {@link OAuthSignIn} apply to a sign-in with OAuth. A server that answers without sign-in is used
 * by each person without one.
 * </p>
 *
 * <p>
 * This is the sign-in of a server that names none:
 * </p>
 *
 * <pre>
 * &lt;transport url="https://mcp.example.com/mcp"/&gt;
 * </pre>
 */
@InApp
@Label("Detect automatically")
public class AutomaticSignIn extends OAuthSignIn {

	/**
	 * Configuration options for {@link AutomaticSignIn}.
	 */
	@DisplayOrder({ Config.LABEL, Config.DESCRIPTION, Config.HINT, Config.ISSUER, Config.SCOPE, Config.CLIENT_ID,
		Config.CLIENT_AUTHENTICATION, Config.AUTHORIZATION_PARAMETERS })
	public interface Config<I extends AutomaticSignIn> extends OAuthSignIn.Config<I> {
		// Options of both ways.
	}

	/** Whether the server was asked, see {@link #_method}. */
	private volatile boolean _asked;

	/**
	 * How the server expects a person to sign in, <code>null</code> for no sign-in. Valid once
	 * {@link #_asked} is set.
	 */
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
		if (!_asked) {
			Authorization authorization = authorization(server);
			McpSignInMethod method = authorization.issuer() != null ? McpSignInMethod.OAUTH
				: authorization.refused() ? McpSignInMethod.TOKEN : null;
			Logger.info("MCP server '" + server.name() + "' takes "
				+ (method == null ? "no sign-in" : "a sign-in with " + method) + ".", AutomaticSignIn.class);
			_method = method;
			_asked = true;
		}
		return this;
	}

	/**
	 * @throws IllegalStateException
	 *         Before the server was asked, see {@link #effective(McpUserContextServer)}.
	 */
	@Override
	public McpSignInMethod getMethod() {
		if (!_asked) {
			throw new IllegalStateException("The server was not asked for its sign-in yet.");
		}
		return _method;
	}

	@Override
	CredentialProvider credentials(Person person, McpUserContextServer server) {
		McpSignInMethod method = getMethod();
		if (method == null) {
			// The server takes requests without sign-in.
			return request -> {
				// Nothing to add.
			};
		}
		return method == McpSignInMethod.TOKEN ? tokenCredentials(person, server)
			: super.credentials(person, server);
	}

}
