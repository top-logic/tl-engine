/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import static com.top_logic.service.openapi.server.authentication.accesstoken.AccessTokenFixture.*;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.base.accesscontrol.FailedLoginCounts;
import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.version.Version;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;

/**
 * Test of {@link AccessTokenAuthentication}: which tokens its
 * {@link AccessTokenSchemeConfig#getScopePrefix() scope prefix} admits, how a refusal looks, the
 * scopes {@link EndpointAuthentication#resolve} reports for an accepted token, and
 * {@link EndpointAuthentication.Caller#requireScope(String, HttpServletResponse)}.
 *
 * <p>
 * The authenticator is called outside of any interaction, as by the <i>OpenAPI</i> server. The
 * tokens and permissions are those of {@link AccessTokenFixture}.
 * </p>
 */
public class TestAccessTokenAuthentication extends TestCase {

	private final AccessTokenFixture _tokens = new AccessTokenFixture();

	@Override
	protected void tearDown() throws Exception {
		_tokens.revokeAll();
		super.tearDown();
	}

	/** A token is accepted where its permission has the prefix, and refused elsewhere. */
	public void testTheScopePrefixSelectsTheTokens() throws IOException {
		String submit = _tokens.create(SUBMIT);
		String otherRead = _tokens.create(OTHER_READ);

		assertEquals(owner(), accepted(MY_ENDPOINT, submit));
		assertUnknown(refused(OTHER, submit));

		assertEquals(owner(), accepted(OTHER, otherRead));
		assertUnknown(refused(MY_ENDPOINT, otherRead));
	}

	/** A token whose only permission merely implies one with the prefix is accepted. */
	public void testAnImpliedPermissionAdmits() {
		String admin = _tokens.create(ADMIN);

		assertEquals(owner(), accepted(SUBMIT, admin));
	}

	/**
	 * An expired, an unknown token and one without a matching permission get the same answer; an
	 * unknown token and one without a matching permission also the same message.
	 */
	public void testRefusalsLookAlike() throws IOException {
		String expired = _tokens.create(SUBMIT);
		AccessTokenFixture.expire(expired);
		String unknown = AccessTokens.newToken();
		String unmatched = _tokens.create(OTHER_READ);

		CapturingHttpServletResponse expiredResponse = refused(MY_ENDPOINT, expired);
		CapturingHttpServletResponse unknownResponse = refused(MY_ENDPOINT, unknown);
		CapturingHttpServletResponse unmatchedResponse = refused(MY_ENDPOINT, unmatched);

		assertEquals(unknownResponse.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME),
			expiredResponse.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
		assertEquals(unknownResponse.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME),
			unmatchedResponse.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
		assertEquals(unknownResponse.errorMessage(), unmatchedResponse.errorMessage());
		assertUnknown(expiredResponse);
		assertUnknown(unknownResponse);
		assertUnknown(unmatchedResponse);
	}

	/** A configuration without a scope prefix is an error. */
	public void testTheScopePrefixIsMandatory() throws ConfigurationException {
		String start = "<authentication class='" + AccessTokenAuthentication.class.getName() + "' domain='tokens'";
		AccessTokenAuthentication.Config<?> configured = parse(start + " scope-prefix='" + MY_ENDPOINT + "'/>");
		assertEquals(MY_ENDPOINT, configured.getScopePrefix());
		try {
			parse(start + "/>");
			fail("A personal access token authentication without scope prefix must not be configured.");
		} catch (ConfigurationException ex) {
			// Expected.
		}
	}

	/**
	 * A caller passes {@link EndpointAuthentication.Caller#requireScope(String, HttpServletResponse)}
	 * with a scope of its token, also an implied one; a missing scope is answered with a
	 * {@code 403} naming it.
	 */
	public void testRequireScope() throws AuthenticationFailure, IOException {
		EndpointAuthentication.Caller caller = resolve(MY_ENDPOINT, _tokens.create(ADMIN));

		CapturingHttpServletResponse granted = new CapturingHttpServletResponse();
		assertTrue(caller.requireScope(ADMIN, granted));
		assertTrue("An implied scope is granted.", caller.requireScope(SUBMIT, granted));
		assertFalse(granted.errorSent());
		assertNull(granted.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));

