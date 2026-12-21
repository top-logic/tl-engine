/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server;

import junit.framework.Test;

import com.meterware.httpunit.WebResponse;
import com.nimbusds.oauth2.sdk.OAuth2Error;
import com.nimbusds.oauth2.sdk.client.ClientRegistrationErrorResponse;
import com.nimbusds.oauth2.sdk.client.RegistrationError;
import com.nimbusds.oauth2.sdk.pkce.CodeVerifier;

import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.oauth.server.OAuthException;

/**
 * Test of an {@link OAuthAuthorizationServer} with redirect URIs with a private-use scheme switched
 * off.
 */
public class TestOAuthPrivateUseRedirectDisabled extends AbstractOAuthServerTest {

	/**
	 * A registration with a redirect URI with a private-use scheme is refused.
	 */
	public void testRegistrationRefused() throws Exception {
		WebResponse response = postRegistration(APP_REDIRECT_URI);

		assertEquals(response.getText(), 400, response.getResponseCode());
		ClientRegistrationErrorResponse error = ClientRegistrationErrorResponse.parse(httpResponse(response));
		assertEquals(RegistrationError.INVALID_REDIRECT_URI.getCode(), error.getErrorObject().getCode());
	}

	/**
	 * A client registered with such a redirect URI while the setting was on cannot use it any more.
	 */
	public void testAuthorizationOfRegisteredClientRefused() throws Exception {
		String clientId = registerWhileSwitchedOn();

		try {
			authorize(clientId, APP_REDIRECT_URI, new CodeVerifier(), resource(RESOURCE_PATH));
			fail("Authorization with a redirect URI with a private-use scheme must be refused.");
		} catch (OAuthException ex) {
			assertEquals(ex.description(), OAuth2Error.INVALID_REQUEST.getCode(), ex.getError().getCode());
			assertFalse(ex.isRedirectable());
		}
	}

	/**
	 * Registers a client with {@link #APP_REDIRECT_URI}, with the setting switched on for the time
	 * of the registration.
	 */
	private String registerWhileSwitchedOn() throws Exception {
		OAuthAuthorizationServer.Config config = server().getConfig();
		PropertyDescriptor property =
			config.descriptor().getProperty(OAuthAuthorizationServer.Config.PRIVATE_USE_REDIRECT_SCHEMES);
		config.update(property, Boolean.TRUE);
		try {
			return register(APP_REDIRECT_URI);
		} finally {
			config.update(property, Boolean.FALSE);
		}
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return suite(TestOAuthPrivateUseRedirectDisabled.class);
	}

}
