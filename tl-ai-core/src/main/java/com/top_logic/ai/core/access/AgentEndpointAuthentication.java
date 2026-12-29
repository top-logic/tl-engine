/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.GrantedScopes;
import com.top_logic.service.openapi.server.authentication.conf.EndpointSecret;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicAuthentication;

/**
 * The rules of the agent endpoints ({@code /mcp/*}, {@code /a2a/*}) on top of the general
 * {@link EndpointAuthentication}.
 *
 * <p>
 * An agent endpoint refuses HTTP basic with the password of an account, see
 * {@link #checkNoBasicAuthentication(String, Map)}, and translates the scopes of its caller into
 * tool groups, see {@link #toolGroups(Set)}.
 * </p>
 */
public final class AgentEndpointAuthentication {

	private AgentEndpointAuthentication() {
		// Static utility.
	}

	/**
	 * The {@link Authenticator} for an agent endpoint.
	 *
	 * @param endpoint
	 *        The path the authenticator guards, e.g. {@code /mcp/*}, for the messages.
	 * @param authentications
	 *        The configured authentication schemes by name. May be empty.
	 * @param secrets
	 *        The configured secrets.
	 * @return See {@link EndpointAuthentication#build(String, Map, List)}.
	 * @throws ConfigurationError
	 *         If an authentication is HTTP basic: an agent endpoint does not accept the password of
	 *         an account, see {@link #checkNoBasicAuthentication(String, Map)}.
	 */
	public static Authenticator build(String endpoint, Map<String, ServerAuthentication.Config<?>> authentications,
			List<? extends EndpointSecret> secrets) {
		checkNoBasicAuthentication(endpoint, authentications);
		return EndpointAuthentication.build(endpoint, authentications, secrets);
	}

	/**
	 * Refuses HTTP basic among the authentications of an agent endpoint.
	 *
	 * <p>
	 * A client of an agent endpoint acts within the tool groups its credential names: a personal
	 * access token and an OAuth grant carry the groups their owner chose, an API key acts as the
	 * account it is bound to. The password of an account carries no such choice and would put a
	 * person's login into a client configuration, so it is not accepted at all.
	 * </p>
	 *
	 * @param endpoint
	 *        The path the authentications guard, for the message.
	 * @param authentications
	 *        The configured authentication schemes by name.
	 * @throws ConfigurationError
	 *         If one of them is HTTP basic. The message names the alternatives.
	 */
	public static void checkNoBasicAuthentication(String endpoint,
			Map<String, ServerAuthentication.Config<?>> authentications) {
		for (Map.Entry<String, ServerAuthentication.Config<?>> entry : authentications.entrySet()) {
			if (entry.getValue() instanceof BasicAuthentication.Config<?>) {
				throw new ConfigurationError(
					I18NConstants.ERROR_BASIC_AUTHENTICATION_REFUSED__ENDPOINT_NAME.fill(endpoint, entry.getKey()));
			}
		}
	}

	/**
	 * The tool groups that the scopes a credential grants name.
	 *
	 * <p>
	 * A credential that names what its client may do - the permissions of a personal access token,
	 * the scope of an OAuth grant - reports these names through {@link GrantedScopes}. Those of
	 * them that are {@link AgentEndpointPermissions permissions of the agent endpoints} name the
	 * tool groups of the client. A credential that reports scopes but none of these admits to no
	 * tool group beyond those every run holds. A credential that reports nothing - an API key, an
	 * external bearer token - acts with what the roles of its account grant.
	 * </p>
	 *
	 * @param scopes
	 *        The reported scopes, see {@link EndpointAuthentication.Caller#scopes()}, or
	 *        <code>null</code> if nothing was reported.
	 * @return The tool groups, or <code>null</code> for a credential that names none.
	 */
	public static Set<String> toolGroups(Set<String> scopes) {
		if (scopes == null) {
			return null;
		}
		Set<String> result = new LinkedHashSet<>();
		for (String scope : scopes) {
			String group = AgentEndpointPermissions.groupOf(scope);
			if (group != null) {
				result.add(group);
			}
		}
		return result;
	}

}