		CapturingHttpServletResponse refused = new CapturingHttpServletResponse();
		assertFalse(caller.requireScope(OTHER_READ, refused));
		assertEquals(HttpServletResponse.SC_FORBIDDEN, refused.errorStatus());
		assertEquals("Bearer realm=\"" + Version.getApplicationName() + "\",error=\""
			+ AuthorizationUtil.BEARER_ERROR_INSUFFICIENT_SCOPE + "\",scope=\"" + OTHER_READ + "\"",
			refused.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
	}

	/** A credential that names no scopes acts with the roles of its account and needs none. */
	public void testRequireScopeWithoutScopes() throws IOException {
		EndpointAuthentication.Caller caller = new EndpointAuthentication.Caller(owner(), ownerName(), null);

		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		assertTrue(caller.requireScope(SUBMIT, response));
		assertFalse(response.errorSent());
		assertNull(response.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
	}

	private static AccessTokenAuthentication.Config<?> parse(String xml) throws ConfigurationException {
		return TypedConfiguration.parse("authentication", AccessTokenAuthentication.Config.class,
			CharacterContents.newContent(xml));
	}

	/** The scopes of a resolved caller contain what the permissions of the token imply. */
	public void testResolveReportsTheImpliedPermissions() throws AuthenticationFailure {
		String admin = _tokens.create(ADMIN);

		EndpointAuthentication.Caller caller = resolve(MY_ENDPOINT, admin);

		assertNotNull(caller);
		assertEquals(Set.of(ADMIN, SUBMIT), caller.scopes());
	}

	/**
	 * A refused token is a failed login, a request without a token is not.
	 */
	public void testFailedLogins() throws AuthenticationFailure {
		String valid = _tokens.create(SUBMIT);
		try (FailedLoginCounts failedLogins = new FailedLoginCounts()) {
			assertNotNull(resolve(MY_ENDPOINT, valid));
			failedLogins.assertNone();

			assertResolveFails(request(AccessTokens.newToken()));
			failedLogins.assertOne(FailedLoginMetric.API);

			assertResolveFails(AccessTokenFixture.request(null));
			failedLogins.assertNone();
		}
	}

	private static void assertResolveFails(HttpServletRequest request) {
		try {
			EndpointAuthentication.resolve(authenticator(MY_ENDPOINT), request, new CapturingHttpServletResponse(),
				TestAccessTokenAuthentication.class);
			fail("The request must be refused.");
		} catch (AuthenticationFailure ex) {
			// Expected.
		}
	}

	private static EndpointAuthentication.Caller resolve(String scopePrefix, String token)
			throws AuthenticationFailure {
		return EndpointAuthentication.resolve(authenticator(scopePrefix), request(token),
			new CapturingHttpServletResponse(), TestAccessTokenAuthentication.class);
	}

	private static void assertUnknown(CapturingHttpServletResponse response) {
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.errorStatus());
		String challenge = response.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME);
		assertTrue(challenge, challenge.startsWith(AccessTokenAuthentication.BEARER_SCHEME + ' '));
		assertTrue(challenge, challenge.contains("error=\"" + AuthorizationUtil.BEARER_ERROR_INVALID_TOKEN + "\""));
	}

	private static Person accepted(String scopePrefix, String token) {
		Authenticator authenticator = authenticator(scopePrefix);
		try {
			return authenticator.authenticate(request(token), new CapturingHttpServletResponse());
		} catch (AuthenticationFailure ex) {
			throw new AssertionError("The token must be accepted with the prefix " + scopePrefix + ".", ex);
		}
	}

	private static CapturingHttpServletResponse refused(String scopePrefix, String token) throws IOException {
		Authenticator authenticator = authenticator(scopePrefix);
		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		try {
			authenticator.authenticate(request(token), response);
			fail("The token must be refused with the prefix " + scopePrefix + ".");
		} catch (AuthenticationFailure ex) {
			ex.enhanceResponse(response, PATH);
		}
		return response;
	}

	private static Authenticator authenticator(String scopePrefix) {
		AccessTokenAuthentication.Config<?> config =
			TypedConfiguration.newConfigItem(AccessTokenAuthentication.Config.class);
		config.setDomain("tokens");
		config.setScopePrefix(scopePrefix);
		return TypedConfigUtil.createInstance(config).createAuthenticator(List.of());
	}

	/** A request presenting the given token as bearer token. */
	private static HttpServletRequest request(String token) {
		return AccessTokenFixture.request(AccessTokenAuthentication.headerValue(token));
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return AccessTokenFixture.suite(TestAccessTokenAuthentication.class);
	}

}
