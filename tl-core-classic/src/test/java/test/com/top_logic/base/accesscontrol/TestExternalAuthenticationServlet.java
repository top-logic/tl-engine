/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.accesscontrol;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.httpunit.PostMethodWebRequest;
import com.meterware.httpunit.WebRequest;
import com.meterware.httpunit.WebResponse;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.accesscontrol.BasicAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet.ForwardRequiredException;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.ExternalUserMapping;
import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.InMaintenanceModeException;
import com.top_logic.base.accesscontrol.Login.LoginDeniedException;
import com.top_logic.base.accesscontrol.Login.LoginFailedException;
import com.top_logic.base.accesscontrol.Login.UnknownAccountException;
import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.accesscontrol.VerificationResult;
import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.services.simpleajax.AJAXServlet;
import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.gui.layout.TLLayoutServlet;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.UpdateChainView;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowRegistryAccess;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.util.AbstractTopLogicServlet;
import com.top_logic.util.CachePolicy;
import com.top_logic.util.Resources;

/**
 * Test for the identity verification, the unknown account branch and the handling of rejected logins
 * of {@link ExternalAuthenticationServlet}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestExternalAuthenticationServlet extends BasicTestCase {

	/**
	 * {@link ExternalAuthenticationServlet} that opens the hooks under test and authenticates
	 * no one.
	 */
	public static class TestingServlet extends ExternalAuthenticationServlet {

		/**
		 * Number of calls to {@link #discardRejectedAuthentication(HttpServletRequest, HttpServletResponse)}.
		 */
		static final AtomicInteger _discards = new AtomicInteger();

		@Override
		protected void discardRejectedAuthentication(HttpServletRequest request, HttpServletResponse response) {
			_discards.incrementAndGet();
		}

		@Override
		public String getVerificationToken(HttpServletRequest request) {
			return super.getVerificationToken(request);
		}

		@Override
		public void writeVerificationResult(HttpServletResponse response, VerificationResult result)
				throws IOException {
			super.writeVerificationResult(response, result);
		}

		@Override
		protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request,
				HttpServletResponse response) {
			throw new UnsupportedOperationException("No external authentication in this test.");
		}

		@Override
		public void loginUser(Person person, HttpServletRequest request, HttpServletResponse response)
				throws InMaintenanceModeException {
			super.loginUser(person, request, response);
		}

	}

	/**
	 * {@link ExternalAuthenticationServlet} whose external authentication has verified the identity
	 * of {@link TestExternalAuthenticationServlet#LOGIN_NAME}, for whom the application has no
	 * account.
	 */
	public static class UnknownAccountServlet extends TestingServlet {

		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}

		@Override
		protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request,
				HttpServletResponse response) {
			throw new UnknownAccountException(LOGIN_NAME, "No account '" + LOGIN_NAME + "' in this application.");
		}

	}

	/**
	 * {@link ExternalAuthenticationServlet} that denies the login without having established who
	 * the user is.
	 */
	public static class DeniedServlet extends TestingServlet {

		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}

		@Override
		protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request,
				HttpServletResponse response) {
			throw new LoginDeniedException("Authentication rejected in this test.");
		}

	}

	/**
	 * {@link ExternalAuthenticationServlet} that denies the login with {@link #REASON} for the user.
	 */
	public static class DeniedWithReasonServlet extends TestingServlet {

		/**
		 * The reason of the denial to show the user.
		 */
		static final ResKey REASON = ResKey.text("Login refused with a reason in this test.");

		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}

		@Override
		protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request,
				HttpServletResponse response) {
			throw new LoginDeniedException(REASON, "Authentication rejected with a reason in this test.");
		}

	}

	/**
	 * {@link ExternalAuthenticationServlet} whose login fails with {@link #_failure}, before or after
	 * the session has been changed for the user (e.g. like a login whose tokens cannot be
	 * installed), or succeeds without a {@link #_failure}.
	 */
	public static class FailingLoginServlet extends TestingServlet {

		/**
		 * The user the external authentication reports.
		 */
		static volatile Person _user;

		/**
		 * The {@link RuntimeException}, {@link InMaintenanceModeException} or {@link Error} the login
		 * fails with, <code>null</code> for a successful login.
		 */
		static volatile Throwable _failure;

		/**
		 * Whether the login fails before the session is changed, otherwise after.
		 */
		static volatile boolean _failBeforeLogin;

		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}

		@Override
		protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request,
				HttpServletResponse response) {
			return LoginCredentials.fromUser(_user);
		}

		@Override
		public void loginUser(Person person, HttpServletRequest request, HttpServletResponse response)
				throws InMaintenanceModeException {
			if (!_failBeforeLogin) {
				super.loginUser(person, request, response);
			}
			if (_failure == null) {
				return;
			}
			if (_failure instanceof Error error) {
				throw error;
			}
			if (_failure instanceof InMaintenanceModeException maintenance) {
				throw maintenance;
			}
			throw (RuntimeException) _failure;
		}

		static void reset() {
			_user = null;
			_failure = null;
			_failBeforeLogin = false;
		}

	}

	/**
	 * {@link BasicAuthenticationServlet} that is enabled.
	 */
	public static class BasicServlet extends BasicAuthenticationServlet {

		@Override
		protected boolean isExtAuthEnabled() {
			return true;
		}

	}

	/**
	 * Stand-in for the page that a login failure is forwarded to.
	 */
	public static class LoginRetryServlet extends HttpServlet {

		/**
		 * Content of the page, by which the test recognizes that it was reached.
		 */
		public static final String MARKER = "login-retry-page";

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
			response.setContentType("text/plain");
			response.getWriter().write(MARKER);
			Object message = request.getAttribute(ExternalAuthenticationServlet.ERROR_MESSAGE_ATTRIBUTE);
			if (message != null) {
				response.getWriter().write(": " + message);
			}
		}

	}

	/**
	 * The name that the external authentication of {@link UnknownAccountServlet} reports.
	 */
	static final String LOGIN_NAME = "alice";

	/**
	 * Name of an account that does not exist in this application.
	 */
	private static final String UNKNOWN_ACCOUNT = "no-such-account-xyz";

	private static final String UNKNOWN_ACCOUNT_SERVLET = "unknownAccountServlet";

	private static final String DENIED_SERVLET = "deniedServlet";

	private static final String DENIED_WITH_REASON_SERVLET = "deniedWithReasonServlet";

	private static final String FAILING_LOGIN_SERVLET = "failingLoginServlet";

	private static final String BASIC_SERVLET = "basicServlet";

	private static final String AJAX_SERVLET = "ajaxServlet";

	private ServletUnitClient _client;

	private UserSessionCleanup _userSessions;

	private FailedLoginCounts _failedLogins;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());

		TestingServlet._discards.set(0);
		_failedLogins = new FailedLoginCounts();

		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", TLLayoutServlet.class.getName());
		runner.registerServlet(UNKNOWN_ACCOUNT_SERVLET, UnknownAccountServlet.class.getName());
		runner.registerServlet(DENIED_SERVLET, DeniedServlet.class.getName());
		runner.registerServlet(DENIED_WITH_REASON_SERVLET, DeniedWithReasonServlet.class.getName());
		runner.registerServlet(BASIC_SERVLET, BasicServlet.class.getName());
		runner.registerServlet(AJAX_SERVLET, AJAXServlet.class.getName());
		runner.registerServlet(FAILING_LOGIN_SERVLET, FailingLoginServlet.class.getName());
		runner.registerServlet(ApplicationPages.getInstance().getLoginRetrySSOPage(),
			LoginRetryServlet.class.getName());
		_client = runner.newClient();
	}

	@Override
	protected void tearDown() throws Exception {
		_client = null;
		_failedLogins.close();
		// The logins of this test are recorded as user sessions, which must not be seen by later
		// tests that share the knowledge base.
		_userSessions.deleteCreated();

		super.tearDown();
	}

	/**
	 * A request without the parameter is an ordinary login, one with it names a verification.
	 */
	public void testVerificationToken() throws Exception {
		TestingServlet servlet = new TestingServlet();

		assertNull("Without the parameter the request is an ordinary login.",
			servlet.getVerificationToken(request("http://ignore/lpServlet")));
		assertNull("An empty parameter names no verification.",
			servlet.getVerificationToken(
				request("http://ignore/lpServlet?" + ExternalAuthenticationServlet.VERIFICATION_PARAM + "=")));
		assertEquals("abc-123", servlet.getVerificationToken(
			request("http://ignore/lpServlet?" + ExternalAuthenticationServlet.VERIFICATION_PARAM + "=abc-123")));
	}

	/**
	 * Every outcome produces a page that says what happened, and exactly the results delivered to
	 * the window that asked - accepted or refused - try to close the window.
	 */
	public void testResultPage() throws Exception {
		assertPage(VerificationResult.verified(I18NConstants.IDENTITY_VERIFIED).delivered(), true);
		assertPage(VerificationResult.refused(I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED).delivered(), true);
		assertPage(VerificationResult.verified(I18NConstants.IDENTITY_VERIFIED), false);
		assertPage(VerificationResult.refused(I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED), false);
		assertPage(VerificationResult.mismatch(), false);
		assertPage(VerificationResult.unknown(), false);
		assertPage(VerificationResult.expired().delivered(), true);
		assertPage(VerificationResult.expired(), false);
	}

	private void assertPage(VerificationResult result, boolean closesWindow) throws Exception {
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest("http://ignore/lpServlet"));
		new TestingServlet().writeVerificationResult(invocation.getResponse(), result);
		String page = invocation.getServletResponse().getText();

		assertContains("<!DOCTYPE html>", page);
		assertContains(Resources.getInstance().getString(I18NConstants.IDENTITY_VERIFICATION_TITLE), page);
		assertContains(Resources.getInstance().getString(result.getMessage()), page);
		assertEquals("Exactly a delivered result may close the window.", closesWindow,
			page.contains("window.close()"));
	}

	/**
	 * A name that the application has no account for is reported as such, together with the name
	 * that was looked up.
	 */
	public void testUnknownAccountLookup() throws Exception {
		assertNull("Test requires that no such account exists.", Person.byName(UNKNOWN_ACCOUNT));

		try {
			ExternalUserMapping.findAccount(UNKNOWN_ACCOUNT);
			fail("An account that does not exist must not be found.");
		} catch (UnknownAccountException ex) {
			assertEquals(UNKNOWN_ACCOUNT, ex.getLoginName());
		}
	}

	/**
	 * A user whose identity the external authentication has verified, but who has no account, is
	 * sent to the page that says so, with their login name in the URL.
	 */
	public void testUnknownAccountRedirect() throws Exception {
		WebResponse response = service(UNKNOWN_ACCOUNT_SERVLET);

		assertEquals("An unknown account is redirected to the page explaining that.",
			HttpServletResponse.SC_MOVED_TEMPORARILY, response.getResponseCode());
		assertEquals(ApplicationPages.getInstance().getUnknownAccountPage() + "?"
			+ ExternalAuthenticationServlet.LOGIN_NAME_PARAM + "=" + LOGIN_NAME,
			response.getHeaderField("Location"));
	}

	/**
	 * A denial that does not establish who the user is stays with the login page.
	 */
	public void testLoginDeniedForward() throws Exception {
		WebResponse response = service(DENIED_SERVLET);

		assertEquals("A denial without an established identity must not be redirected.",
			HttpServletResponse.SC_OK, response.getResponseCode());
		assertNull("A denial without an established identity must not be redirected.",
			response.getHeaderField("Location"));
		assertContains(LoginRetryServlet.MARKER, response.getText());
	}

	/**
	 * A denial without reason tells the user only that the login failed.
	 */
	public void testLoginDeniedGeneralMessage() throws Exception {
		assertDeniedMessage(DENIED_SERVLET, I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED);
	}

	/**
	 * The {@link LoginDeniedException#getReason() reason} of a denial reaches the login retry page
	 * and is reported as {@link ExternalLoginFailure} of the session.
	 */
	public void testLoginDeniedReason() throws Exception {
		assertDeniedMessage(DENIED_WITH_REASON_SERVLET, DeniedWithReasonServlet.REASON);
	}

	private void assertDeniedMessage(String servletName, ResKey expected) throws Exception {
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest("http://ignore/" + servletName));
		ExternalAuthenticationServlet servlet = (ExternalAuthenticationServlet) invocation.getServlet();
		servlet.doPost(invocation.getRequest(), invocation.getResponse());

		String page = invocation.getServletResponse().getText();
		assertContains(LoginRetryServlet.MARKER, page);
		assertContains(Resources.getInstance().getString(expected), page);
		assertEquals(expected, ExternalLoginFailure.take(invocation.getRequest().getSession(false)));
	}

	/**
	 * A login that fails after the session has been established for the user ends that session,
	 * so that no later request reuses a session the login has not completed (Ticket #30110).
	 */
	public void testFailedLoginEndsSession() throws Exception {
		assertFailedLoginEndsSession(new IllegalStateException("Installing the tokens failed in this test."));
	}

	/**
	 * A login failing with an {@link Error} after the session has been established ends that
	 * session as well.
	 */
	public void testFailedLoginWithErrorEndsSession() throws Exception {
		assertFailedLoginEndsSession(new AssertionError("Unexpected state in this test."));
	}

	/**
	 * A login denied after the session has been established (e.g. by an override checking the
	 * claims after the login) ends that session as well.
	 */
	public void testLoginDeniedAfterLoginEndsSession() throws Exception {
		assertFailedLoginEndsSession(new LoginDeniedException("Claims rejected in this test."));
	}

	private void assertFailedLoginEndsSession(Throwable failure) throws Exception {
		SessionService service = SessionService.getInstance();
		Person user = createPerson("externalFailedLoginUser");
		try {
			FailingLoginServlet._user = user;
			FailingLoginServlet._failure = failure;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			doPost(invocation);

			assertContains(LoginRetryServlet.MARKER, invocation.getServletResponse().getText());
			for (String sessionId : service.getSessionIDs()) {
				assertNotEquals("Session of the failed login still registered.", user, service.getUser(sessionId));
			}
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	/**
	 * A login that fails before it has changed the session of the request keeps that session, also
	 * if it already belongs to the user of the failed login.
	 */
	public void testLoginFailedBeforeLoginKeepsSession() throws Exception {
		SessionService service = SessionService.getInstance();
		Person user = createPerson("externalKeptSessionUser");
		try {
			FailingLoginServlet._user = user;
			FailingLoginServlet._failure = new IllegalStateException("Failure before the login in this test.");
			FailingLoginServlet._failBeforeLogin = true;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
				() -> service.loginUser(request, invocation.getResponse(), user));
			String sessionId = session.getId();

			doPost(invocation);

			assertContains(LoginRetryServlet.MARKER, invocation.getServletResponse().getText());
			assertEquals("Session not touched by the failed login must be kept.", user, service.getUser(sessionId));
			assertTrue("Session not touched by the failed login must be kept.", service.validateSession(request));

			service.terminateSession(sessionId);
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	/**
	 * A login rejected because the application has no account for the authenticated identity
	 * discards that identity.
	 */
	public void testUnknownAccountDiscardsAuthentication() throws Exception {
		service(UNKNOWN_ACCOUNT_SERVLET);

		assertEquals("Rejected authentication not discarded exactly once.", 1, TestingServlet._discards.get());
		_failedLogins.assertOne(FailedLoginMetric.EXTERNAL);
	}

	/**
	 * A denied login discards the authentication and keeps the session with the reason of the
	 * denial.
	 */
	public void testLoginDeniedDiscardsAuthentication() throws Exception {
		assertDeniedMessage(DENIED_WITH_REASON_SERVLET, DeniedWithReasonServlet.REASON);

		assertEquals("Rejected authentication not discarded exactly once.", 1, TestingServlet._discards.get());
		_failedLogins.assertOne(FailedLoginMetric.EXTERNAL);
	}

	/**
	 * A failed login discards the authentication and keeps the session with the reason of the
	 * failure.
	 */
	public void testLoginFailedDiscardsAuthentication() throws Exception {
		assertRejectionDiscardsAuthentication(user -> new LoginFailedException("Login failed in this test."));
	}

	/**
	 * A login rejected in maintenance mode discards the authentication and keeps the session with
	 * the reason of the rejection.
	 */
	public void testMaintenanceModeDiscardsAuthentication() throws Exception {
		assertRejectionDiscardsAuthentication(user -> new InMaintenanceModeException(user));
	}

	/**
	 * A login failing with an unexpected error discards the authentication and keeps the session
	 * with the reason of the failure.
	 */
	public void testUnexpectedErrorDiscardsAuthentication() throws Exception {
		assertRejectionDiscardsAuthentication(user -> new IllegalStateException("Unexpected failure in this test."));
	}

	private void assertRejectionDiscardsAuthentication(Function<Person, Throwable> failure)
			throws Exception {
		Person user = createPerson("externalRejectedUser");
		try {
			FailingLoginServlet._user = user;
			FailingLoginServlet._failure = failure.apply(user);
			FailingLoginServlet._failBeforeLogin = true;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			doPost(invocation);

			assertContains(LoginRetryServlet.MARKER, invocation.getServletResponse().getText());
			assertEquals("Rejected authentication not discarded exactly once.", 1, TestingServlet._discards.get());
			_failedLogins.assertOne(FailedLoginMetric.EXTERNAL);
			HttpSession session = invocation.getRequest().getSession(false);
			assertNotNull("Session carrying the reason of the rejection must be kept.", session);
			assertNotNull("Reason of the rejection must stay in the session.", ExternalLoginFailure.take(session));
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	/**
	 * A rejected confirmation of the identity in a running session is no failed login.
	 */
	public void testRejectedVerificationIsNoFailedLogin() throws Exception {
		service(DENIED_SERVLET + "?" + ExternalAuthenticationServlet.VERIFICATION_PARAM + "=abc-123");

		assertEquals(1, TestingServlet._discards.get());
		_failedLogins.assertNone();
	}

	/**
	 * A login with the dialog of the browser is a login with a password: a wrong password and an
	 * unknown user are failed logins, a request that is only asked for the password is not.
	 */
	public void testBasicAuthentication() throws Exception {
		String root = PersonManager.getManager().getRoot().getName();

		assertEquals(HttpServletResponse.SC_UNAUTHORIZED, basicAuthentication(null).getResponseCode());
		_failedLogins.assertNone();

		basicAuthentication(AuthorizationUtil.createBasicAuthAuthorizationHeader(root, "wrong-password"));
		_failedLogins.assertOne(FailedLoginMetric.PASSWORD);

		basicAuthentication(
			AuthorizationUtil.createBasicAuthAuthorizationHeader(UNKNOWN_ACCOUNT, "wrong-password"));
		_failedLogins.assertOne(FailedLoginMetric.PASSWORD);
	}

	private WebResponse basicAuthentication(String authorization) throws Exception {
		WebRequest request = new GetMethodWebRequest("http://ignore/" + BASIC_SERVLET);
		if (authorization != null) {
			request.setHeaderField(AuthorizationUtil.AUTHORIZATION_HEADER_NAME, authorization);
		}
		InvocationContext invocation = _client.newInvocation(request);
		doPost(invocation);
		return invocation.getServletResponse();
	}

	/**
	 * A login forwarded elsewhere is no rejection and keeps the authentication.
	 */
	public void testForwardKeepsAuthentication() throws Exception {
		Person user = createPerson("externalForwardedUser");
		try {
			FailingLoginServlet._user = user;
			FailingLoginServlet._failure =
				new ForwardRequiredException(ApplicationPages.getInstance().getLoginRetrySSOPage());
			FailingLoginServlet._failBeforeLogin = true;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			doPost(invocation);

			assertContains(LoginRetryServlet.MARKER, invocation.getServletResponse().getText());
			assertEquals("Forwarded login must not discard the authentication.", 0, TestingServlet._discards.get());
			_failedLogins.assertNone();
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	/**
	 * A successful login keeps the authentication.
	 */
	public void testSuccessfulLoginKeepsAuthentication() throws Exception {
		SessionService service = SessionService.getInstance();
		Person user = createPerson("externalSuccessfulUser");
		try {
			FailingLoginServlet._user = user;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			doPost(invocation);

			HttpSession session = invocation.getRequest().getSession(false);
			assertNotNull("Login must establish a session.", session);
			assertEquals("Login did not succeed.", user, service.getUser(session.getId()));
			assertEquals("Successful login must not discard the authentication.", 0,
				TestingServlet._discards.get());
			_failedLogins.assertNone();

			service.terminateSession(session.getId());
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	/**
	 * After the login, the user is sent to the start page the request names, with all parameters of
	 * the link, whether they belong to the target or to the request.
	 */
	public void testReturnToLink() throws Exception {
		assertReturn("/servlet/LayoutServlet?id=1&type=a+b", START_PAGE + encode("/servlet/LayoutServlet?id=1&type=a+b"));
		assertReturn("/servlet/LayoutServlet?id=1", START_PAGE + "/servlet/LayoutServlet&id=1");
		assertReturn("/servlet/LayoutServlet?id=1&type=x",
			START_PAGE + encode("/servlet/LayoutServlet?id=1") + "&type=x");
	}

	/**
	 * A start page outside of the application is ignored.
	 */
	public void testNoReturnToForeignPage() throws Exception {
		String entryPage = ApplicationPages.getInstance().getStartPage();
		assertReturn(entryPage, START_PAGE + encode("//host"));
		assertReturn(entryPage, START_PAGE + encode("/\\host"));
		assertReturn(entryPage, START_PAGE + encode("/\t/host"));
		assertReturn(entryPage, START_PAGE + encode("https://host/"));
		assertReturn(entryPage + "?id=1", START_PAGE + encode("//host") + "&id=1");
	}

	private static final String START_PAGE = AbstractTopLogicServlet.PARAM_START_PAGE + "=";

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private void assertReturn(String expectedLocation, String query) throws Exception {
		Person user = createPerson("externalReturningUser");
		try {
			FailingLoginServlet._user = user;
			InvocationContext invocation = _client.newInvocation(
				new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET + "?" + query));
			doPost(invocation);

			assertEquals(expectedLocation, invocation.getServletResponse().getHeaderField("Location"));

			SessionService.getInstance().terminateSession(invocation.getRequest().getSession(false).getId());
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
		}
	}

	private static void doPost(InvocationContext invocation) throws Exception {
		ExternalAuthenticationServlet servlet = (ExternalAuthenticationServlet) invocation.getServlet();
		ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class, () -> {
			servlet.doPost(invocation.getRequest(), invocation.getResponse());
			return null;
		});
	}

	/**
	 * A login naming a window of its session applies to that window only: the session and its other
	 * windows are kept, and the session ID changes.
	 */
	public void testLoginInWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("externalWindowGuest");
		Person user = createPerson("externalWindowUser");
		try {
			InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest(
				"http://ignore/lpServlet?" + ExternalAuthenticationServlet.WINDOW_PARAM + "=windowA"));
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String oldId = session.getId();
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);
			TLSubSessionContext otherWindow = newWindow(sessionContext, "windowB", guest);

			new TestingServlet().loginUser(user, request, invocation.getResponse());

			assertSame("Session must be kept.", session, request.getSession(false));
			assertSame("Session context must be kept.", sessionContext, service.getSession(session));
			assertNotEquals("Session ID not changed.", oldId, session.getId());
			assertEquals(user, service.getUser(session.getId()));
			assertEquals(user, window.getPerson());
			assertEquals("Other window must keep its user.", guest, otherWindow.getPerson());
			assertEquals(user, sessionContext.getOriginalUser());

			service.terminateSession(session.getId());
		} finally {
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * A login naming a window its session does not know applies to the whole session: the session
	 * is kept, and the session ID changes.
	 */
	public void testLoginInUnknownWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("externalSessionGuest");
		Person user = createPerson("externalSessionUser");
		try {
			InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest(
				"http://ignore/lpServlet?" + ExternalAuthenticationServlet.WINDOW_PARAM + "=noSuchWindow"));
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String oldId = session.getId();
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);

			ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class, () -> {
				new TestingServlet().loginUser(user, request, invocation.getResponse());
				return null;
			});

			assertSame("Session must be kept.", session, request.getSession(false));
			assertSame("Session context must be kept.", sessionContext, service.getSession(session));
			assertNotEquals("Session ID not changed.", oldId, session.getId());
			assertNull(service.getUser(oldId));
			assertEquals(user, service.getUser(session.getId()));
			assertEquals(user, sessionContext.getOriginalUser());
			assertEquals("The whole session is logged in.", user, window.getPerson());

			service.terminateSession(session.getId());
		} finally {
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * A login of the whole session does not take over windows built for the former user: they are
	 * dropped, so that the next request builds them for the user logged in. The HTTP session with
	 * the state of the external authentication is kept, as are windows of the same user and
	 * sub-sessions without such a window.
	 */
	public void testLoginDropsWindowsOfFormerUser() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("externalWindowsGuest");
		Person user = createPerson("externalWindowsUser");
		try {
			FailingLoginServlet._user = user;
			InvocationContext invocation =
				_client.newInvocation(new GetMethodWebRequest("http://ignore/" + FAILING_LOGIN_SERVLET));
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String oldId = session.getId();
			session.setAttribute("state", "external");
			TLSessionContext sessionContext = service.getSession(session);
			ContentHandlersRegistry windows = sessionContext.getHandlersRegistry();
			WindowRegistryAccess.registerWindow(windows, "guestWindow");
			newWindow(sessionContext, "guestWindow", guest);
			SubsessionHandler userWindow = WindowRegistryAccess.registerWindow(windows, "userWindow");
			TLSubSessionContext userSubSession = newWindow(sessionContext, "userWindow", user);
			TLSubSessionContext otherSubSession = newWindow(sessionContext, "other", guest);

			doPost(invocation);

			assertNull("Window of the former user taken over.", windows.getContentHandler("guestWindow"));
			assertNull("Sub-session of the former user taken over.", sessionContext.getSubSession("guestWindow"));
			assertSame(userWindow, windows.getContentHandler("userWindow"));
			assertSame(userSubSession, sessionContext.getSubSession("userWindow"));
			assertSame(otherSubSession, sessionContext.getSubSession("other"));
			assertEquals(user, otherSubSession.getPerson());

			assertSame("Session must be kept.", session, request.getSession(false));
			assertEquals("external", session.getAttribute("state"));
			assertNotEquals("Session ID not changed.", oldId, session.getId());
			assertEquals(user, service.getLoggedInUser(session));

			service.terminateSession(session.getId());
		} finally {
			FailingLoginServlet.reset();
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * The browser tab of a window that does not exist in the session is loaded again with its next
	 * command, instead of ignoring the user.
	 */
	public void testCommandOfDroppedWindowReloads() throws Exception {
		SessionService service = SessionService.getInstance();
		Person user = createPerson("externalReloadUser");
		try {
			String command = "<env:Envelope xmlns:env='http://www.w3.org/2003/05/soap-envelope'><env:Header>"
				+ "<sequence xmlns='http://top-logic.com/base/services/cs' env:role='http://top-logic.com/sequence' tx='7'/>"
				+ "<source xmlns='http://top-logic.com/base/services/cs' window='dropped'>masterFrame</source>"
				+ "</env:Header><env:Body><execute xmlns='http://top-logic.com/base/services/ajax'>"
				+ "<component xmlns='http://top-logic.com/base/services/cs' env:role='http://top-logic.com/component'"
				+ " source='masterFrame' target='masterFrame'/><command>any</command><arguments></arguments>"
				+ "</execute></env:Body></env:Envelope>";
			InvocationContext invocation = _client.newInvocation(new PostMethodWebRequest("http://ignore/" + AJAX_SERVLET,
				new ByteArrayInputStream(command.getBytes(StandardCharsets.UTF_8)), "text/xml"));
			HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
				() -> service.loginUser(invocation.getRequest(), invocation.getResponse(), user));

			inThreadWithoutContext(() -> {
				invocation.getServlet().service(invocation.getRequest(), invocation.getResponse());
				return null;
			});

			assertContains("location.reload()", invocation.getServletResponse().getText());

			service.terminateSession(session.getId());
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * A failure reported without an interaction (as by the filters of an external authentication) is
	 * remembered for an anonymous visitor, but not for a user logged in meanwhile.
	 */
	public void testReportFailureWithoutInteraction() throws Exception {
		Person user = createPerson("externalMeanwhileUser");
		try {
			assertEquals(I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED,
				reportFailure(PersonManager.getManager().getAnonymous()));
			assertNull("Message must not remain for a later login.", reportFailure(user));
		} finally {
			deleteIfValid(user);
		}
	}

	private ResKey reportFailure(Person sessionUser) throws Exception {
		SessionService service = SessionService.getInstance();
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest("http://ignore/lpServlet"));
		HttpServletRequest request = invocation.getRequest();
		HttpSession session = ThreadContext.inSystemContext(TestExternalAuthenticationServlet.class,
			() -> service.loginUser(request, invocation.getResponse(), sessionUser));
		ResKey result = inThreadWithoutContext(() -> {
			ExternalLoginFailure.report(request);
			return ExternalLoginFailure.take(session);
		});
		service.terminateSession(session.getId());
		return result;
	}

	/**
	 * Runs the given job in a thread without an interaction, as the servlet container does.
	 */
	private static <T> T inThreadWithoutContext(Callable<T> job) throws Exception {
		FutureTask<T> task = new FutureTask<>(() -> {
			assertNull(ThreadContextManager.getInteraction());
			return job.call();
		});
		new Thread(task).start();
		return task.get(60, TimeUnit.SECONDS);
	}

	private static TLSubSessionContext newWindow(TLSessionContext session, String name, Person person) {
		TLSubSessionContext result =
			(TLSubSessionContext) ThreadContextManager.getManager().newSubSessionContext();
		result.setSessionContext(session);
		result = session.setIfAbsent(name, result);
		result.setPerson(person);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		result.updateSessionRevision(kb.getHistoryManager(),
			((UpdateChainView) kb.getUpdateChain()).current());
		return result;
	}

	private static Person createPerson(String name) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			Person result = Person.create(kb, name,
				PersonManager.getManager().getRoot().getAuthenticationDevice());
			tx.commit();
			return result;
		}
	}

	private static void deleteIfValid(Person person) {
		if (!person.tValid()) {
			return;
		}
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			person.tDelete();
			tx.commit();
		}
	}

	/**
	 * Lets the servlet registered under the given name answer a request to it.
	 */
	private WebResponse service(String servletName) throws Exception {
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest("http://ignore/" + servletName));
		ExternalAuthenticationServlet servlet = (ExternalAuthenticationServlet) invocation.getServlet();
		servlet.doPost(invocation.getRequest(), invocation.getResponse());
		return invocation.getServletResponse();
	}

	private HttpServletRequest request(String url) throws Exception {
		WebRequest webRequest = new GetMethodWebRequest(url);
		return _client.newInvocation(webRequest).getRequest();
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestExternalAuthenticationServlet.class),
			SessionService.Module.INSTANCE, Login.Module.INSTANCE, MaintenanceWindowManager.Module.INSTANCE,
			RequestLockFactory.Module.INSTANCE, CommandHandlerFactory.Module.INSTANCE,
			CachePolicy.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
