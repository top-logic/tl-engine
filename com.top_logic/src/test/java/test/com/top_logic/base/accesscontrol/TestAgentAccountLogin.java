/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.accesscontrol;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.gui.layout.TLLayoutServlet;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Test that an {@link Person#isAgentAccount() agent account} never logs in: no login path accepts
 * it, no session is bound to it, and marking an account ends its sessions.
 */
public class TestAgentAccountLogin extends BasicTestCase {

	private static final String PASSWORD = "agent-Test-1234";

	private static final String WRONG_PASSWORD = "wrong-Test-1234";

	private UserSessionCleanup _userSessions;

	private Person _account;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(kb());
		_account = ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				Person result = Person.create(kb(), "agentLoginAccount",
					PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.getAuthenticationDevice().setPassword(result, PASSWORD.toCharArray());
				tx.commit();
				return result;
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		if (_account.tValid()) {
			ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
				try (Transaction tx = kb().beginTransaction()) {
					_account.tDelete();
					tx.commit();
				}
			});
		}
		_userSessions.deleteCreated();
		super.tearDown();
	}

	/**
	 * The correct password of an agent account is refused with the reason that it is an agent
	 * account. Clearing the mark restores the login.
	 */
	public void testPasswordLogin() throws Exception {
		assertTrue(checkUserPassword(PASSWORD));

		setAgentAccount(true);
		try {
			checkUserPassword(PASSWORD);
			fail("Login of an agent account must be refused.");
		} catch (AccountLockedException ex) {
			assertEquals(I18NConstants.ERROR_AGENT_ACCOUNT_LOGIN, ex.getReason());
		}

		setAgentAccount(false);
		assertTrue(checkUserPassword(PASSWORD));
	}

	/**
	 * A wrong password of an agent account gets the refusal of any other account, which does not
	 * disclose the mark.
	 */
	public void testWrongPassword() throws Exception {
		setAgentAccount(true);
		assertFalse(checkUserPassword(WRONG_PASSWORD));
	}

	/**
	 * The login after an external authentication (OpenID Connect, SAML, HTTP Basic, the login of
	 * the container) refuses an agent account, and creates no session.
	 */
	public void testExternalLogin() throws Exception {
		setAgentAccount(true);
		InvocationContext invocation = newInvocation();
		try {
			ThreadContext.<Void, Exception, RuntimeException> inSystemContext(TestAgentAccountLogin.class, () -> {
				Login.getInstance().loginFromExternalAuth(invocation.getRequest(), invocation.getResponse(), _account);
				return null;
			});
			fail("External login of an agent account must be refused.");
		} catch (AccountLockedException ex) {
			assertEquals(I18NConstants.ERROR_AGENT_ACCOUNT_LOGIN, ex.getReason());
			assertNull("No session must be created.", invocation.getRequest().getSession(false));
		}
	}

	/**
	 * {@link SessionService#loginUser(jakarta.servlet.http.HttpServletRequest, jakarta.servlet.http.HttpServletResponse, Person)}
	 * refuses an agent account, whichever way the login was reached.
	 */
	public void testNoSession() throws Exception {
		setAgentAccount(true);
		InvocationContext invocation = newInvocation();
		try {
			ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
				SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), _account);
			});
			fail("Session login of an agent account must be refused.");
		} catch (AccountLockedException ex) {
			assertNull("No session must be created.", invocation.getRequest().getSession(false));
		}
	}

	/**
	 * Marking an account as agent account ends its running sessions, while the sessions of other
	 * accounts are kept.
	 */
	public void testMarkingEndsSessions() throws Exception {
		SessionService service = SessionService.getInstance();
		HttpSession agentSession = login(_account);
		HttpSession otherSession = login(PersonManager.getManager().getRoot());
		String otherSessionId = otherSession.getId();
		try {
			setAgentAccount(true);

			// The session is terminated in the background.
			long timeout = System.currentTimeMillis() + 10000;
			while (isValid(agentSession)) {
				assertTrue("Session of the agent account not terminated.", System.currentTimeMillis() < timeout);
				Thread.sleep(20);
			}
			assertTrue("Session of other account must be kept.", service.getSessionIDs().contains(otherSessionId));
		} finally {
			service.terminateSession(otherSessionId);
		}
	}

	private boolean checkUserPassword(String password) throws Exception {
		InvocationContext invocation = newInvocation();
		return ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
			return Login.getInstance().checkUserPassword(_account.getName(), password.toCharArray(),
				invocation.getRequest(), invocation.getResponse());
		});
	}

	private void setAgentAccount(boolean agentAccount) {
		ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
			try (Transaction tx = kb().beginTransaction()) {
				_account.tSetDataBoolean(Person.AGENT_ACCOUNT_ATTR, agentAccount);
				tx.commit();
			}
		});
		assertEquals(agentAccount, _account.isAgentAccount());
	}

	private static HttpSession login(Person user) throws Exception {
		InvocationContext invocation = newInvocation();
		return ThreadContext.inSystemContext(TestAgentAccountLogin.class, () -> {
			return SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), user);
		});
	}

	private static InvocationContext newInvocation() throws Exception {
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", TLLayoutServlet.class.getName());
		return runner.newClient().newInvocation(new PostMethodWebRequest("http://ignore/lpServlet"));
	}

	private static boolean isValid(HttpSession session) {
		try {
			session.getCreationTime();
			return true;
		} catch (IllegalStateException ex) {
			return false;
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test innerTest = new TestSuite(TestAgentAccountLogin.class);
		innerTest = ServiceTestSetup.createSetup(innerTest, SessionService.Module.INSTANCE, Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(innerTest);
	}

}
