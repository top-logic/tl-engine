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
import com.top_logic.service.signin.OAuthSignIn;
import com.top_logic.service.signin.PersonalService;
import com.top_logic.service.signin.ServiceAuthorization;
import com.top_logic.service.signin.SignIn;
import com.top_logic.service.signin.SignInMethod;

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
	private volatile SignInMethod _method;

	/**
	 * Creates an {@link AutomaticSignIn} from configuration.
	 */
	@CalledByReflection
	public AutomaticSignIn(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public SignIn<?> effective(PersonalService server) {
		if (!_asked) {
			ServiceAuthorization authorization = authorization(server);
			SignInMethod method = authorization.issuer() != null ? SignInMethod.OAUTH
				: authorization.refused() ? SignInMethod.TOKEN : null;
			Logger.info("MCP server '" + server.name() + "' takes "
				+ (method == null ? "no sign-in" : "a sign-in with " + method) + ".", AutomaticSignIn.class);
			_method = method;
			_asked = true;
		}
		return this;
	}

	/**
	 * @throws IllegalStateException
	 *         Before the server was asked, see {@link #effective(PersonalService)}.
	 */
	@Override
	public SignInMethod getMethod() {
		if (!_asked) {
			throw new IllegalStateException("The server was not asked for its sign-in yet.");
		}
		return _method;
	}

	@Override
	public CredentialProvider credentials(Person person, PersonalService server, String account) {
		SignInMethod method = getMethod();
		if (method == null) {
			// The server takes requests without sign-in.
			return request -> {
				// Nothing to add.
			};
		}
		return method == SignInMethod.TOKEN ? tokenCredentials(person, server, account)
			: super.credentials(person, server, account);
	}

}
