/*
 * SPDX-FileCopyrightText: 2002 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.base.accesscontrol;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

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
import com.meterware.httpunit.WebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.LoginCredentials;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.accesscontrol.SessionService.UserEventListener;
import com.top_logic.base.accesscontrol.SessionService.UserEventListenerConfig;
import com.top_logic.base.bus.UserEvent;
import com.top_logic.base.context.DefaultSessionContext;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.base.services.simpleajax.PingServlet;
import com.top_logic.knowledge.monitor.UserSession;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.UpdateChainView;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.Country;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;


/**
 * Test class for {@link com.top_logic.base.accesscontrol.SessionService}
 *
 * @author     <a href="mailto:mvo@top-logic.com">Michael Vogt</a>
 */
public class TestSessionService extends BasicTestCase {

	private static final Country SWITZERLAND = new Country("CH");

	private static final long REQUEST_TIMEOUT_MILLIS = 10000;

	private static final String ACCEPT_LANGUAGE = "Accept-Language";

	private UserSessionCleanup _userSessions;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());
	}

	@Override
	protected void tearDown() throws Exception {
		// The logins of this test are recorded as user sessions, which must not be seen by later
		// tests that share the knowledge base.
		_userSessions.deleteCreated();
		super.tearDown();
	}

    public TestSessionService (String aName) {
        super (aName);
    }

    public void testAddRemoveSession () throws Exception {
        
        ServletRunner		sr = new ServletRunner();
		sr.registerServlet("lpServlet", PingServlet.class.getName());

        ServletUnitClient   sc = sr.newClient();

        WebRequest  myRequest  = new PostMethodWebRequest( "http://ignore/lpServlet" );

        InvocationContext   ic = sc.newInvocation(myRequest);

		HttpServletRequest servletRequest = ic.getRequest();

		ThreadContext.withoutSecurityChecks(() -> {
			HttpServletResponse response = ic.getResponse();
			SessionService myService;
			LoginCredentials login =
				LoginCredentials.fromUserAndPassword(PersonManager.getManager().getRoot(),
					SecureRandomService.getInstance().getRandomString().toCharArray());
			try {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					login.getPerson().getAuthenticationDevice().setPassword(login.getPerson(), login.getPassword());
					tx.commit();
				}

				boolean checkLoginCredentials = Login.getInstance().checkLoginCredentials(login, servletRequest, response);
				assertTrue(checkLoginCredentials);
				myService = SessionService.getInstance();
				myService.loginUser(servletRequest, response, login.getPerson());
			} finally {
				login.clearPassword();
			}
            
    		
    		assertTrue(myService.validateSession(servletRequest));
    		
			final Collection<String> sessionIDsAfterLogin = myService.getSessionIDs();
			assertTrue("expected there is a current session",
				sessionIDsAfterLogin.contains(servletRequest.getSession(false).getId()));
			assertEquals("expected there is exactly one session", 1, sessionIDsAfterLogin.size());
			
			myService.invalidateSession(myService.getSession(servletRequest));
    		
			final Collection<String> sessionIDsAfterLogout = myService.getSessionIDs();
			assertTrue("expected there is a no session when session was invalided", sessionIDsAfterLogout.isEmpty());
			return null;
		});
    }

	/**
	 * Tests that the session cookie of an application at the root of the server (empty context
	 * path) is sent to all its paths, not only to the folder of the page the user logged in from.
	 */
	public void testSessionCookieAtServerRoot() throws Exception {
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", PingServlet.class.getName());
		InvocationContext invocation =
			runner.newClient().newInvocation(new PostMethodWebRequest("http://ignore/lpServlet"));
		assertEquals("", invocation.getRequest().getContextPath());

		SessionService service = SessionService.getInstance();
		HttpSession session = ThreadContext.inSystemContext(TestSessionService.class, () -> service
			.loginUser(invocation.getRequest(), invocation.getResponse(), PersonManager.getManager().getRoot()));
		try {
			String cookie = invocation.getResponse().getHeader("Set-Cookie");
			assertTrue("Session cookie without root path: " + cookie, cookie.contains("; Path=/;"));
		} finally {
			service.terminateSession(session.getId());
		}
	}

	/**
	 * Tests that {@link SessionService#terminateSession(String)} ends the {@link HttpSession}.
	 */
	public void testTerminateSession() throws Exception {
		SessionService service = SessionService.getInstance();
		HttpSession session = login(PersonManager.getManager().getRoot());
		String sessionId = session.getId();
		assertTrue(service.getSessionIDs().contains(sessionId));

		service.terminateSession(sessionId);

		assertFalse(service.getSessionIDs().contains(sessionId));
		assertInvalidated(session);

		// Terminating an unknown session has no effect.
		service.terminateSession(sessionId);
	}

	/**
	 * Tests that {@link SessionService#terminateSessions(Person)} ends only the sessions of the
	 * given user.
	 */
	public void testTerminateSessionsOfUser() throws Exception {
		SessionService service = SessionService.getInstance();
		Person user = createPerson("sessionUser1");
		Person other = createPerson("sessionUser2");
		try {
			HttpSession userSession1 = login(user);
			HttpSession userSession2 = login(user);
			HttpSession otherSession = login(other);
			String otherSessionId = otherSession.getId();

			service.terminateSessions(user);

			assertInvalidated(userSession1);
			assertInvalidated(userSession2);
			assertTrue(service.getSessionIDs().contains(otherSessionId));

			service.terminateSession(otherSessionId);
		} finally {
			deleteIfValid(user);
			deleteIfValid(other);
		}
	}

	/**
	 * Tests that deleting a {@link Person} terminates its sessions and records the logout, while
	 * the sessions of other users are kept.
	 */
	public void testDeletingPersonTerminatesItsSessions() throws Exception {
		SessionService service = SessionService.getInstance();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		String deletedName = "deletedSessionUser";
		Person deleted = createPerson(deletedName);
		Person other = createPerson("remainingSessionUser");
		try {
			HttpSession deletedSession = login(deleted);
			String deletedSessionId = deletedSession.getId();
			HttpSession otherSession = login(other);
			String otherSessionId = otherSession.getId();
			assertNotNull("Login not recorded.", UserSession.findUserSession(kb, deletedName, deletedSessionId));

			try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				deleted.tDelete();
				tx.commit();
			}

			// The session is terminated in the background. It is invalidated after the logout has
			// been announced (and recorded).
			long timeout = System.currentTimeMillis() + 10000;
			while (isValid(deletedSession)) {
				assertTrue("Session of deleted user not terminated.", System.currentTimeMillis() < timeout);
				Thread.sleep(20);
			}

			assertFalse(service.getSessionIDs().contains(deletedSessionId));
			// Make the logout recorded in the background visible to this thread.
			kb.getHistoryManager().updateSessionRevision();
			assertNull("Logout not recorded.", UserSession.findUserSession(kb, deletedName, deletedSessionId));
			assertTrue("Session of other user must be kept.", service.getSessionIDs().contains(otherSessionId));

			service.terminateSession(otherSessionId);
		} finally {
			deleteIfValid(deleted);
			deleteIfValid(other);
		}
	}

	/**
	 * Tests that {@link SessionService#loginUserInWindow(HttpServletRequest, HttpServletResponse, Person)}
	 * logs in only the current window, keeps the session, changes the session ID, and ends the login
	 * record of the previous user under the former ID.
	 */
	public void testLoginUserInWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		String userName = "windowLoginUser";
		String guestName = "windowLoginGuest";
		Person guest = createPerson(guestName);
		Person user = createPerson(userName);
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String oldId = session.getId();
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);
			TLSubSessionContext otherWindow = newWindow(sessionContext, "windowB", guest);
			assertNotNull("Guest login not recorded.", UserSession.findUserSession(kb, guestName, oldId));

			HttpSession result = ThreadContextManager.inContext(window,
				() -> service.loginUserInWindow(request, invocation.getResponse(), user));

			assertSame("Session must be kept.", session, result);
			assertSame("Session must be kept.", session, request.getSession(false));
			assertSame("Session context must be kept.", sessionContext, service.getSession(session));
			String newId = session.getId();
			assertNotEquals("Session ID not changed.", oldId, newId);
			assertFalse("Former session ID still registered.", service.getSessionIDs().contains(oldId));
			assertNull(service.getUser(oldId));
			assertTrue("Changed session ID not registered.", service.getSessionIDs().contains(newId));
			assertEquals(user, service.getUser(newId));
			assertTrue(service.validateSession(request));

			assertEquals(user, window.getPerson());
			assertEquals(Resources.findBestLocale(user), window.getCurrentLocale());
			assertEquals("Other window must keep its user.", guest, otherWindow.getPerson());
			assertEquals(user, sessionContext.getOriginalUser());
			assertSame(window, sessionContext.getSubSession("windowA"));
			assertSame(otherWindow, sessionContext.getSubSession("windowB"));

			kb.getHistoryManager().updateSessionRevision();
			assertNull("Guest login record under the former ID not ended.",
				UserSession.findUserSession(kb, guestName, oldId));
			assertNotNull("Login not recorded.", UserSession.findUserSession(kb, userName, newId));

			service.terminateSession(newId);
			assertInvalidated(session);
		} finally {
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * Tests that the window receiving the user in
	 * {@link SessionService#loginUserInWindow(HttpServletRequest, HttpServletResponse, Person)}
	 * sees an account committed after the window has fixed its revision, as an account created by
	 * the login itself.
	 */
	public void testLoginUserInWindowSeesAccountCreatedAfterWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("revisionWindowGuest");
		Person user = null;
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);

			user = createPerson("revisionWindowUser");
			Person created = user;
			assertFalse("Precondition: The window does not see the account committed after it.",
				inRequest(window, created::tValid));

			inRequest(window, () -> service.loginUserInWindow(request, invocation.getResponse(), created));

			assertLoggedIn(window, created);
			service.terminateSession(session.getId());
		} finally {
			if (user != null) {
				deleteIfValid(user);
			}
			deleteIfValid(guest);
		}
	}

	/**
	 * Tests that all sub-sessions receiving the user in
	 * {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)} see an
	 * account committed after they have fixed their revision, as an account created by the login
	 * itself.
	 */
	public void testLoginUserSeesAccountCreatedAfterWindows() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("revisionSessionGuest");
		Person user = null;
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);
			TLSubSessionContext otherWindow = newWindow(sessionContext, "windowB", guest);

			user = createPerson("revisionSessionUser");
			Person created = user;
			assertFalse("Precondition: The window does not see the account committed after it.",
				inRequest(window, created::tValid));
			assertFalse("Precondition: The window does not see the account committed after it.",
				inRequest(otherWindow, created::tValid));

			ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), created));

			assertLoggedIn(window, created);
			assertLoggedIn(otherWindow, created);
			service.terminateSession(session.getId());
		} finally {
			if (user != null) {
				deleteIfValid(user);
			}
			deleteIfValid(guest);
		}
	}

	/**
	 * Tests that the window login of a locked account committed after the window has fixed its
	 * revision is refused as locked, and that the window continues with its former user.
	 */
	public void testLoginUserInWindowRefusesLockedAccountCreatedAfterWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("lockedWindowGuest");
		Person user = null;
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String sessionId = session.getId();
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);

			user = createPerson("lockedWindowUser");
			Person locked = user;
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				locked.setLocked(true);
				tx.commit();
			}

			try {
				inRequest(window, () -> service.loginUserInWindow(request, invocation.getResponse(), locked));
				fail("Login of a locked account must be refused.");
			} catch (AssertionError ex) {
				assertTrue("Expected the refusal of the locked account: " + ex.getCause(),
					ex.getCause() instanceof Login.AccountLockedException);
			}

			assertEquals("Session ID must be kept.", sessionId, session.getId());
			assertEquals(guest, service.getUser(sessionId));
			assertEquals(guest, sessionContext.getOriginalUser());
			assertEquals(guest, window.getPerson());
			assertLoggedIn(window, guest);
			service.terminateSession(sessionId);
		} finally {
			if (user != null) {
				deleteIfValid(user);
			}
			deleteIfValid(guest);
		}
	}

	/**
	 * Tests that the login of an account that existed before the window fixed its revision works
	 * in the window as well.
	 */
	public void testLoginUserInWindowWithAccountOlderThanWindow() throws Exception {
		SessionService service = SessionService.getInstance();
		Person guest = createPerson("olderWindowGuest");
		Person user = createPerson("olderWindowUser");
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);
			assertTrue("Precondition: The window sees the account.",
				inRequest(window, user::tValid));

			inRequest(window, () -> service.loginUserInWindow(request, invocation.getResponse(), user));

			assertLoggedIn(window, user);
			service.terminateSession(session.getId());
		} finally {
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * Asserts that a request in the given window is served for the given user, reading the account
	 * of the user.
	 */
	private static void assertLoggedIn(TLSubSessionContext window, Person user) throws Exception {
		inRequest(window, () -> {
			assertFalse("The window must not be anonymous.", TLContext.isAnonymous());
			assertEquals(user, TLContext.getContext().getPerson());
			assertTrue("The account must be alive in the window.", user.tValid());
			assertNotNull(user.getName());
			return null;
		});
	}

	/**
	 * Runs the given action like a request of the given window: in an interaction of its own, which
	 * reads at the revision of the window.
	 */
	private static <T> T inRequest(TLSubSessionContext window, Supplier<T> action) throws Exception {
		AtomicReference<T> result = new AtomicReference<>();
		AtomicReference<Throwable> problem = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try {
				result.set(ThreadContextManager.inContext(window, action::get));
			} catch (Throwable ex) {
				problem.set(ex);
			}
		});
		thread.start();
		thread.join(REQUEST_TIMEOUT_MILLIS);
		assertFalse("The request did not complete in time.", thread.isAlive());
		if (problem.get() != null) {
			throw new AssertionError("The request failed.", problem.get());
		}
		return result.get();
	}

	/**
	 * Tests that {@link SessionService#loginUserInWindow(HttpServletRequest, HttpServletResponse, Person)}
	 * creates a session, if the request has none.
	 */
	public void testLoginUserInWindowWithoutSession() throws Exception {
		SessionService service = SessionService.getInstance();
		InvocationContext invocation = newInvocation();
		HttpServletRequest request = invocation.getRequest();
		Person root = PersonManager.getManager().getRoot();

		HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
			() -> service.loginUserInWindow(request, invocation.getResponse(), root));

		String sessionId = session.getId();
		assertEquals(root, service.getUser(sessionId));
		assertEquals(root, service.getSession(session).getOriginalUser());

		service.terminateSession(sessionId);
	}

	/**
	 * Tests that {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}
	 * for a registered session keeps the session, logs in all its windows, changes the session ID,
	 * and announces the logout of the previous user under the former ID while the session is still
	 * registered under it.
	 */
	public void testLoginUserInRegisteredSession() throws Exception {
		SessionService service = newRecordingService();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		String userName = "sessionLoginUser";
		String guestName = "sessionLoginGuest";
		Person guest = createPerson(guestName);
		Person user = createPerson(userName);
		try {
			InvocationContext invocation = newInvocation();
			HttpServletRequest request = invocation.getRequest();
			HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
				() -> service.loginUser(request, invocation.getResponse(), guest));
			String oldId = session.getId();
			TLSessionContext sessionContext = service.getSession(session);
			TLSubSessionContext window = newWindow(sessionContext, "windowA", guest);
			TLSubSessionContext otherWindow = newWindow(sessionContext, "windowB", guest);
			assertNotNull("Guest login not recorded.", UserSession.findUserSession(kb, guestName, oldId));
			RecordingListener.EVENTS.clear();

			HttpSession result = ThreadContext.inSystemContext(TestSessionService.class, () -> {
				HttpSession loggedIn = service.loginUser(request, invocation.getResponse(), user);
				InteractionContext interaction = ThreadContextManager.getInteraction();
				assertSame("Session context not installed in the interaction.", sessionContext,
					interaction.getSessionContext());
				TLSubSessionContext current = (TLSubSessionContext) interaction.getSubSessionContext();
				assertSame(sessionContext, current.getSessionContext());
				assertEquals(user, current.getPerson());
				assertEquals(Resources.findBestLocale(user), current.getCurrentLocale());
				return loggedIn;
			});

			assertSame("Session must be kept.", session, result);
			assertSame("Session must be kept.", session, request.getSession(false));
			assertSame("Session context must be kept.", sessionContext, service.getSession(session));
			String newId = session.getId();
			assertNotEquals("Session ID not changed.", oldId, newId);
			assertFalse("Former session ID still registered.", service.getSessionIDs().contains(oldId));
			assertNull(service.getUser(oldId));
			assertEquals(user, service.getUser(newId));
			assertTrue(service.validateSession(request));

			assertEquals(user, sessionContext.getOriginalUser());
			assertEquals(user, window.getPerson());
			assertEquals(Resources.findBestLocale(user), window.getCurrentLocale());
			assertEquals(user, otherWindow.getPerson());
			assertSame(window, sessionContext.getSubSession("windowA"));
			assertSame(otherWindow, sessionContext.getSubSession("windowB"));

			List<RecordedEvent> events = RecordingListener.EVENTS;
			assertEquals(2, events.size());
			RecordedEvent logout = events.get(0);
			assertEquals(UserEvent.EventType.LOGGED_OUT, logout.event().type());
			assertEquals(guest, logout.event().passiveUser());
			assertEquals(oldId, logout.event().sessionID());
			assertEquals("Logout must be announced while the session is still registered.", guest,
				logout.registeredUser());
			RecordedEvent login = events.get(1);
			assertEquals(UserEvent.EventType.LOGGED_IN, login.event().type());
			assertEquals(user, login.event().passiveUser());
			assertEquals(newId, login.event().sessionID());
			assertEquals(user, login.registeredUser());

			kb.getHistoryManager().updateSessionRevision();
			assertNull("Guest login record under the former ID not ended.",
				UserSession.findUserSession(kb, guestName, oldId));
			assertNotNull("Login not recorded.", UserSession.findUserSession(kb, userName, newId));

			service.terminateSession(newId);
			assertInvalidated(session);
		} finally {
			deleteIfValid(user);
			deleteIfValid(guest);
		}
	}

	/**
	 * Tests that {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}
	 * changes the ID of a session that is not registered.
	 */
	public void testLoginUserInUnregisteredSession() throws Exception {
		SessionService service = SessionService.getInstance();
		InvocationContext invocation = newInvocation();
		HttpServletRequest request = invocation.getRequest();
		HttpSession session = request.getSession(true);
		String oldId = session.getId();
		Person root = PersonManager.getManager().getRoot();

		HttpSession result = ThreadContext.inSystemContext(TestSessionService.class,
			() -> service.loginUser(request, invocation.getResponse(), root));

		assertSame("Session must be kept.", session, result);
		String newId = result.getId();
		assertNotEquals("Session ID not changed.", oldId, newId);
		assertNull(service.getUser(oldId));
		assertEquals(root, service.getUser(newId));
		assertEquals(root, service.getSession(result).getOriginalUser());

		service.terminateSession(newId);
	}

	/**
	 * Tests that {@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}
	 * creates a session, if the request has none.
	 */
	public void testLoginUserWithoutSession() throws Exception {
		SessionService service = SessionService.getInstance();
		InvocationContext invocation = newInvocation();
		HttpServletRequest request = invocation.getRequest();
		assertNull(request.getSession(false));
		Person root = PersonManager.getManager().getRoot();

		HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
			() -> service.loginUser(request, invocation.getResponse(), root));

		assertSame(session, request.getSession(false));
		String sessionId = session.getId();
		assertEquals(root, service.getUser(sessionId));
		assertEquals(root, service.getSession(session).getOriginalUser());

		service.terminateSession(sessionId);
	}

	/**
	 * Tests that a session of the anonymous user follows the German "Accept-Language" of the
	 * request that set it up, although the anonymous account has a stored language.
	 */
	public void testAnonymousSessionUsesGermanRequestLanguage() throws Exception {
		assertSupported(Locale.GERMAN);
		SessionLocales locales = loginWithLanguage(anonymous(), "de-DE,de;q=0.9");
		assertLanguage(Locale.GERMAN, locales);
	}

	/**
	 * Tests that a session of the anonymous user follows the English "Accept-Language" of the
	 * request that set it up.
	 */
	public void testAnonymousSessionUsesEnglishRequestLanguage() throws Exception {
		assertSupported(Locale.ENGLISH);
		SessionLocales locales = loginWithLanguage(anonymous(), "en");
		assertLanguage(Locale.ENGLISH, locales);
	}

	/**
	 * Tests that a session of the anonymous user uses the default language of the application, if
	 * the request asks for an unsupported language.
	 */
	public void testAnonymousSessionWithUnsupportedRequestLanguage() throws Exception {
		Locale japanese = Locale.JAPANESE;
		assertFalse(ResourcesModule.getInstance().getSupportedLocales().contains(japanese));
		SessionLocales locales = loginWithLanguage(anonymous(), japanese.getLanguage());
		assertDefault(locales);
	}

	/**
	 * Tests that a session of the anonymous user uses the default language of the application, if
	 * the "Accept-Language" header is malformed.
	 */
	public void testAnonymousMalformedLanguage() throws Exception {
		for (String malformed : new String[] { "-", "de_DE", "de;q=x" }) {
			assertDefault(loginWithLanguage(anonymous(), malformed));
		}
	}

	/**
	 * Tests that a session of the anonymous user uses the default language of the application, if
	 * the request has no "Accept-Language" header.
	 */
	public void testAnonymousSessionWithoutRequestLanguage() throws Exception {
		SessionLocales locales = loginWithLanguage(anonymous(), null);
		assertDefault(locales);
	}

	/**
	 * Tests that an account with an own language keeps it, whatever language the request asks for.
	 */
	public void testAccountLanguageBeatsRequestLanguage() throws Exception {
		assertSupported(Locale.GERMAN);
		Person user = createPerson("sessionLanguageEnglish");
		try {
			setLanguage(user, Locale.ENGLISH);
			SessionLocales locales = loginWithLanguage(user, "de");
			assertLanguage(Locale.ENGLISH, locales);
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * Tests that an account without an own language, but with a country, uses the language of the
	 * request that set up the session.
	 */
	public void testAccountWithoutLanguageUsesRequestLanguage() throws Exception {
		assertSupported(Locale.GERMAN);
		Person user = createPerson("sessionLanguageNone");
		try {
			setLanguage(user, null);
			assertNotNull("The account keeps its country.", user.getCountry());
			SessionLocales locales = loginWithLanguage(user, "de");
			assertLanguage(Locale.GERMAN, locales);
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * Tests that the country of an account applies together with the language of the request, if the
	 * account has no own language.
	 */
	public void testCountryOfAccountWithoutLanguage() throws Exception {
		assertSupported(Locale.GERMAN);
		assertSupported(Locale.ENGLISH);
		Person user = createPerson("sessionCountryOnly");
		try {
			setLanguageAndCountry(user, null, SWITZERLAND);
			assertLocale("de", "CH", loginWithLanguage(user, "de"));
			assertLocale("en", "CH", loginWithLanguage(user, "en"));
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * Tests that the country of an account applies together with its own language, whatever the
	 * request asks for.
	 */
	public void testCountryOfAccountWithLanguage() throws Exception {
		assertSupported(Locale.GERMAN);
		Person user = createPerson("sessionCountryAndLanguage");
		try {
			setLanguageAndCountry(user, Locale.ENGLISH, SWITZERLAND);
			assertLocale("en", "CH", loginWithLanguage(user, "de"));
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * Tests that an account with neither a language nor a country uses the locale of the request.
	 */
	public void testAccountWithoutLanguageAndCountry() throws Exception {
		assertSupported(Locale.GERMAN);
		Person user = createPerson("sessionNoSettings");
		try {
			setLanguageAndCountry(user, null, null);
			assertLocale("de", "", loginWithLanguage(user, "de"));
		} finally {
			deleteIfValid(user);
		}
	}

	/**
	 * Tests that the country stored on the anonymous account does not apply to its visitors.
	 */
	public void testCountryOfAnonymousAccount() throws Exception {
		assertSupported(Locale.GERMAN);
		Person anonymous = anonymous();
		Locale language = anonymous.getLanguage();
		Country country = anonymous.getCountry();
		try {
			setLanguageAndCountry(anonymous, null, SWITZERLAND);
			assertLocale("de", "", loginWithLanguage(anonymous, "de"));
		} finally {
			setLanguageAndCountry(anonymous, language, country);
		}
	}

	/**
	 * Tests that a session without a request and {@link Resources#findBestLocale(Person)} find the
	 * same locale for an account, which always has a language.
	 */
	public void testLocaleWithoutRequest() throws Exception {
		Locale defaultLocale = Resources.getDefaultLocale();
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		Person user = createPerson("sessionWithoutRequest");
		try {
			setLanguageAndCountry(user, null, SWITZERLAND);
			assertEquals(new Locale(defaultLocale.getLanguage(), "CH"), Resources.findBestLocale(user));
			assertEquals(Resources.findBestLocale(user), session.getLocale(user));

			setLanguageAndCountry(user, Locale.ENGLISH, SWITZERLAND);
			assertEquals(new Locale("en", "CH"), Resources.findBestLocale(user));
			assertEquals(Resources.findBestLocale(user), session.getLocale(user));

			setLanguageAndCountry(user, null, null);
			assertEquals(defaultLocale, Resources.findBestLocale(user));
			assertEquals(defaultLocale, session.getLocale(user));
		} finally {
			deleteIfValid(user);
		}
	}

	private static void assertLocale(String language, String country, SessionLocales locales) {
		Locale expected = new Locale(language, country);
		assertEquals("Installed with the login.", expected, locales.installed());
		assertEquals("In a window created later.", expected, locales.window());
	}

	private static void setLanguageAndCountry(Person person, Locale language, Country country) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			person.setLanguage(language);
			person.setCountry(country);
			tx.commit();
		}
	}

	/**
	 * The languages of a session: the one installed with the login, and the one of a window
	 * created in the session afterwards.
	 */
	private record SessionLocales(Locale installed, Locale window) {
		// Pure value.
	}

	/**
	 * Logs the given user in with a request asking for the given "Accept-Language" and records the
	 * languages of the session.
	 */
	private static SessionLocales loginWithLanguage(Person user, String acceptLanguage) throws Exception {
		SessionService service = SessionService.getInstance();
		InvocationContext invocation = newInvocation(acceptLanguage);
		HttpServletRequest request = invocation.getRequest();
		AtomicReference<Locale> installed = new AtomicReference<>();
		HttpSession session = ThreadContext.inSystemContext(TestSessionService.class, () -> {
			HttpSession result = service.loginUser(request, invocation.getResponse(), user);
			installed.set(TLContext.getContext().getCurrentLocale());
			return result;
		});
		try {
			TLSubSessionContext window = newWindow(service.getSession(session), "languageWindow", user);
			return new SessionLocales(installed.get(), window.getCurrentLocale());
		} finally {
			service.terminateSession(session.getId());
		}
	}

	private static void assertLanguage(Locale expected, SessionLocales locales) {
		assertNotNull("No language installed with the login.", locales.installed());
		assertNotNull("No language in the window.", locales.window());
		assertEquals("Language installed with the login.", expected.getLanguage(),
			locales.installed().getLanguage());
		assertEquals("Language of a window created later.", expected.getLanguage(),
			locales.window().getLanguage());
	}

	private static void assertDefault(SessionLocales locales) {
		Locale defaultLocale = ResourcesModule.getInstance().getDefaultLocale();
		assertEquals("Language installed with the login.", defaultLocale, locales.installed());
		assertEquals("Language of a window created later.", defaultLocale, locales.window());
	}

	private static void assertSupported(Locale locale) {
		assertTrue("Locale not supported by the test configuration: " + locale,
			ResourcesModule.getInstance().getSupportedLocales().contains(locale));
	}

	private static Person anonymous() {
		Person result = PersonManager.getManager().getAnonymous();
		assertNotNull("No anonymous account.", result);
		assertNotNull("The anonymous account is expected to have a stored language.", result.getLanguage());
		return result;
	}

	private static void setLanguage(Person person, Locale language) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			person.setLanguage(language);
			tx.commit();
		}
	}

	/**
	 * Tests that a {@link UserEventListener} failing on the login, with an exception or an
	 * {@link Error}, neither aborts the login nor keeps the following listeners from being notified
	 * (Ticket #30110).
	 */
	public void testFailingListenerDoesNotAbortLogin() throws Exception {
		SessionService service = newRecordingService(FailingListener.class, ErrorListener.class);
		InvocationContext invocation = newInvocation();
		HttpServletRequest request = invocation.getRequest();
		Person root = PersonManager.getManager().getRoot();

		HttpSession session = ThreadContext.inSystemContext(TestSessionService.class,
			() -> service.loginUser(request, invocation.getResponse(), root));

		String sessionId = session.getId();
		assertEquals(root, service.getUser(sessionId));
		assertTrue(service.validateSession(request));
		List<RecordedEvent> events = RecordingListener.EVENTS;
		assertEquals("Listener after the failing one not notified.", 1, events.size());
		assertEquals(UserEvent.EventType.LOGGED_IN, events.get(0).event().type());

		service.terminateSession(sessionId);
		assertInvalidated(session);
		assertEquals("Logout not announced despite the failing listener.", 2, events.size());
		assertEquals(UserEvent.EventType.LOGGED_OUT, events.get(1).event().type());
	}

	/**
	 * Creates a {@link SessionService} with the configuration of the application and a
	 * {@link RecordingListener}.
	 *
	 * @param precedingListeners
	 *        Types of further listeners to notify before the {@link RecordingListener}.
	 */
	@SafeVarargs
	private static SessionService newRecordingService(
			Class<? extends UserEventListener>... precedingListeners) throws Exception {
		SessionService.Config config = TypedConfiguration.copy(
			(SessionService.Config) ApplicationConfig.getInstance().getServiceConfiguration(SessionService.class));
		for (Class<? extends UserEventListener> listenerType : precedingListeners) {
			config.getListeners().add(listenerConfig(listenerType.getSimpleName(), listenerType));
		}
		config.getListeners().add(listenerConfig("recording", RecordingListener.class));
		SessionService result = new SessionService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		RecordingListener.EVENTS.clear();
		RecordingListener._service = result;
		return result;
	}

	private static UserEventListenerConfig listenerConfig(String name,
			Class<? extends UserEventListener> listenerType) throws Exception {
		UserEventListenerConfig listener = TypedConfiguration.newConfigItem(UserEventListenerConfig.class);
		listener.setName(name);
		listener.update(listener.descriptor().getProperty(UserEventListenerConfig.IMPL),
			TypedConfiguration.createConfigItemForImplementationClass(listenerType));
		return listener;
	}

	/**
	 * {@link UserEventListener} that fails like a listener whose commit is aborted.
	 */
	public static class FailingListener implements UserEventListener {

		@Override
		public void notifyUserEvent(UserEvent event) {
			throw new IllegalStateException("Commit aborted in this test.");
		}

	}

	/**
	 * {@link UserEventListener} that fails with an {@link Error}, like a listener reaching an
	 * unexpected state.
	 */
	public static class ErrorListener implements UserEventListener {

		@Override
		public void notifyUserEvent(UserEvent event) {
			throw new AssertionError("Unexpected state in this test.");
		}

	}

	/**
	 * A {@link UserEvent} together with the user the {@link SessionService} had registered for its
	 * session when the event was announced.
	 */
	private record RecordedEvent(UserEvent event, Person registeredUser) {
		// Pure value.
	}

	/**
	 * {@link UserEventListener} recording the events of the service created by
	 * {@link TestSessionService#newRecordingService(Class...)}.
	 */
	public static class RecordingListener implements UserEventListener {

		static final List<RecordedEvent> EVENTS = new CopyOnWriteArrayList<>();

		static volatile SessionService _service;

		@Override
		public void notifyUserEvent(UserEvent event) {
			EVENTS.add(new RecordedEvent(event, _service.getUser(event.sessionID())));
		}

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

	private static InvocationContext newInvocation() throws Exception {
		return newInvocation(null);
	}

	/**
	 * Creates a request with the given value of the "Accept-Language" header, or without that
	 * header, if the value is <code>null</code>.
	 */
	private static InvocationContext newInvocation(String acceptLanguage) throws Exception {
		ServletRunner runner = new ServletRunner();
		runner.registerServlet("lpServlet", PingServlet.class.getName());
		WebRequest request = new PostMethodWebRequest("http://ignore/lpServlet");
		if (acceptLanguage != null) {
			request.setHeaderField(ACCEPT_LANGUAGE, acceptLanguage);
		}
		return runner.newClient().newInvocation(request);
	}

	private static void assertInvalidated(HttpSession session) {
		assertFalse("Session was not invalidated.", isValid(session));
	}

	private static boolean isValid(HttpSession session) {
		try {
			session.getCreationTime();
			return true;
		} catch (IllegalStateException ex) {
			return false;
		}
	}

	private static HttpSession login(Person user) throws Exception {
		InvocationContext invocation = newInvocation();
		// Keep the session context of the test thread.
		return ThreadContext.inSystemContext(TestSessionService.class,
			() -> {
				return SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), user);
			});
	}

	private static Person createPerson(String name) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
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
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			person.tDelete();
			tx.commit();
		}
	}

    /**
     * the suite of tests to execute.
     */
    public static Test suite () {
        Test innerTest = new TestSuite (TestSessionService.class);
		innerTest =
			ServiceTestSetup.createSetup(innerTest, SessionService.Module.INSTANCE,
				Login.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(innerTest);
        
    }

}
