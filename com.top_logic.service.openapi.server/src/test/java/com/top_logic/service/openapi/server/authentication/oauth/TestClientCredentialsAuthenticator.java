/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.oauth;

import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletRequest;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.sun.net.httpserver.HttpServer;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.common.authentication.oauth.DefaultURIProvider;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;

/**
 * Test of the account a {@link ClientCredentialsAuthenticator} names for an access token: an
 * {@link Person#isAgentAccount() agent account} only where the administrator maps the client to
 * it, never where the claims of the token name it, also not for a token that is cached.
 *
 * <p>
 * A local introspection endpoint answers each token as active, issued to {@link #CLIENT} for the
 * user {@link #USER}.
 * </p>
 */
public class TestClientCredentialsAuthenticator extends TestCase {

	private static final String CLIENT = "test-client";

	private static final String USER = "tokenAccount";

	private HttpServer _introspection;

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_introspection = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_introspection.createContext("/introspect", exchange -> {
			long expiry = System.currentTimeMillis() / 1000 + 600;
			byte[] body = ("{\"active\":true,\"client_id\":\"" + CLIENT + "\",\"username\":\"" + USER
				+ "\",\"exp\":" + expiry + "}").getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(body);
			}
		});
		_introspection.start();
		_account = inSystemContext(() -> Person.create(kb(), USER, null));
	}

	@Override
	protected void tearDown() throws Exception {
		_introspection.stop(0);
		inSystemContext(() -> {
			if (_account.tValid()) {
				_account.tDelete();
			}
			return null;
		});
		super.tearDown();
	}

	/** The claims of a token that name an agent account are refused. */
	public void testAgentAccountFromClaims() throws Exception {
		setAgentAccount();
		assertRefused(authenticator(Map.of()), "token-agent-claims");
	}

	/** The mapping of the administrator may name an agent account for a client. */
	public void testAgentAccountFromMapping() throws Exception {
		setAgentAccount();
		assertEquals(_account, authenticator(Map.of(CLIENT, USER)).authenticate(request("token-agent-mapped"), null));
	}

	/**
	 * A token whose claims named an account before it became an agent account is refused from then
	 * on, also while the account of the token is cached.
	 */
	public void testCachedTokenOfLaterAgentAccount() throws Exception {
		ClientCredentialsAuthenticator authenticator = authenticator(Map.of());
		assertEquals(_account, authenticator.authenticate(request("token-agent-later"), null));

		setAgentAccount();

		assertRefused(authenticator, "token-agent-later");
	}

	/**
	 * A cached token whose account was deleted after caching is resolved again, which refuses it,
	 * instead of reading the deleted account.
	 */
	public void testCachedTokenOfDeletedAccount() throws Exception {
		ClientCredentialsAuthenticator authenticator = authenticator(Map.of());
		assertEquals(_account, authenticator.authenticate(request("token-deleted-account"), null));

		inSystemContext(() -> {
			_account.tDelete();
			return null;
		});

		try {
			authenticator.authenticate(request("token-deleted-account"), null);
			fail("The token of a deleted account must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(com.top_logic.service.openapi.server.authentication.impl.I18NConstants.NO_SUCH_ACCOUNT__USER
				.fill(USER), ex.getErrorKey());
		}
	}

	private static void assertRefused(ClientCredentialsAuthenticator authenticator, String token) {
		try {
			authenticator.authenticate(request(token), null);
			fail("An agent account named by the claims of a token must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(I18NConstants.ERROR_AGENT_ACCOUNT_IN_TOKEN__USER.fill(USER), ex.getErrorKey());
		}
	}

	private void setAgentAccount() {
		inSystemContext(() -> {
			_account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
			return null;
		});
	}

	private ClientCredentialsAuthenticator authenticator(Map<String, String> userNameByClientId)
			throws Exception {
		ServerCredentials.Config<?> config = TypedConfiguration.newConfigItem(ServerCredentials.Config.class);
		config.setInUserContext(true);
		DefaultURIProvider.Config uris = TypedConfiguration.newConfigItem(DefaultURIProvider.Config.class);
		String base = "http://127.0.0.1:" + _introspection.getAddress().getPort();
		uris.update(uris.descriptor().getProperty(DefaultURIProvider.Config.TOKEN_URL), new URL(base + "/token"));
		uris.update(uris.descriptor().getProperty(DefaultURIProvider.Config.INTROSPECTION_URL),
			new URL(base + "/introspect"));
		config.setURIProvider(uris);
		ServerCredentialSecret secret = TypedConfiguration.newConfigItem(ServerCredentialSecret.class);
		return new ClientCredentialsAuthenticator(config, secret, null, userNameByClientId);
	}

	/** A {@link HttpServletRequest} that presents the given bearer token. */
	private static HttpServletRequest request(String token) {
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				if ("getHeader".equals(method.getName())) {
					return AuthorizationUtil.AUTHORIZATION_HEADER_NAME.equalsIgnoreCase((String) args[0])
						? "Bearer " + token : null;
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	/** Commits the change of the given computation in a system context. */
	private static <T> T inSystemContext(Supplier<T> change) {
		return ThreadContext.inSystemContext(TestClientCredentialsAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				T result = change.get();
				tx.commit();
				return result;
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
		return KBSetup.getSingleKBTest(TestClientCredentialsAuthenticator.class,
			ServiceTestSetup.createStarterFactoryForModules(PersonManager.Module.INSTANCE));
	}

}
