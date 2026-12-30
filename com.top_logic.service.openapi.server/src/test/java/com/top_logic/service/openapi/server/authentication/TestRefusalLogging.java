/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.service.openapi.server.impl.CapturingHttpServletResponse;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeyPosition;
import com.top_logic.service.openapi.common.authentication.apikey.APIKeySecret;
import com.top_logic.service.openapi.server.authentication.apikey.APIKeyAuthentication;
import com.top_logic.service.openapi.server.authentication.apikey.ServerAPIKeySecret;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicTechnicalAuthenticator;
import com.top_logic.service.openapi.server.authentication.impl.CombinedResponseEnhancer;
import com.top_logic.service.openapi.server.authentication.impl.DefaultResponseEnhancer;

/**
 * Test of the log entries of a refused request ({@link DefaultResponseEnhancer},
 * {@link CombinedResponseEnhancer}): one line without a stack trace, unless the refusal has a cause.
 */
@SuppressWarnings("javadoc")
public class TestRefusalLogging extends TestCase {

	private static final String PATH = "/api";

	private static final String API_KEY_DOMAIN = "apikey";

	private CollectingLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		super.tearDown();
	}

	/** An endpoint accepting an API key or basic authentication. */
	public void testApiKeyOrBasic() throws IOException {
		Authenticator authenticator = apiKey().or(new BasicTechnicalAuthenticator(List.of()));

		assertPlainRefusal(authenticator, "Basic eA==");
		assertPlainRefusal(authenticator, "Basic user:s3cret");
		assertPlainRefusal(authenticator, null);
	}

	public void testMissingApiKey() throws IOException {
		assertPlainRefusal(apiKey(), null);
		assertEquals(1, _log.getLogEntries().size());
	}

	/** A request without any cookie is refused as one without the expected cookie. */
	public void testNoCookies() throws IOException {
		assertPlainRefusal(apiKey(APIKeyPosition.COOKIE), null);
	}

	public void testLockedAccount() throws IOException {
		Person account = ThreadContext.inSystemContext(TestRefusalLogging.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				Person result = Person.create(kb(), "refusalLoggingUser",
					PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.setLocked(true);
				tx.commit();
				return result;
			}
		});
		try {
			assertPlainRefusal((req, resp) -> EndpointAuthentication
				.resolve((r, s) -> account, req, resp, TestRefusalLogging.class).account(), null);
		} finally {
			ThreadContext.inSystemContext(TestRefusalLogging.class, () -> {
				try (Transaction tx = kb().beginTransaction()) {
					account.tDelete();
					tx.commit();
				}
			});
		}
	}

	/** A failure with a cause is an unexpected one, whose cause is needed to analyze it. */
	public void testFailureWithCause() throws IOException {
		IOException cause = new IOException("Connection refused");

		new AuthenticationFailure(ResKey.text("No answer."), cause).enhanceResponse(new CapturingHttpServletResponse(),
			PATH);

		List<LogEntry> entries = _log.getLogEntries();
		assertEquals(1, entries.size());
		assertSame(cause, entries.get(0).getException().get());
	}

	/** Neither the path nor a message quoting another server can forge a log line. */
	public void testLineBreaks() throws IOException {
		AuthenticationFailure failure = new AuthenticationFailure(ResKey.text("Declined\r\nforged\u2028line"));
		AuthenticationFailure combined = new AuthenticationFailure(ResKey.text("All declined\nforged"));
		combined.setResponseEnhancer(new CombinedResponseEnhancer(List.of(failure)));

		combined.enhanceResponse(new CapturingHttpServletResponse(), PATH + "\nforged");

		List<LogEntry> entries = _log.getLogEntries();
		assertEquals(2, entries.size());
		for (LogEntry entry : entries) {
			assertEquals(entry.getMessage(), 1, entry.getMessage().split("\\R", -1).length);
		}
	}

	private void assertPlainRefusal(Authenticator authenticator, String authorization) throws IOException {
		_log.clear();
		CapturingHttpServletResponse response = new CapturingHttpServletResponse();
		try {
			authenticator.authenticate(request(authorization), response);
			fail("Authentication must fail.");
		} catch (AuthenticationFailure ex) {
			ex.enhanceResponse(response, PATH);
		}
		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.errorStatus());
		assertFalse("The refusal must be logged.", _log.getLogEntries().isEmpty());
		for (LogEntry entry : _log.getLogEntries()) {
			assertEquals(Level.INFO, entry.getPriority());
			assertFalse("No stack trace must be logged: " + entry.getMessage(), entry.getException().hasValue());
			assertFalse(entry.getMessage(), entry.getMessage().contains("eA=="));
			assertFalse(entry.getMessage(), entry.getMessage().contains("s3cret"));
		}
	}

	private static Authenticator apiKey() {
		return apiKey(APIKeyPosition.HEADER);
	}

	private static Authenticator apiKey(APIKeyPosition position) {
		APIKeyAuthentication.Config<?> authentication =
			TypedConfiguration.newConfigItem(APIKeyAuthentication.Config.class);
		authentication.setDomain(API_KEY_DOMAIN);
		authentication.setPosition(position);
		authentication.setParameterName("X-API-Key");

		ServerAPIKeySecret secret = TypedConfiguration.newConfigItem(ServerAPIKeySecret.class);
		set(secret, APIKeySecret.DOMAIN, API_KEY_DOMAIN);
		set(secret, APIKeySecret.API_KEY, FixedSecretSource.config("valid-key"));

		return TypedConfigUtil.createInstance(authentication).createAuthenticator(List.of(secret));
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	private static HttpServletRequest request(String authorization) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class }, (proxy, method, args) -> {
				switch (method.getName()) {
					case "getHeader":
						return AuthorizationUtil.AUTHORIZATION_HEADER_NAME.equals(args[0]) ? authorization : null;
					case "getCookies", "removeAttribute", "setAttribute", "getAttribute":
						return null;
					default:
						throw new UnsupportedOperationException(method.getName());
				}
			});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestRefusalLogging.class,
			ServiceTestSetup.createStarterFactoryForModules(TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE));
	}

}
