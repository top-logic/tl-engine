/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;

/**
 * Resolves {@code Authorization: Bearer <token>} to the person who created the token.
 *
 * <p>
 * The token is checked by {@link AccessTokenCheck}. Every refusal is a {@code 401} with a
 * {@code WWW-Authenticate: Bearer} challenge. A bearer value that does not have the token format is
 * refused without a database lookup, which is also what lets an OAuth bearer authentication
 * configured next to this one take a request this one does not recognise.
 * </p>
 */
public class AccessTokenAuthenticator implements Authenticator {

	private static final String BEARER = AccessTokenAuthentication.BEARER_SCHEME + ' ';

	private final AccessTokenCheck _check;

	/**
	 * Creates a {@link AccessTokenAuthenticator}.
	 *
	 * @param scopePrefix
	 *        See {@link AccessTokenSchemeConfig#getScopePrefix()}.
	 */
	public AccessTokenAuthenticator(String scopePrefix) {
		_check = new AccessTokenCheck(scopePrefix);
	}

	@Override
	public Person authenticate(HttpServletRequest req, HttpServletResponse resp) throws AuthenticationFailure {
		String header = AuthorizationUtil.getAuthorizationHeader(req);
		if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
			throw failure(I18NConstants.ERROR_NO_BEARER_TOKEN, null);
		}
		String presented = header.substring(BEARER.length()).strip();
		return _check.admit(req, presented, null,
			message -> failure(message, AuthorizationUtil.BEARER_ERROR_INVALID_TOKEN));
	}

	/**
	 * A refusal with a bearer challenge.
	 *
	 * @param error
	 *        The RFC 6750 error code, or <code>null</code> for a request that carried no token.
	 */
	private static AuthenticationFailure failure(ResKey message, String error) {
		AuthenticationFailure result = new AuthenticationFailure(message);
		result.setResponseEnhancer((response, failure, path) -> {
			Logger.info("Refused a personal access token for '" + path + "': " + failure.getMessage(),
				AccessTokenAuthenticator.class);
			AuthorizationUtil.setBearerAuthenticationRequestHeader(response, error, null);
			response.sendError(HttpServletResponse.SC_UNAUTHORIZED, failure.getMessage());
		});
		return result;
	}

}
