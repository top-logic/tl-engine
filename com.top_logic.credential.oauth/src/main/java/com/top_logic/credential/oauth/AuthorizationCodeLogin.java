/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.credential.oauth;

import java.net.URI;
import java.util.Map;
import java.util.Set;

import com.nimbusds.oauth2.sdk.AuthorizationCode;
import com.nimbusds.oauth2.sdk.AuthorizationCodeGrant;
import com.nimbusds.oauth2.sdk.AuthorizationRequest;
import com.nimbusds.oauth2.sdk.ResponseType;
import com.nimbusds.oauth2.sdk.id.ClientID;
import com.nimbusds.oauth2.sdk.id.State;
import com.nimbusds.oauth2.sdk.pkce.CodeChallengeMethod;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Log;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.exception.I18NRuntimeException;

/**
 * One sign-in of a person at an OAuth 2.0 authorization server with the authorization code grant
 * (RFC 6749 §4.1) and PKCE (RFC 7636), from the authorization request to the issued token.
 *
 * <p>
 * {@link #start(OAuthClient, URI, URI)} creates the address of the authorization request, which the
 * browser of the person opens. There the person signs in and agrees. The server then sends the
 * browser to the redirect URI with a code and the {@link #getState() state} of this login. The
 * receiver of the redirect finds this login by the state and calls {@link #complete(String, String)},
 * which exchanges the code for the token.
 * </p>
 *
 * <p>
 * Each login has a random state and a random code verifier of its own. The verifier never leaves
 * the application until the exchange, so a code that someone else intercepts is of no use without
 * it. Only the challenge derived from it (S256) goes into the authorization request.
 * </p>
 *
 * <p>
 * Neither {@link #toString()} nor an exception of this class shows the state, the verifier, the
 * code or a token.
 * </p>
 */
public final class AuthorizationCodeLogin {

	/**
	 * The parameters of the authorization request that a login sets itself.
	 */
	private static final Set<String> OWN_PARAMETERS = Set.of("client_id", "redirect_uri", "scope", "state",
		"response_type", "code_challenge", "code_challenge_method", "resource");

	private final OAuthClient _client;

	private final URI _redirectUri;

	private final URI _resource;

	private final State _state;

	private final CodeVerifier _verifier;

	private final URI _authorizationUri;

	private AuthorizationCodeLogin(OAuthClient client, URI redirectUri, URI resource, State state,
			CodeVerifier verifier, URI authorizationUri) {
		_client = client;
		_redirectUri = redirectUri;
		_resource = resource;
		_state = state;
		_verifier = verifier;
		_authorizationUri = authorizationUri;
	}

	/**
	 * Checks the configured {@link OAuthClientConfig#getAuthorizationParameters() additional
	 * parameters} of the authorization request.
	 *
	 * @param context
	 *        Gets an error for each parameter that a login sets itself, e.g. <code>state</code>.
	 */
	public static void checkParameters(Log context, Map<String, String> parameters) {
		for (String name : parameters.keySet()) {
			if (OWN_PARAMETERS.contains(name)) {
				ConfigurationError error =
					new ConfigurationError(I18NConstants.ERROR_RESERVED_AUTHORIZATION_PARAMETER__NAME.fill(name));
				context.error(error.getMessage(), error);
			}
		}
	}

	/**
	 * Starts a login: creates the state, the code verifier and the address of the authorization
	 * request.
	 *
	 * <p>
	 * The authorization request asks for the {@link OAuthClient#getScope() configured scope} and
	 * names the given resource. The
	 * {@link OAuthClientConfig#getAuthorizationParameters() additional parameters} follow.
	 * </p>
	 *
	 * @param redirectUri
	 *        The address to which the authorization server sends the browser back. It must be
	 *        registered for the client at the server.
	 * @param resource
	 *        The service the token is meant for (RFC 8707), <code>null</code> for none. It must
	 *        have no query and no fragment.
	 * @throws I18NRuntimeException
	 *         If the discovery document of the server cannot be fetched or does not announce an
	 *         authorization endpoint.
	 */
	public static AuthorizationCodeLogin start(OAuthClient client, URI redirectUri, URI resource) {
		State state = new State();
		CodeVerifier verifier = new CodeVerifier();
		AuthorizationRequest.Builder request =
			new AuthorizationRequest.Builder(ResponseType.CODE, new ClientID(client.getClientId()))
				.endpointURI(client.getServer().getAuthorizationEndpoint())
				.redirectionURI(redirectUri)
				.scope(client.getScope())
				.state(state)
				.codeChallenge(verifier, CodeChallengeMethod.S256);
		if (resource != null) {
			request.resource(resource);
		}
		client.getAuthorizationParameters().forEach(request::customParameter);
		return new AuthorizationCodeLogin(client, redirectUri, resource, state, verifier, request.build().toURI());
	}

	/**
	 * The state of this login, with which the authorization server sends the browser back.
	 *
	 * <p>
	 * A random value that only the browser of the person and the authorization server see. The
	 * receiver of the redirect finds the login by it.
	 * </p>
	 */
	public String getState() {
		return _state.getValue();
	}

	/**
	 * The address of the authorization request, which the browser of the person opens.
	 */
	public URI getAuthorizationUri() {
		return _authorizationUri;
	}

	/**
	 * Exchanges the code of the authorization response for the token.
	 *
	 * <p>
	 * The issuer of the response is checked first (RFC 9207), see
	 * {@link OAuthServer#checkResponseIssuer(String)}. The token request sends the code verifier,
	 * the redirect URI and the resource of the authorization request, and no scope.
	 * </p>
	 *
	 * @param issuer
	 *        The issuer of the authorization response (parameter <code>iss</code>),
	 *        <code>null</code> if it has none.
	 * @throws OAuthErrorException
	 *         If the authorization server refused the code.
	 * @throws I18NRuntimeException
	 *         If the response has no code, the issuer does not match, or the server cannot be
	 *         reached or answers with a malformed response.
	 */
	public IssuedToken complete(String code, String issuer) {
		_client.getServer().checkResponseIssuer(issuer);
		if (StringServices.isEmpty(code)) {
			throw new I18NRuntimeException(I18NConstants.ERROR_NO_AUTHORIZATION_CODE);
		}
		AuthorizationCodeGrant grant = new AuthorizationCodeGrant(new AuthorizationCode(code), _redirectUri, _verifier);
		return _client.requestToken(grant, null, _resource);
	}

	@Override
	public String toString() {
		return "AuthorizationCodeLogin(client=" + _client.getClientId() + ", redirect=" + _redirectUri + ")";
	}

}
