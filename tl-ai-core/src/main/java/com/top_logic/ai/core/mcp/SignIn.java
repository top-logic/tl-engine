/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * How each person signs in at an MCP server that runs in the context of the person.
 *
 * <p>
 * An HTTP server with a sign-in has no account for all persons. Each request carries the sign-in
 * of the person the agent works for, which the {@link McpSignInService} keeps.
 * </p>
 *
 * @see HttpMcpTransport.Config#getSignIn()
 * @see AutomaticSignIn
 * @see TokenSignIn
 * @see OAuthSignIn
 */
public abstract class SignIn<C extends SignIn.Config<?>> extends AbstractConfiguredInstance<C> {

	/**
	 * Configuration options for {@link SignIn}.
	 */
	public interface Config<I extends SignIn<?>> extends PolymorphicConfiguration<I> {

		/** Configuration property name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration property name for {@link #getDescription()}. */
		String DESCRIPTION = "description";

		/** Configuration property name for {@link #getHint()}. */
		String HINT = "hint";

		/**
		 * The name of the service in front of a person, e.g. when the chat asks the person to
		 * sign in, and in the list of connected applications.
		 *
		 * <p>
		 * Without it, the person sees the name of the server.
		 * </p>
		 */
		@Name(LABEL)
		@Nullable
		ResKey getLabel();

		/**
		 * What the server offers, in one sentence for the language model.
		 *
		 * <p>
		 * With it, an agent knows the server even when the server lists its tools only after a
		 * person signed in. Without it, the agent knows only the name of the server.
		 * </p>
		 */
		@Name(DESCRIPTION)
		@Nullable
		String getDescription();

		/**
		 * A note for the person who signs in, e.g. which account to use, or the page of the service
		 * on which the person creates a token.
		 *
		 * <p>
		 * Shown when the chat asks the person to sign in.
		 * </p>
		 */
		@Name(HINT)
		@Nullable
		ResKey getHint();

	}

	/**
	 * Creates a {@link SignIn} from configuration.
	 */
	protected SignIn(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * How the sign-ins made this way are stored.
	 *
	 * @return <code>null</code> for a server that takes no sign-in, see {@link AutomaticSignIn}.
	 */
	public abstract McpSignInMethod getMethod();

	/**
	 * Whether the configuration has all that a sign-in needs. A server whose sign-in is not set up
	 * is left out, see {@link McpServerRegistry#isSetUp(String)}.
	 */
	boolean isSetUp() {
		return true;
	}

	/**
	 * Whether a person must sign in before the agent of the person uses the server.
	 */
	boolean required() {
		return getMethod() != null;
	}

	/**
	 * The sign-in that the given server takes.
	 *
	 * <p>
	 * This sign-in itself, unless it finds out from the server which sign-in it expects, see
	 * {@link AutomaticSignIn}.
	 * </p>
	 *
	 * @throws com.top_logic.basic.exception.I18NRuntimeException
	 *         If the server cannot be asked.
	 */
	SignIn<?> effective(McpUserContextServer server) {
		return this;
	}

	/**
	 * The {@link Config#getHint() note} for the person who signs in, <code>null</code> for none.
	 */
	ResKey hint() {
		return getConfig().getHint();
	}

	/**
	 * The credentials of the requests of the given person to the given server.
	 *
	 * <p>
	 * They read the sign-in of the person for each request, so a new or removed sign-in counts from
	 * the next request on. They may run on a thread of the MCP library, which has no context of the
	 * application.
	 * </p>
	 *
	 * @return Credentials that throw a {@link McpSignInRequiredException} when the person has no
	 *         usable sign-in at the server.
	 */
	CredentialProvider credentials(Person person, McpUserContextServer server) {
		return tokenCredentials(person, server);
	}

	/**
	 * Credentials that send the stored token of the person as bearer token.
	 */
	static CredentialProvider tokenCredentials(Person person, McpUserContextServer server) {
		McpSignInTarget target = server.signInTarget();
		return request -> request.setHeader(CredentialProvider.AUTHORIZATION,
			CredentialProvider.BEARER + " " + storedTokens(person, target).accessToken());
	}

	/**
	 * Whether the given person has a sign-in at the given target that can be decrypted.
	 *
	 * @throws McpSignInService.KeyUnavailableException
	 *         If the key of the sign-ins is not available: then it cannot be said.
	 */
	static boolean isUsable(Person person, McpSignInTarget target) {
		try {
			storedTokens(person, target);
			return true;
		} catch (McpSignInRequiredException ex) {
			return false;
		}
	}

	/**
	 * The tokens of the sign-in of the given person at the given target.
	 *
	 * @throws McpSignInRequiredException
	 *         If the person has no sign-in there, or one that cannot be decrypted, e.g. because it
	 *         was made for another address of the server.
	 * @throws McpSignInService.KeyUnavailableException
	 *         If the key of the sign-ins is not available. The sign-in stays: it is not the fault
	 *         of the person, and it is usable again once the key is back.
	 */
	static McpSignInTokens storedTokens(Person person, McpSignInTarget target) {
		McpSignInTokens tokens;
		try {
			tokens = McpSignInService.getInstance().tokens(person, target);
		} catch (McpSignInService.NotAuthenticException ex) {
			// The stored sign-in does not decrypt, e.g. after a change of the key or of the address
			// of the server. It is of no use to the person, as a rejected one is. The message names
			// the person and the server.
			Logger.warn(ex.getMessage(), SignIn.class);
			throw new McpSignInRequiredException(target.server(), true);
		}
		if (tokens == null) {
			throw new McpSignInRequiredException(target.server(), false);
		}
		return tokens;
	}

}
