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
import com.top_logic.basic.config.annotation.Mandatory;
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

		/** Configuration property name for {@link #getHint()}. */
		String HINT = "hint";

		/** Configuration property name for {@link #getDescription()}. */
		String DESCRIPTION = "description";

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
		 * Where a person gets the token or account to sign in with, e.g. the page of the service on
		 * which the person creates a token.
		 */
		@Name(HINT)
		@Nullable
		ResKey getHint();

		/**
		 * What the server offers, in one sentence for the language model.
		 *
		 * <p>
		 * With it, an agent knows the server even when the server lists its tools only after a
		 * person signed in.
		 * </p>
		 */
		@Name(DESCRIPTION)
		@Mandatory
		String getDescription();

	}

	/**
	 * Creates a {@link SignIn} from configuration.
	 */
	protected SignIn(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * How the sign-ins made this way are stored.
	 */
	public abstract McpSignInMethod getMethod();

	/**
	 * The issuer of the tokens of the sign-ins made this way, <code>null</code> if the person
	 * brings the token.
	 *
	 * @see McpSignInTarget#issuer()
	 */
	String issuer() {
		return null;
	}

	/**
	 * The credentials of the requests of the given person to the given server.
	 *
	 * <p>
	 * They read the sign-in of the person from the {@link McpSignInService} for each request, so a
	 * new or removed sign-in counts from the next request on. They send the token as bearer token.
	 * They may run on a thread of the MCP library, which has no context of the application.
	 * </p>
	 *
	 * @param person
	 *        The person the requests are made for.
	 * @param server
	 *        The MCP server.
	 * @return Credentials that throw a {@link McpSignInRequiredException} when the person has no
	 *         usable sign-in at the server.
	 */
	CredentialProvider credentials(Person person, McpUserContextServer server) {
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
