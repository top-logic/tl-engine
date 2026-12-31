/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;

/**
 * How a person signed in at a {@link PersonalService}.
 *
 * <p>
 * The values of the datatype <code>tl.service.signin:SignInMethod</code>.
 * </p>
 *
 * @see ServiceSignIn#getMethod()
 */
@Label("Sign-in method")
public enum SignInMethod {

	/**
	 * The person entered a token the service issued to them.
	 */
	@Label("Token")
	TOKEN(I18NConstants.CONNECTION_KIND_TOKEN__KIND),

	/**
	 * The person entered the name of the account at the service and its password.
	 */
	@Label("Password")
	PASSWORD(I18NConstants.CONNECTION_KIND_PASSWORD__KIND),

	/**
	 * The person signed in at the service with OAuth.
	 */
	@Label("OAuth")
	OAUTH(I18NConstants.CONNECTION_KIND_OAUTH__KIND);

	private final ResKey1 _connectionKind;

	SignInMethod(ResKey1 connectionKind) {
		_connectionKind = connectionKind;
	}

	/**
	 * Whether the person enters a secret in the application, a token or a password. Otherwise the
	 * person signs in at the page of the service.
	 */
	public boolean takesSecret() {
		return this != OAUTH;
	}

	/**
	 * How the list of connected applications names a sign-in with this method.
	 *
	 * @param kind
	 *        The {@link PersonalService#kind() kind} of the service.
	 */
	public ResKey getConnectionKind(ResKey kind) {
		return _connectionKind.fill(kind);
	}

}
