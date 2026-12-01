/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.accesscontrol;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;

import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.gui.layout.TLLayoutServlet;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Test of {@link SessionService#getLoggedInUser(HttpServletRequest)} and
 * {@link SessionService#getLoggedInUser(HttpSession)}.
 */
public class TestSessionServiceLoggedInUser extends BasicTestCase {

	private UserSessionCleanup _userSessions;

	private InvocationContext _invocation;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", TLLayoutServlet.class.getName());
		_invocation = runner.newClient().newInvocation(new PostMethodWebRequest("http://ignore/lpServlet"));
	}

	@Override
	protected void tearDown() throws Exception {
		HttpSession session = request().getSession(false);
		if (session != null) {
			SessionService.getInstance().invalidateSession(session);
		}
		_invocation = null;
		// The logins of this test are recorded as user sessions, which must not be seen by later
		// tests that share the knowledge base.
		_userSessions.deleteCreated();
		super.tearDown();
	}

	/**
	 * A request without a session has no logged-in user.
	 */
	public void testNoSession() {
		assertNull(request().getSession(false));
		assertNull(service().getLoggedInUser(request()));
	}

	/**
	 * A request whose HTTP session is not registered with the {@link SessionService} has no
	 * logged-in user.
	 */
	public void testUnregisteredSession() {
		HttpSession session = request().getSession(true);
		assertNull(service().getLoggedInUser(request()));
		assertNull(service().getLoggedInUser(session));
	}

	/**
	 * A session of the anonymous user is no login.
	 */
	public void testAnonymousSession() throws Exception {
		Person anonymous = PersonManager.getManager().getAnonymous();
		assertNotNull("No anonymous account.", anonymous);

		HttpSession session = login(anonymous);

		assertEquals("The session must be registered with the anonymous user.", anonymous,
			service().getUser(session.getId()));
		assertNull(service().getLoggedInUser(request()));
		assertNull(service().getLoggedInUser(session));
	}

	/**
	 * A session of a regular user delivers that user.
	 */
	public void testUserSession() throws Exception {
		Person root = PersonManager.getManager().getRoot();

		HttpSession session = login(root);

		assertEquals(root, service().getLoggedInUser(request()));
		assertEquals(root, service().getLoggedInUser(session));
	}

	/**
	 * An invalidated session has no logged-in user any more.
	 */
	public void testInvalidatedSession() throws Exception {
		Person root = PersonManager.getManager().getRoot();
		HttpSession session = login(root);
		assertEquals(root, service().getLoggedInUser(session));

		service().invalidateSession(session);

		assertNull(service().getLoggedInUser(request()));
		assertNull(service().getLoggedInUser(session));
	}

	private HttpSession login(Person user) throws Exception {
		HttpServletRequest request = request();
		HttpServletResponse response = _invocation.getResponse();
		// Keep the session context of the test thread.
		return ThreadContext.inSystemContext(TestSessionServiceLoggedInUser.class,
			() -> service().loginUser(request, response, user));
	}

	private HttpServletRequest request() {
		return _invocation.getRequest();
	}

	private static SessionService service() {
		return SessionService.getInstance();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestSessionServiceLoggedInUser.class),
			SessionService.Module.INSTANCE, Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
