/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;
import com.top_logic.service.openapi.common.authentication.SecretConfiguration;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.service.openapi.common.authentication.oauth.CredentialSecret;
import com.top_logic.service.openapi.server.authentication.apikey.ServerAPIKeySecret;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.service.openapi.server.authentication.conf.EndpointSecret;
import com.top_logic.service.openapi.server.authentication.conf.ServerAuthentication;
import com.top_logic.service.openapi.server.authentication.impl.NeverAuthenticated;
import com.top_logic.service.openapi.server.authentication.oauth.ServerCredentialSecret;

/**
 * Builds the {@link Authenticator} that guards an endpoint outside the <i>OpenAPI</i> server from
 * the {@code <authentications>} and {@code <secrets>} of its service, and resolves the caller of a
 * request with it.
 *
 * <p>
 * The mechanism is not decided here. A service configures {@code <authentications>} and
 * {@code <secrets>} exactly the way an application configures them on its <i>OpenAPI</i> server -
 * an API key mapped to an account, an OAuth bearer token, a personal access token
 * ({@link com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenAuthentication}),
 * HTTP basic - and the choice becomes a per-deployment one.
 * </p>
 *
 * <h2>Nothing configured means nothing served</h2>
 *
 * <p>
 * <b>An empty {@code <authentications>} yields {@link NeverAuthenticated}.</b> The <i>OpenAPI</i>
 * server defaults an operation that declares no authentication to {@code AlwaysAuthenticated} - a
 * REST path an administrator wrote out by hand is one they meant to publish. An endpoint of a
 * module is the opposite case: the path exists because the module is on the classpath, nobody
 * wrote it out, and what answers there reads the {@code KnowledgeBase}. So the default here is the
 * other one.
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

	private EndpointAuthentication() {
		// Static utility.
	}

	/**
	 * The {@link Authenticator} for an endpoint.
	 *
	 * @param endpoint
	 *        The path the authenticator guards, e.g. {@code /my-endpoint/*}, for the messages.
	 * @param authentications
	 *        The configured authentication schemes by name. May be empty.
	 * @param secrets
	 *        The configured secrets; converted to the engine's secret types here, see
	 *        {@link EndpointSecret}.
	 * @return An {@link Authenticator} that refuses everything when {@code authentications} is
	 *         empty. Never <code>null</code>.
	 */
	public static Authenticator build(String endpoint, Map<String, ServerAuthentication.Config<?>> authentications,
			List<? extends EndpointSecret> secrets) {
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
	 * <p>
	 * The {@link Caller#scopes() scopes} of the caller are those the accepting authenticator
	 * {@link GrantedScopes reported}, together with all they imply.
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
		Caller caller;
		try {
			caller = internalResolve(authenticator, req, resp, requester);
		} catch (AuthenticationFailure ex) {
			if (ex.isCredentialsRejected()) {
				FailedLoginMetric.API.count();
			}
			throw ex;
		}
		if (caller == null) {
			FailedLoginMetric.API.count();
		}
		return caller;
	}

	private static Caller internalResolve(Authenticator authenticator, HttpServletRequest req,
			HttpServletResponse resp, Class<?> requester) throws AuthenticationFailure {
		return ThreadContext.<Caller, AuthenticationFailure, RuntimeException> inSystemContext(requester,
			() -> {
				GrantedScopes.clear(req);
				Person account = authenticator.authenticate(req, resp);
				if (account == null) {
					return null;
				}
				try {
					Login.checkNotLocked(account);
				} catch (AccountLockedException ex) {
					throw new AuthenticationFailure(ex.getReason());
				}
				return new Caller(account, account.getName(), withImplied(GrantedScopes.reported(req)));
			});
	}

	/**
	 * The given scopes together with the {@link AccessTokenPermissions access token permissions}
	 * they imply.
	 *
	 * <p>
	 * Done once here, so that the permissions of a personal access token and the scope of an OAuth
	 * grant are treated alike, and no endpoint has to form the closure itself.
	 * </p>
	 *
	 * @param scopes
	 *        The reported scopes, or <code>null</code> if nothing was reported.
	 * @return The closure, or <code>null</code> for a credential that names nothing.
	 */
	private static Set<String> withImplied(Set<String> scopes) {
		if (scopes == null) {
			return null;
		}
		return Set.copyOf(AccessTokenPermissions.getInstance().withImplied(scopes));
	}

	/**
	 * An authenticated account and its login name, carried alongside because reading the name is a
	 * {@code KnowledgeBase} operation and is needed where no interaction is bound.
	 *
	 * @param account
	 *        The authenticated account.
	 * @param name
	 *        The login name of {@code account}.
	 * @param scopes
	 *        The scopes the credential grants, as the accepting authenticator reported them, see
	 *        {@link GrantedScopes}, together with all they imply, or <code>null</code> for a
	 *        credential that names none and acts with what the roles of its account grant.
	 */
	public record Caller(Person account, String name, Set<String> scopes) {

		/**
		 * Whether the credential of this caller grants the given scope, answering the request
		 * otherwise.
		 *
		 * <p>
		 * A credential that names no scopes ({@link #scopes()} is <code>null</code>) passes: it acts
		 * with what the roles of its account grant. Otherwise the scope must be among the
		 * {@link #scopes()}, which contain all the reported ones imply. If it is not, the response
		 * is a {@code 403} with a bearer challenge carrying the error
		 * {@link AuthorizationUtil#BEARER_ERROR_INSUFFICIENT_SCOPE} and the given scope (RFC 6750,
		 * section 3.1), and nothing of the request may be served.
		 * </p>
		 *
		 * @param scope
		 *        The scope the request needs, e.g. {@code my-endpoint:submit}.
		 * @param resp
		 *        The response, answered if the scope is missing.
		 * @return Whether the request may be served.
		 */
		public boolean requireScope(String scope, HttpServletResponse resp) throws IOException {
			if (scopes == null || scopes.contains(scope)) {
				return true;
			}
			AuthorizationUtil.setBearerAuthenticationRequestHeader(resp,
				AuthorizationUtil.BEARER_ERROR_INSUFFICIENT_SCOPE, null, scope);
			resp.sendError(HttpServletResponse.SC_FORBIDDEN,
				Resources.getLogInstance().getString(I18NConstants.ERROR_INSUFFICIENT_SCOPE__SCOPE.fill(scope)));
			return false;
		}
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
