/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicAuthenticator;

/**
 * Resolves {@code Authorization: Basic} with a login name and a personal access token as password
 * to the person who created the token.
 *
 * <p>
 * The token is checked by {@link AccessTokenCheck}, and the login name must be the one of the
 * owner of the token, ignoring case. Every refusal - an unknown or expired token, a token without a
 * permission for the endpoint, another login name, the password of the account instead of a token
 * - is the same {@code 401} with the message {@link I18NConstants#ERROR_ACCESS_TOKEN_BASIC_REFUSED}
 * and a {@code WWW-Authenticate: Basic} challenge, so that a client learns nothing about tokens of
 * others.
 * </p>
 */
public class AccessTokenBasicAuthenticator extends BasicAuthenticator {

	private final AccessTokenCheck _check;

	/**
	 * Creates a {@link AccessTokenBasicAuthenticator}.
	 *
	 * @param scopePrefix
	 *        See {@link AccessTokenSchemeConfig#getScopePrefix()}.
	 */
	public AccessTokenBasicAuthenticator(String scopePrefix) {
		_check = new AccessTokenCheck(scopePrefix);
	}

	@Override
	protected Person authenticateUser(HttpServletRequest req, String user, char[] password)
			throws AuthenticationFailure {
		return _check.admit(req, new String(password), user,
			message -> authenticationFailure(I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED));
	}

}
