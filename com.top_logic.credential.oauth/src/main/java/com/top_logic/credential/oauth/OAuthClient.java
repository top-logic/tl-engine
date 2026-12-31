/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.oauth;

import java.net.URI;
import java.util.Map;
import java.util.Map.Entry;

import com.nimbusds.oauth2.sdk.AuthorizationGrant;
import com.nimbusds.oauth2.sdk.Scope;
import com.nimbusds.oauth2.sdk.TokenRequest;
import com.nimbusds.oauth2.sdk.http.HTTPRequest;
import com.nimbusds.oauth2.sdk.id.ClientID;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.exception.I18NRuntimeException;

/**
 * An OAuth 2.0 client at an authorization server: creates the token requests of the Nimbus OAuth
 * 2.0 SDK with the client's identity, credentials, scope and parameters, and sends them.
 *
 * <p>
 * The building block of credential providers that obtain tokens with any grant type. A provider
 * requests a token for its grant and keeps it in a {@link TokenCache}.
 * </p>
 *
 * @see #requestToken(AuthorizationGrant)
 * @see #newTokenCache()
 */
@Label("OAuth client")
public class OAuthClient {

	private final OAuthClientConfig _config;

	private final OAuthServer _server;

	private final ClientAuthentication _authentication;

	private final ClientID _clientId;

	/**
	 * Creates a {@link OAuthClient}.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The client configuration.
	 */
	public OAuthClient(InstantiationContext context, OAuthClientConfig config) {
		this(context, config, context.getInstance(config.getClientAuthentication()));
	}

	/**
	 * Creates a {@link OAuthClient} that authenticates in the given way instead of the configured
	 * one.
	 *
	 * <p>
	 * For a client whose identity is known only at runtime, e.g. one that registered itself at the
	 * authorization server (RFC 7591) and got a secret there.
	 * </p>
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The client configuration. Its {@link OAuthClientConfig#getClientAuthentication()} is
	 *        not used.
	 * @param authentication
	 *        How the client authenticates at the token endpoint, <code>null</code> for a public
	 *        client.
	 */
	public OAuthClient(InstantiationContext context, OAuthClientConfig config, ClientAuthentication authentication) {
		_config = config;
		_server = new OAuthServer(context, config);
		_authentication = authentication;
		_clientId = new ClientID(config.getClientId());
		AuthorizationCodeLogin.checkParameters(context, config.getAuthorizationParameters());
	}

	/**
	 * The authorization server.
	 */
	public OAuthServer getServer() {
		return _server;
	}

	/**
	 * The identifier of this client at the authorization server.
	 */
	public String getClientId() {
		return _clientId.getValue();
	}

	/**
	 * Whether this client authenticates at the authorization server, i.e. is a confidential
	 * client.
	 */
	public boolean hasAuthentication() {
		return _authentication != null;
	}

	/**
	 * Whether the client credentials are available now; always <code>true</code> for a public
	 * client.
	 *
	 * @see ClientAuthentication#isAvailable()
	 */
	public boolean isAvailable() {
		return _authentication == null || _authentication.isAvailable();
	}

	/**
	 * Creates a {@link TokenCache} with the renewal settings of the configuration.
	 */
	public TokenCache newTokenCache() {
		return new TokenCache(_config.getRenewalMargin(), _config.getDefaultTokenLifetime());
	}

	/**
	 * The configured scope, <code>null</code> if none is configured.
	 */
	public Scope getScope() {
		String scope = _config.getScope();
		return StringServices.isEmpty(scope) ? null : Scope.parse(scope);
	}

	/**
	 * The configured {@link OAuthClientConfig#getAuthorizationParameters() additional parameters} of
	 * the address of the sign-in page.
	 */
	public Map<String, String> getAuthorizationParameters() {
		return _config.getAuthorizationParameters();
	}

	/**
	 * The authentication of this client for a request, or <code>null</code> for a public client
	 * without {@link OAuthClientConfig#getClientAuthentication()}, which sends only its
	 * identifier.
	 *
	 * @throws I18NRuntimeException
	 *         If the client credentials are not available.
	 */
	public com.nimbusds.oauth2.sdk.auth.ClientAuthentication createAuthentication() {
		if (_authentication == null) {
			return null;
		}
		return _authentication.createAuthentication(_clientId, _server.getTokenEndpoint());
	}

	/**
	 * Creates the HTTP request to the token endpoint for the given grant, with the configured
	 * scope and parameters and the client authentication.
	 *
	 * @param grant
	 *        The authorization grant.
	 * @return The request, ready to send.
	 *
	 * @throws I18NRuntimeException
	 *         If the token endpoint cannot be determined or the client credentials are not
	 *         available.
	 */
	public HTTPRequest newTokenRequest(AuthorizationGrant grant) {
		return newTokenRequest(grant, getScope(), null);
	}

	/**
	 * Creates the HTTP request to the token endpoint for the given grant, with the given scope and
	 * resource, the configured parameters and the client authentication.
	 *
	 * @param scope
	 *        The scope to request, <code>null</code> for none, e.g. when exchanging an
	 *        authorization code, whose scope the authorization request fixed already.
	 * @param resource
	 *        The service the token is meant for (RFC 8707), <code>null</code> for none.
	 * @return The request, ready to send.
	 *
	 * @throws I18NRuntimeException
	 *         If the token endpoint cannot be determined or the client credentials are not
	 *         available.
	 */
	public HTTPRequest newTokenRequest(AuthorizationGrant grant, Scope scope, URI resource) {
		URI endpoint = _server.getTokenEndpoint();
		com.nimbusds.oauth2.sdk.auth.ClientAuthentication authentication = createAuthentication();
		TokenRequest.Builder builder = authentication == null
			? new TokenRequest.Builder(endpoint, _clientId, grant)
			: new TokenRequest.Builder(endpoint, authentication, grant);
		builder.scope(scope);
		if (resource != null) {
			builder.resource(resource);
		}
		for (Entry<String, String> parameter : _config.getParameters().entrySet()) {
			builder.customParameter(parameter.getKey(), parameter.getValue());
		}
		return builder.build().toHTTPRequest();
	}

	/**
	 * Requests a token for the given grant.
	 *
	 * @param grant
	 *        The authorization grant.
	 * @return The issued token.
	 *
	 * @throws OAuthErrorException
	 *         If the authorization server answered with an error.
	 * @throws I18NRuntimeException
	 *         If the server cannot be reached, its response is malformed or the client credentials
	 *         are not available.
	 *
	 * @see OAuthServer#requestToken(HTTPRequest)
	 */
	public IssuedToken requestToken(AuthorizationGrant grant) {
		return _server.requestToken(newTokenRequest(grant));
	}

	/**
	 * Requests a token for the given grant, with the given scope and resource, see
	 * {@link #newTokenRequest(AuthorizationGrant, Scope, URI)}.
	 *
	 * @throws OAuthErrorException
	 *         If the authorization server answered with an error.
	 * @throws I18NRuntimeException
	 *         If the server cannot be reached, its response is malformed or the client credentials
	 *         are not available.
	 */
	public IssuedToken requestToken(AuthorizationGrant grant, Scope scope, URI resource) {
		return _server.requestToken(newTokenRequest(grant, scope, resource));
	}

}
