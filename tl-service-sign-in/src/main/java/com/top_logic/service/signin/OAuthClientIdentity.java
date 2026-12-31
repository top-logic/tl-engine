/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import com.nimbusds.oauth2.sdk.auth.ClientAuthenticationMethod;

/**
 * The OAuth client to which the tokens of a sign-in were issued.
 *
 * <p>
 * A renewal must use the client that got the refresh token. The client of a sign-in is the
 * configured one, or one that the application registered at the authorization server at runtime,
 * which a restart forgets. So the sign-in stores it beside its tokens.
 * </p>
 *
 * @param issuer
 *        The authorization server that issued the tokens.
 * @param clientId
 *        The identifier of the client at this server.
 * @param clientSecret
 *        The secret the server gave a client that the application registered there,
 *        <code>null</code> for a public client and for the configured client, whose secret comes
 *        from the configuration.
 * @param authMethod
 *        How a registered client with a secret authenticates at the token endpoint (the values of
 *        {@link ClientAuthenticationMethod}), <code>null</code> without a secret.
 */
record OAuthClientIdentity(String issuer, String clientId, String clientSecret, String authMethod) {

	@Override
	public String toString() {
		// Without the secret.
		return "OAuthClientIdentity[issuer=" + issuer + ", clientId=" + clientId + ", secret="
			+ (clientSecret != null) + "]";
	}

}
