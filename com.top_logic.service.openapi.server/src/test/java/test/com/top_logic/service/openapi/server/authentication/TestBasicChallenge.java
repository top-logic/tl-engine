/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.authentication;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.version.Version;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.common.authentication.http.LoginCredentials;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicAuthentication;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicAuthenticator;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicTechnicalAuthenticator;
import com.top_logic.service.openapi.server.authentication.http.basic.I18NConstants;

/**
 * Test that a {@link BasicAuthenticator} answers every refusal with the challenge
 * {@code WWW-Authenticate: Basic}, so that a browser asks again after a wrong password.
 */
@SuppressWarnings("javadoc")
public class TestBasicChallenge extends TestCase {

	private static final String USER = "technical-user";

	private static final String PASSWORD = "valid-password";

	public void testWrongPasswordOfAnAccount() throws IOException {
		String root = ThreadContext.inSystemContext(TestBasicChallenge.class,
			() -> PersonManager.getManager().getRoot().getName());

		assertChallenged(userAuthenticator(), basicRequest(root, "wrong-password"),
			I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
		assertChallenged(userAuthenticator(), basicRequest("no-such-account", "wrong-password"),
			I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
	}

	public void testWrongPasswordOfATechnicalUser() throws IOException {
		assertChallenged(technicalAuthenticator(), basicRequest(USER, "wrong-password"),
			I18NConstants.AUTH_FAILED_WRONG_AUTHENTICATION_DATA);
	}

	public void testAnotherScheme() throws IOException {
		assertChallenged(technicalAuthenticator(), request(AuthorizationUtil.toBearerAuthenticationHeader("token")),
			I18NConstants.AUTH_FAILED_NO_BASIC_AUTH);
	}

	public void testNoCredentials() throws IOException {
		assertChallenged(technicalAuthenticator(), request(null), I18NConstants.AUTH_FAILED_MISSING_AUTHENTICATION_DATA);
	}

	private static void assertChallenged(Authenticator authenticator, HttpServletRequest request, ResKey expectedError)
			throws IOException {
		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		try {
			authenticator.authenticate(request, response);
			fail("Authentication must fail.");
		} catch (AuthenticationFailure ex) {
			assertEquals(expectedError, ex.getErrorKey());
			ex.enhanceResponse(response, "/api");
		}
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.errorStatus());
		assertEquals("Basic realm=\"" + Version.getApplicationName() + "\"",
			response.getHeader(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
	}

	private static Authenticator userAuthenticator() {
		BasicAuthentication.Config<?> authentication = TypedConfiguration.newConfigItem(BasicAuthentication.Config.class);
		authentication.setDomain("login");
		authentication.setInUserContext(true);
		return TypedConfigUtil.createInstance(authentication).createAuthenticator(List.of());
	}

	private static Authenticator technicalAuthenticator() {
		LoginCredentials login = TypedConfiguration.newConfigItem(LoginCredentials.class);
		login.setUser(USER);
		login.setPassword(FixedSecretSource.config(PASSWORD));
		return new BasicTechnicalAuthenticator(List.of(login));
	}

	private static HttpServletRequest basicRequest(String user, String password) {
		return request(AuthorizationUtil.createBasicAuthAuthorizationHeader(user, password));
	}

	/**
	 * A request carrying the given value in the header
	 * {@link AuthorizationUtil#AUTHORIZATION_HEADER_NAME}, or no such header for <code>null</code>.
	 */
	private static HttpServletRequest request(String authorization) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				if ("getHeader".equals(method.getName())) {
					return AuthorizationUtil.AUTHORIZATION_HEADER_NAME.equals(args[0]) ? authorization : null;
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestBasicChallenge.class,
			ServiceTestSetup.createStarterFactoryForModules(TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE));
	}
}
