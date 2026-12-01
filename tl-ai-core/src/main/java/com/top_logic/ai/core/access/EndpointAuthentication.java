/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.access;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.common.authentication.SecretConfiguration;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.service.openapi.common.authentication.oauth.CredentialSecret;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.apikey.ServerAPIKeySecret;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicAuthentication;
import com.top_logic.service.openapi.server.authentication.impl.NeverAuthenticated;
import com.top_logic.service.openapi.server.authentication.oauth.ServerCredentialSecret;

/**
 * Builds the {@link Authenticator} that guards an agent endpoint ({@code /mcp/*}, {@code /a2a/*})
 * from its service's configuration.
 *
 * <p>
 * The mechanism is not decided here. TopLogic already ships a pluggable, {@code Person}-resolving
 * HTTP authentication framework - an API key mapped to an account and an OAuth bearer token validated
 * by RFC 7662 introspection - and this module adds personal access tokens
 * ({@link AccessTokenAuthentication}). So an application configures {@code <authentications>} and
 * {@code <secrets>} on the endpoint's service exactly the way it already configures them on its
 * <i>OpenAPI</i> server, and the choice becomes a per-deployment one. HTTP basic, which the framework
 * offers as well, is refused, see {@link #checkNoBasicAuthentication(String, Map)}.
 * </p>
 *
 * <h2>Nothing configured means nothing served</h2>
 *
 * <p>
 * <b>An empty {@code <authentications>} yields {@link NeverAuthenticated}.</b> The <i>OpenAPI</i>
 * server defaults an operation that declares no authentication to
 * {@code AlwaysAuthenticated} - a REST path an administrator wrote out by hand is one they meant to
 * publish. An agent endpoint is the opposite case: the path exists because the module is on the
 * classpath, nobody wrote it out, and what answers there reads the {@code KnowledgeBase}. So the
 * default here is the other one, and it is the single decision this class exists to hold. Getting it
 * backwards reopens issue #261.
 * </p>
 *
 * <p>
 * The several configured authentications are combined with {@link Authenticator#or(Authenticator)},
 * so a caller may present any one of them - the same composition the <i>OpenAPI</i> server uses for
 * an operation that accepts several schemes. An authentication that cannot be built (a missing
 * secret, say) contributes a {@link NeverAuthenticated} rather than being skipped, so a
 * misconfiguration cannot widen access.
 * </p>
 */
public final class EndpointAuthentication {

	/**
	 * Name of the request attribute in which the {@link Authenticator} that accepted the request's
	 * credential reports the tool groups the credential grants.
	 *
	 * @see #reportToolGroups(HttpServletRequest, Set)
	 */
	public static final String TOOL_GROUPS_ATTRIBUTE = EndpointAuthentication.class.getName() + ".toolGroups";

	private EndpointAuthentication() {
		// Static utility.
	}

