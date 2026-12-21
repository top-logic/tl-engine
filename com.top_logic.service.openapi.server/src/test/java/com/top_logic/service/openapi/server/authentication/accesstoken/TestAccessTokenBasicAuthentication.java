/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import static com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenFixture.*;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.version.Version;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.GrantedScopes;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;

/**
 * Test of {@link AccessTokenBasicAuthentication}: a personal access token as password of HTTP
 * basic.
 *
 * <p>
 * The authenticator is called outside of any interaction, as by the <i>OpenAPI</i> server. The
 * tokens and permissions are those of {@link AccessTokenFixture}.
 * </p>
 */
public class TestAccessTokenBasicAuthentication extends TestCase {

	private final AccessTokenFixture _tokens = new AccessTokenFixture();

	@Override
	protected void tearDown() throws Exception {
		_tokens.revokeAll();
		super.tearDown();
	}

	/**
	 * The login name of the owner, in any spelling, with a token for the endpoint is accepted, and
	 * the permissions of the token are reported.
	 */
	public void testTheOwnerIsAccepted() throws AuthenticationFailure {
		String token = _tokens.create(SUBMIT);

		HttpServletRequest request = request(ownerName(), token);
		assertEquals(owner(), authenticator(MY_ENDPOINT).authenticate(request, new CapturingHttpServletResponse()));
		assertEquals(List.of(SUBMIT), List.copyOf(GrantedScopes.reported(request)));

		assertEquals(owner(), authenticator(MY_ENDPOINT).authenticate(
			request(ownerName().toUpperCase(Locale.ROOT), token), new CapturingHttpServletResponse()));
	}

	/** {@link EndpointAuthentication#resolve} reports the permissions of the token with the implied ones. */
	public void testResolve() throws AuthenticationFailure {
		String token = _tokens.create(ADMIN);

		EndpointAuthentication.Caller caller = EndpointAuthentication.resolve(authenticator(MY_ENDPOINT),
			request(ownerName(), token), new CapturingHttpServletResponse(), TestAccessTokenBasicAuthentication.class);

		assertEquals(owner(), caller.account());
		assertTrue(caller.scopes().contains(SUBMIT));
	}

	/**
	 * Another login name, a token without permission for the endpoint, an expired or unknown token
	 * and the password of the account instead of a token are refused alike.
	 */
	public void testRefusalsLookAlike() throws IOException {
		String submit = _tokens.create(SUBMIT);
		String otherRead = _tokens.create(OTHER_READ);
		String expired = _tokens.create(SUBMIT);
		AccessTokenFixture.expire(expired);

		assertRefused(request("someone-else", submit), I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED);
		assertRefused(request(ownerName(), otherRead), I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED);
		assertRefused(request(ownerName(), expired), I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED);
		assertRefused(request(ownerName(), AccessTokens.newToken()), I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED);
		assertRefused(request(ownerName(), "not-a-token-but-a-password"),
			I18NConstants.ERROR_ACCESS_TOKEN_BASIC_REFUSED);
	}

	/** A request without credentials is challenged as well. */
	public void testNoCredentials() throws IOException {
		assertRefused(AccessTokenFixture.request(null),
			com.top_logic.service.openapi.server.authentication.http.basic.I18NConstants.AUTH_FAILED_MISSING_AUTHENTICATION_DATA);
	}

	/** The scheme is exported as HTTP basic and describes the token as password. */
	public void testDescription() {
		AccessTokenBasicAuthentication authentication =
			TypedConfigUtil.createInstance(config(MY_ENDPOINT));

		assertEquals(EndpointCredential.BASIC_SCHEME, authentication.createSchemaObject("files").getScheme());
		EndpointCredential credential = authentication.endpointCredential();
		assertEquals(I18NConstants.CREDENTIAL_PERSONAL_ACCESS_TOKEN_BASIC, credential.credential());
		assertEquals(EndpointCredential.AUTHORIZATION_HEADER, credential.header());
		assertEquals(I18NConstants.CREDENTIAL_PERSONAL_ACCESS_TOKEN_OBTAIN, credential.obtain().apply(null));
	}

	private void assertRefused(HttpServletRequest request, ResKey expectedMessage) throws IOException {
		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		try {
			authenticator(MY_ENDPOINT).authenticate(request, response);
			fail("The request must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(expectedMessage, ex.getErrorKey());
			ex.enhanceResponse(response, PATH);
		}
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.errorStatus());
		assertEquals("Basic realm=\"" + Version.getApplicationName() + "\"",
			response.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
	}

	private static Authenticator authenticator(String scopePrefix) {
		return TypedConfigUtil.createInstance(config(scopePrefix)).createAuthenticator(List.of());
	}

	private static AccessTokenBasicAuthentication.Config<?> config(String scopePrefix) {
		AccessTokenBasicAuthentication.Config<?> config =
			TypedConfiguration.newConfigItem(AccessTokenBasicAuthentication.Config.class);
		config.setDomain("files");
		config.setScopePrefix(scopePrefix);
		return config;
	}

	/** A request presenting the given login name and token with HTTP basic. */
	private static HttpServletRequest request(String login, String token) {
		return AccessTokenFixture.request(AuthorizationUtil.createBasicAuthAuthorizationHeader(login, token));
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return AccessTokenFixture.suite(TestAccessTokenBasicAuthentication.class);
	}

}
