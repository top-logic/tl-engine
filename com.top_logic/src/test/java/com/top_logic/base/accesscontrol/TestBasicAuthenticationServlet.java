/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.httpunit.WebRequest;
import com.meterware.httpunit.WebResponse;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.version.Version;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Test of {@link BasicAuthenticationServlet}: a header without readable credentials is answered
 * with the same challenge as a missing one, while rejected credentials lead to the login page.
 */
@SuppressWarnings("javadoc")
public class TestBasicAuthenticationServlet extends BasicTestCase {

	/** {@link BasicAuthenticationServlet} that is active without a configuration. */
	public static class EnabledServlet extends BasicAuthenticationServlet {
		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}
	}

	/** Stand-in for the page that shows a rejected login. */
	public static class LoginRetryServlet extends HttpServlet {
		static final String MARKER = "login-retry-page";

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
			response.getWriter().write(MARKER);
		}
	}

	private static final String SERVLET = "basicAuth";

	private static final String USER = "basicAuthUser";

	private static final String PASSWORD = "basic:Test-1234";

	private ServletUnitClient _client;

	private UserSessionCleanup _userSessions;

	private Person _account;

	private CollectingLogListener _log;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(kb());
		_account = ThreadContext.inSystemContext(TestBasicAuthenticationServlet.class, () -> {
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				Person result = Person.create(kb(), USER, PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.getAuthenticationDevice().setPassword(result, PASSWORD.toCharArray());
				tx.commit();
				return result;
			}
		});

		ServletRunner runner = new ServletRunner();
		runner.registerServlet(SERVLET, EnabledServlet.class.getName());
		runner.registerServlet(ApplicationPages.getInstance().getLoginRetrySSOPage(),
			LoginRetryServlet.class.getName());
		_client = runner.newClient();
		// Otherwise, the text of an error page is not available.
		_client.setExceptionsThrownOnErrorStatus(false);
		_log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
	}

	@Override
	protected void tearDown() throws Exception {
		_log.deactivate();
		ThreadContext.inSystemContext(TestBasicAuthenticationServlet.class, () -> {
			// Otherwise, the deletion ends the sessions in the background.
			SessionService.getInstance().terminateSessions(_account);
			try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				_account.tDelete();
				tx.commit();
			}
		});
		_userSessions.deleteCreated();
		super.tearDown();
	}

	public void testMissingHeader() throws Exception {
		assertChallenged(null);
	}

	public void testNoSeparator() throws Exception {
		assertChallenged("Basic eA==");
	}

	public void testInvalidBase64() throws Exception {
		assertChallenged("Basic " + USER + ":" + PASSWORD);
	}

	public void testEmptyValue() throws Exception {
		assertChallenged("Basic ");
		assertChallenged("Basic");
	}

	public void testAnotherScheme() throws Exception {
		assertChallenged(AuthorizationUtil.toBearerAuthenticationHeader("s3cret-token"));
	}

	public void testValidCredentials() throws Exception {
		assertLoggedIn(AuthorizationUtil.createBasicAuthAuthorizationHeader(USER, PASSWORD));
	}

	/** The name of the scheme is case-insensitive (RFC 7235, section 2.1). */
	public void testSchemeInLowerCase() throws Exception {
		String header = AuthorizationUtil.createBasicAuthAuthorizationHeader(USER, PASSWORD);
		assertLoggedIn("basic" + header.substring("basic".length()));
	}

	public void testWrongPassword() throws Exception {
		assertLoginPage(AuthorizationUtil.createBasicAuthAuthorizationHeader(USER, "wrong-password"));
	}

	public void testUnknownAccount() throws Exception {
		assertLoginPage(AuthorizationUtil.createBasicAuthAuthorizationHeader("no-such-account", PASSWORD));
	}

	private void assertChallenged(String authorization) throws Exception {
		_log.getAndClearLogEntries();
		WebResponse response = service(authorization);

		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getResponseCode());
		assertEquals("Basic realm=\"" + Version.getApplicationName() + "\"",
			response.getHeaderField(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
		assertContains(ApplicationPages.getInstance().getLoginRetrySSOPage(), response.getText());

		List<LogEntry> entries = _log.getAndClearLogEntries();
		for (LogEntry entry : entries) {
			String message = entry.getMessage();
			assertFalse("No error must be logged: " + message,
				entry.getPriority() == Level.ERROR || entry.getPriority() == Level.FATAL);
			assertFalse("No stack trace must be logged: " + message, entry.getException().hasValue());
			if (authorization != null && authorization.indexOf(' ') > 0) {
				String value = authorization.substring(authorization.indexOf(' ') + 1);
				assertFalse("The header must not be logged: " + message,
					!value.isEmpty() && message.contains(value));
			}
		}
	}

	private void assertLoggedIn(String authorization) throws Exception {
		InvocationContext invocation = invoke(authorization);

		assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, invocation.getServletResponse().getResponseCode());
		assertEquals(_account, SessionService.getInstance().getLoggedInUser(invocation.getRequest()));
	}

	private void assertLoginPage(String authorization) throws Exception {
		WebResponse response = service(authorization);

		assertEquals(HttpServletResponse.SC_OK, response.getResponseCode());
		assertNull(response.getHeaderField(AuthorizationUtil.AUTHENTICATE_RESPONSE_HEADER_NAME));
		assertContains(LoginRetryServlet.MARKER, response.getText());
	}

	private WebResponse service(String authorization) throws Exception {
		return invoke(authorization).getServletResponse();
	}

	/**
	 * Lets the servlet answer a request with the given header
	 * {@link AuthorizationUtil#AUTHORIZATION_HEADER_NAME}, or without one for <code>null</code>.
	 */
	private InvocationContext invoke(String authorization) throws Exception {
		WebRequest request = new GetMethodWebRequest("http://ignore/" + SERVLET);
		if (authorization != null) {
			request.setHeaderField(AuthorizationUtil.AUTHORIZATION_HEADER_NAME, authorization);
		}
		InvocationContext invocation = _client.newInvocation(request);
		((BasicAuthenticationServlet) invocation.getServlet()).doPost(invocation.getRequest(),
			invocation.getResponse());
		return invocation;
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestBasicAuthenticationServlet.class),
			SessionService.Module.INSTANCE, Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