	/**
	 * The {@link Authenticator} for an endpoint.
	 *
	 * @param endpoint
	 *        The path the authenticator guards, e.g. {@code /mcp/*}, for the messages.
	 * @param authentications
	 *        The configured authentication schemes by name. May be empty.
	 * @param secrets
	 *        The configured secrets; converted to the engine's secret types here, see
	 *        {@link EndpointSecret}.
	 * @return An {@link Authenticator} that refuses everything when {@code authentications} is
	 *         empty. Never <code>null</code>.
	 * @throws ConfigurationError
	 *         If an authentication is HTTP basic: an agent endpoint does not accept the password of
	 *         an account, see {@link #checkNoBasicAuthentication(String, Map)}.
	 */
	public static Authenticator build(String endpoint, Map<String, ServerAuthentication.Config<?>> authentications,
			List<? extends EndpointSecret> secrets) {
		checkNoBasicAuthentication(endpoint, authentications);
		if (authentications.isEmpty()) {
			// 503 rather than 401: there is no scheme to challenge the caller with, and no credential
			// the caller could send would change the answer.
			return new NeverAuthenticated(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
				I18NConstants.ERROR_NO_AUTHENTICATION_CONFIGURED__ENDPOINT.fill(endpoint));
		}

		List<SecretConfiguration> serverSecrets = serverSecrets(secrets);
		Authenticator result = null;
		for (Map.Entry<String, ServerAuthentication.Config<?>> entry : authentications.entrySet()) {
			Authenticator next = create(endpoint, entry.getKey(), entry.getValue(), serverSecrets);
			result = result == null ? next : result.or(next);
		}
		return result;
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
	 * How a client presents the credentials the given authentications accept.
	 *
	 * <p>
	 * An authentication that cannot be created, or that does not tell how its credential is sent,
	 * is left out; {@link #build(String, Map, List)} reports an authentication that cannot be
	 * created.
	 * </p>
	 *
	 * @param authentications
	 *        The configured authentication schemes by name. May be empty.
	 * @return The descriptions in the order of the authentications.
	 */
	public static List<EndpointCredential> credentials(Map<String, ServerAuthentication.Config<?>> authentications) {
		List<EndpointCredential> result = new ArrayList<>(authentications.size());
		for (Map.Entry<String, ServerAuthentication.Config<?>> entry : authentications.entrySet()) {
			EndpointCredential credential;
			try {
				credential = EndpointCredential.of(TypedConfigUtil.createInstance(entry.getValue()), entry.getKey());
			} catch (RuntimeException ex) {
				Logger.warn("Cannot describe the credential of the authentication '" + entry.getKey() + "'.", ex,
					EndpointAuthentication.class);
				continue;
			}
			if (credential != null) {
				result.add(credential);
			}
		}
		return result;
	}

	/**
	 * The engine's secrets for the given endpoint secrets.
	 *
	 * <p>
	 * The engine's authentications look for their own secret types ({@link ServerAPIKeySecret},
	 * {@link ServerCredentialSecret}), which cannot be configured on an endpoint's service - see
	 * {@link EndpointSecret}. The copies stand in no configuration, so nothing restricts their container.
	 * </p>
	 */
	private static List<SecretConfiguration> serverSecrets(List<? extends EndpointSecret> secrets) {
		List<SecretConfiguration> result = new ArrayList<>(secrets.size());
		for (EndpointSecret secret : secrets) {
			result.add(serverSecret(secret));
		}
		return result;
	}

	private static SecretConfiguration serverSecret(EndpointSecret secret) {
		if (secret instanceof EndpointSecret.ApiKey apiKey) {
			ServerAPIKeySecret result = TypedConfiguration.newConfigItem(ServerAPIKeySecret.class);
			TypedConfigUtil.setProperty(result, APIKeySecret.DOMAIN, apiKey.getDomain());
			TypedConfigUtil.setProperty(result, APIKeySecret.API_KEY, TypedConfiguration.copy(apiKey.getAPIKey()));
			TypedConfigUtil.setProperty(result, ServerAPIKeySecret.USER_ID, apiKey.getUserId());
			TypedConfigUtil.setProperty(result, APIKeySecret.DESCRIPTION, apiKey.getDescription());
			return result;
		}
		if (secret instanceof EndpointSecret.ClientCredentials credentials) {
			ServerCredentialSecret result = TypedConfiguration.newConfigItem(ServerCredentialSecret.class);
			TypedConfigUtil.setProperty(result, CredentialSecret.DOMAIN, credentials.getDomain());
			TypedConfigUtil.setProperty(result, CredentialSecret.CLIENT_SECRET,
				TypedConfiguration.copy(credentials.getClientSecret()));
			return result;
		}
		throw new IllegalArgumentException("Unknown kind of endpoint secret: " + secret);
	}

	/**
	 * The account the request's credential names, in a context that can look one up.
	 *
	 * <p>
	 * <b>Resolving a credential is itself a {@code KnowledgeBase} read</b> - every authenticator ends
	 * in an account lookup by login name - and a servlet request thread carries no TopLogic
	 * interaction, so one has to be opened around it. It is a <em>system</em> interaction because at
	 * this point there is no account to open it as; that is the one thing a system interaction is
	 * legitimately for here, and it is closed again before anything of the request is served. What
	 * runs inside it is the authenticator and nothing else. The login name is read here for the same
	 * reason.
	 * </p>
	 *
	 * @param requester
	 *        The class that resolves, named on the interaction.
	 * @return The caller, or <code>null</code> if the credential authenticated but names no account -
	 *         which an endpoint refuses, because it never acts in system context.
	 * @throws AuthenticationFailure
	 *         With the scheme's own challenge, see {@link AuthenticationFailure#enhanceResponse}; also
	 *         if the credential names a {@link Person#isLocked() locked} account.
	 */
	public static Caller resolve(Authenticator authenticator, HttpServletRequest req, HttpServletResponse resp,
			Class<?> requester) throws AuthenticationFailure {
		return ThreadContext.<Caller, AuthenticationFailure, RuntimeException> inSystemContext(requester,
			() -> {
				req.removeAttribute(TOOL_GROUPS_ATTRIBUTE);
				Person account = authenticator.authenticate(req, resp);
				if (account == null) {
					return null;
				}
				try {
					Login.checkNotLocked(account);
				} catch (AccountLockedException ex) {
					throw new AuthenticationFailure(ex.getReason(), ex);
				}
				return new Caller(account, account.getName(), reportedToolGroups(req));
			});
	}

	/**
	 * Reports the tool groups the credential of the given request grants.
	 *
	 * <p>
	 * Called by an {@link Authenticator} that accepted a credential naming the tool groups its
	 * client may use - a personal access token, an OAuth grant. The authenticators of an endpoint are
	 * combined with {@link Authenticator#or(Authenticator)}, which returns the account only, so the
	 * groups travel in a request attribute to {@link #resolve(Authenticator, HttpServletRequest,
	 * HttpServletResponse, Class)}. A credential that names no groups - an API key, an external
	 * bearer token - reports nothing: it acts with what the roles of its account grant.
	 * </p>
	 *
	 * @param req
	 *        The request being authenticated.
	 * @param toolGroups
	 *        The tool groups the credential grants. May be empty: such a credential admits to no
	 *        tool beyond those every run holds.
	 */
	public static void reportToolGroups(HttpServletRequest req, Set<String> toolGroups) {
		req.setAttribute(TOOL_GROUPS_ATTRIBUTE, Set.copyOf(toolGroups));
	}

	@SuppressWarnings("unchecked")
	private static Set<String> reportedToolGroups(HttpServletRequest req) {
		Object reported = req.getAttribute(TOOL_GROUPS_ATTRIBUTE);
		return reported instanceof Set<?> groups ? (Set<String>) groups : null;
	}

	/**
	 * An authenticated account and its login name, carried alongside because reading the name is a
	 * {@code KnowledgeBase} operation and is needed where no interaction is bound.
	 *
	 * @param account
	 *        The authenticated account.
	 * @param name
	 *        The login name of {@code account}.
	 * @param toolGroups
	 *        The tool groups the credential grants, see
	 *        {@link EndpointAuthentication#reportToolGroups(HttpServletRequest, Set)}, or
	 *        <code>null</code> for a credential that names none and acts with what the roles of its
	 *        account grant.
	 */
	public record Caller(Person account, String name, Set<String> toolGroups) {
		// Pure value.
	}

	private static Authenticator create(String endpoint, String name, ServerAuthentication.Config<?> config,
			List<? extends SecretConfiguration> secrets) {
		try {
			return TypedConfigUtil.createInstance(config).createAuthenticator(secrets);
		} catch (RuntimeException ex) {
			// Not rethrown: one broken authentication must not take the whole application down, and
			// not skipped either - a skipped entry would leave the endpoint open to whatever the
			// remaining entries accept, which is not what the administrator configured.
			Logger.error("Cannot create the authentication '" + name + "' of " + endpoint
				+ "; it will authenticate nobody.", ex, EndpointAuthentication.class);
			return new NeverAuthenticated(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
				I18NConstants.ERROR_AUTHENTICATION_UNAVAILABLE__DOMAIN_ENDPOINT.fill(name, endpoint));
		}
	}
}
