/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.authentication.http.basic;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpServletRequest;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.http.basic.BasicUserAuthenticator;
import com.top_logic.service.openapi.server.authentication.http.basic.I18NConstants;

/**
 * Test of {@link BasicUserAuthenticator}: the password of an
 * {@link Person#isAgentAccount() agent account} admits nobody, because an agent account never logs
 * in.
 */
public class TestBasicUserAuthenticator extends TestCase {

	private static final String PASSWORD = "basic-Test-1234";

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_account = ThreadContext.inSystemContext(TestBasicUserAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				Person result = Person.create(kb(), "basicAuthAccount",
					PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.getAuthenticationDevice().setPassword(result, PASSWORD.toCharArray());
				tx.commit();
				return result;
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		ThreadContext.inSystemContext(TestBasicUserAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				_account.tDelete();
				tx.commit();
			}
		});
		super.tearDown();
	}

	/**
	 * The correct password of an account admits the account, until the account becomes an agent
	 * account.
	 */
	public void testAgentAccountIsRefused() throws Exception {
		BasicUserAuthenticator authenticator = new BasicUserAuthenticator();
		HttpServletRequest request = request("basicAuthAccount", PASSWORD);
		assertEquals(_account, authenticator.authenticate(request, null));

		ThreadContext.inSystemContext(TestBasicUserAuthenticator.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				_account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, true);
				tx.commit();
			}
		});
		try {
			authenticator.authenticate(request, null);
			fail("The password of an agent account must be refused.");
		} catch (AuthenticationFailure ex) {
			assertEquals(I18NConstants.AUTH_FAILED_AGENT_ACCOUNT, ex.getErrorKey());
		}
	}

	/**
	 * A {@link HttpServletRequest} with the given user name and password in the header for HTTP
	 * Basic authentication.
	 */
	private static HttpServletRequest request(String user, String password) {
		String credentials = Base64.getEncoder()
			.encodeToString((user + ':' + password).getBytes(StandardCharsets.UTF_8));
		return (HttpServletRequest) Proxy.newProxyInstance(HttpServletRequest.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> {
				if ("getHeader".equals(method.getName())) {
					return AuthorizationUtil.AUTHORIZATION_HEADER_NAME.equalsIgnoreCase((String) args[0])
						? "Basic " + credentials : null;
				}
				throw new UnsupportedOperationException(method.getName());
			});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The {@link Test} suite of this test case.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestBasicUserAuthenticator.class,
			ServiceTestSetup.createStarterFactoryForModules(TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE));
	}

}
