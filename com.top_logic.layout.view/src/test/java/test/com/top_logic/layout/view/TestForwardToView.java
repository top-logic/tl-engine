/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.monitor.UserSessionCleanup;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.httpunit.WebRequest;
import com.meterware.httpunit.WebResponse;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitHttpSession;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.layout.react.window.WindowName;
import com.top_logic.layout.servlet.CacheControlFilter;
import com.top_logic.layout.view.ViewServlet;
import com.top_logic.layout.view.login.PendingSessionAction;
import com.top_logic.util.CachePolicy;
import com.top_logic.util.Resources;
import com.top_logic.util.TopLogicServlet;

/**
 * Tests {@link ViewServlet#forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map)}:
 * another servlet answers its request with an anonymous entry point of the view application, in
 * that very response and with a status of its own.
 *
 * <p>
 * Also tests the language of such a page and of one requested from {@link ViewServlet} itself: the
 * one the browser asks for, or the one the URL names in {@link ContentHandlersRegistry#LANG_PARAMETER},
 * and the metadata of these pages.
 * </p>
 */
public class TestForwardToView extends BasicTestCase {

	/** The anonymous entry point the test servlets forward to, see the test configuration. */
	static final String VIEW = "test/forward-to-view.view.xml";

	/** The parameter the view takes up from its query. */
	static final String NR_PARAM = "nr";

	/** The status the test servlets answer with. */
	static final int STATUS = HttpServletResponse.SC_FORBIDDEN;

	private static final String HOST = "http://localhost";

	private static final String VIEW_SERVLET = "/view/*";

	private static final String PLAIN_SERVLET = "/plain-forward";

	private static final String TL_SERVLET = "/tl-forward";

	private static final String OTHER_SERVLET = "/other";

	/** The directive of the cache header that keeps the browser from storing a response. */
	private static final String NO_STORE = "no-store";

	/** A value of {@link #NR_PARAM} only the rendered view can contain. */
	private static final String NR_VALUE = "nr-4711-forwarded";

	/** Key of the title of {@link #VIEW}, in the test bundle <code>test.forwardToView.messages</code>. */
	private static final ResKey TITLE = ResKey.internalCreate("test.forwardToView.title");

	private static final String ACCEPT_LANGUAGE = "Accept-Language";

	/** Script of the bootstrap page, which a forwarded request must not be answered with. */
	private static final String BOOTSTRAP_MARKER = "window.location.replace";

	/**
	 * Start of the address the bootstrap page navigates to: the origin keeps a path starting with two
	 * slashes from naming another host.
	 */
	private static final String BOOTSTRAP_TARGET = BOOTSTRAP_MARKER + "(location.origin + location.pathname + ";

	/** The metadata naming the product, which every page carries. */
	private static final String GENERATOR_TAG = "<meta name=\"generator\" content=\"TopLogic OpenSource - AGPL\"";

	/**
	 * Forwards every request to {@link TestForwardToView#VIEW}, handing it the request's
	 * {@link TestForwardToView#NR_PARAM}.
	 */
	public static class PlainForwardServlet extends HttpServlet {

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response)
				throws ServletException, IOException {
			forward(request, response);
		}

	}

	/**
	 * {@link PlainForwardServlet} within the context a {@link TopLogicServlet} establishes.
	 */
	public static class TLForwardServlet extends TopLogicServlet {

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response)
				throws ServletException, IOException {
			forward(request, response);
		}

	}

	/**
	 * A {@link TopLogicServlet} answering its requests without a view.
	 */
	public static class OtherServlet extends TopLogicServlet {

		@Override
		protected void doGet(HttpServletRequest request, HttpServletResponse response)
				throws ServletException, IOException {
			response.setStatus(HttpServletResponse.SC_OK);
		}

	}

	static void forward(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		ViewServlet.forwardToView(request, response, VIEW, STATUS,
			Map.of(NR_PARAM, request.getParameter(NR_PARAM)));
	}

	private ServletUnitClient _client;

	private UserSessionCleanup _userSessions;

	private final List<Person> _created = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_userSessions = UserSessionCleanup.snapshot(PersistencyLayer.getKnowledgeBase());

		ServletRunner runner = new ServletRunner();
		runner.registerServlet(VIEW_SERVLET, ViewServlet.class.getName());
		runner.registerServlet(PLAIN_SERVLET, PlainForwardServlet.class.getName());
		runner.registerServlet(TL_SERVLET, TLForwardServlet.class.getName());
		runner.registerServlet(OTHER_SERVLET, OtherServlet.class.getName());
		_client = runner.newClient();
		// The pages are answered with an error status, and their content is what the test reads.
		_client.setExceptionsThrownOnErrorStatus(false);
	}

	@Override
	protected void tearDown() throws Exception {
		HttpSession session = _client.getSession(false);
		if (session != null) {
			SessionService.getInstance().terminateSession(session.getId());
		}
		_client = null;
		ThreadContext.inSystemContext(TestForwardToView.class, () -> {
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				for (Person person : _created) {
					if (person.tValid()) {
						person.tDelete();
					}
				}
				tx.commit();
			}
		});
		_created.clear();
		// The logins of this test are recorded as user sessions, which must not be seen by later
		// tests that share the knowledge base.
		_userSessions.deleteCreated();
		super.tearDown();
	}

	/**
	 * A visitor without a session is logged in anonymously and gets the view right away, with the
	 * status of the forwarding servlet.
	 */
	public void testWithoutSession() throws Exception {
		WebResponse response = request(PLAIN_SERVLET);

		assertForwardedPage(response);
		HttpSession session = _client.getSession(false);
		assertNotNull("The visitor is given a session.", session);
		assertEquals(PersonManager.getManager().getAnonymous(),
			SessionService.getInstance().getUser(session.getId()));
	}

	/**
	 * A visitor without a session asking for German gets the view with German labels.
	 */
	public void testWithoutSessionInGerman() throws Exception {
		assertLabelsIn(Locale.GERMAN, Locale.ENGLISH);
	}

	/**
	 * A visitor without a session asking for English gets the view with English labels, although
	 * German is the default language of the application.
	 */
	public void testWithoutSessionInEnglish() throws Exception {
		assertLabelsIn(Locale.ENGLISH, Locale.GERMAN);
	}

	private void assertLabelsIn(Locale requested, Locale other) throws Exception {
		String expected = Resources.getInstance(requested).getString(TITLE);
		String unexpected = Resources.getInstance(other).getString(TITLE);
		assertNotEquals("The title must differ between the languages.", expected, unexpected);

		WebResponse response = service(_client.newInvocation(localized(url(PLAIN_SERVLET), requested)));

		assertForwardedPage(response);
		String page = response.getText();
		assertTrue("The view is labeled in the requested language: " + page, page.contains(expected));
		assertFalse("The view is labeled in another language: " + page, page.contains(unexpected));
	}

	/**
	 * The language the URL names takes the place of the one the browser asks for.
	 */
	public void testLanguageParameter() throws Exception {
		assertLanguage(Locale.GERMAN, forwarded(Locale.ENGLISH, "de"));
	}

	/**
	 * The language the URL names applies also where it is not the default of the application.
	 */
	public void testLanguageParameterEnglish() throws Exception {
		assertLanguage(Locale.ENGLISH, forwarded(Locale.GERMAN, "en"));
	}

	/**
	 * A language with a country finds the supported language, as in the header of a browser.
	 */
	public void testLanguageParameterWithCountry() throws Exception {
		assertLanguage(Locale.GERMAN, forwarded(Locale.ENGLISH, "de-AT"));
	}

	/**
	 * A value naming no supported language is ignored, whatever it contains.
	 */
	public void testUnsupportedLanguageParameter() throws Exception {
		for (String value : List.of("ja", "", "*", "-", "de_DE_x", "\"><script>", "../../etc", "de;q=x", "x".repeat(5000))) {
			assertLanguage(Locale.ENGLISH, forwarded(Locale.ENGLISH, value));
		}
	}

	/**
	 * A user whose account has a language keeps it.
	 */
	public void testLanguageParameterKeepsAccountLanguage() throws Exception {
		assertLanguage(Locale.ENGLISH, forwardedTo(createPerson("langParamOwnLanguage", Locale.ENGLISH)));
	}

	/**
	 * A user whose account has no language gets the one the URL names.
	 */
	public void testLanguageParameterWithoutAccountLanguage() throws Exception {
		assertLanguage(Locale.GERMAN, forwardedTo(createPerson("langParamNoLanguage", null)));
	}

	/** The page a logged in user with an English browser gets for a URL naming German. */
	private WebResponse forwardedTo(Person user) throws Exception {
		InvocationContext invocation =
			_client.newInvocation(localized(url(PLAIN_SERVLET) + langParam("de"), Locale.ENGLISH));
		ThreadContext.inSystemContext(TestForwardToView.class,
			() -> SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), user));
		return service(invocation);
	}

	/**
	 * A visitor without a session reaches the page in the language the URL names through the
	 * redirects establishing the session. A window the session has already switches to the language
	 * another URL names, and both that window and one opened later keep it without the parameter.
	 */
	public void testLanguageParameterOfViewUrl() throws Exception {
		String page = HOST + ViewServlet.ROOT_PATH + VIEW + "?" + NR_PARAM + "=" + NR_VALUE;
		String window = windowParam(WindowName.create());

		WebResponse response = service(_client.newInvocation(localized(page + langParam("de"), Locale.ENGLISH)));
		int redirects = 0;
		String location = page + langParam("de");
		while (response.getResponseCode() == HttpServletResponse.SC_MOVED_TEMPORARILY) {
			assertTrue("Endless redirect to: " + location, redirects++ < 5);
			location = response.getHeaderField("Location");
			if (!location.startsWith(HOST)) {
				location = HOST + location;
			}
			response = service(_client.newInvocation(localized(location, Locale.ENGLISH)));
		}
		assertTrue("The session is established with redirects.", redirects > 0);
		// The bootstrap page loads its own URL with the name of the window.
		assertTrue(response.getText(), response.getText().contains(BOOTSTRAP_MARKER));
		assertLanguage(Locale.GERMAN, service(_client.newInvocation(localized(location + window, Locale.ENGLISH))));

		assertLanguage(Locale.ENGLISH,
			service(_client.newInvocation(localized(page + langParam("en") + window, Locale.GERMAN))));
		assertLanguage(Locale.ENGLISH, service(_client.newInvocation(localized(page + window, Locale.GERMAN))));
		assertLanguage(Locale.ENGLISH,
			service(_client.newInvocation(localized(page + windowParam(WindowName.create()), Locale.GERMAN))));
	}

	private static void assertLanguage(Locale expected, WebResponse response) throws IOException {
		Locale other = expected.equals(Locale.GERMAN) ? Locale.ENGLISH : Locale.GERMAN;
		String page = response.getText();
		assertTrue("The page declares its language: " + page,
			page.contains("<html lang=\"" + expected.getLanguage() + "\""));
		assertTrue("The view is labeled in the expected language: " + page,
			page.contains(Resources.getInstance(expected).getString(TITLE)));
		assertFalse("The view is labeled in another language: " + page,
			page.contains(Resources.getInstance(other).getString(TITLE)));
	}

	/** The forwarded page for a browser asking for the given language and a URL naming another one. */
	private WebResponse forwarded(Locale browser, String lang) throws Exception {
		return service(_client.newInvocation(localized(url(PLAIN_SERVLET) + langParam(lang), browser)));
	}

	private static WebRequest localized(String url, Locale browser) {
		WebRequest request = new GetMethodWebRequest(url);
		request.setHeaderField(ACCEPT_LANGUAGE, browser.getLanguage());
		return request;
	}

	private static String langParam(String value) {
		return "&" + ContentHandlersRegistry.LANG_PARAMETER + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static String windowParam(String windowName) {
		return "&" + ViewServlet.WINDOW_PARAM + "=" + windowName;
	}

	/**
	 * A visitor whose session is anonymous gets the view in that session.
	 */
	public void testWithAnonymousSession() throws Exception {
		request(PLAIN_SERVLET);
		String sessionId = _client.getSession(false).getId();

		WebResponse response = request(PLAIN_SERVLET);

		assertForwardedPage(response);
		assertEquals("The view is displayed in the existing session.", sessionId,
			_client.getSession(false).getId());
	}

	/**
	 * A user who is logged in gets the view in their session.
	 */
	public void testWithNamedSession() throws Exception {
		Person user = createPerson("forwardToViewUser", null);
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest(url(PLAIN_SERVLET)));
		ThreadContext.inSystemContext(TestForwardToView.class,
			() -> SessionService.getInstance().loginUser(invocation.getRequest(), invocation.getResponse(), user));

		assertForwardedPage(service(invocation));
		assertEquals("The user stays logged in.", user,
			SessionService.getInstance().getUser(_client.getSession(false).getId()));
	}

	/**
	 * A servlet running in the context a {@link TopLogicServlet} establishes forwards as well.
	 */
	public void testFromTopLogicServlet() throws Exception {
		// The session the TopLogicServlet requires.
		request(PLAIN_SERVLET);

		assertForwardedPage(request(TL_SERVLET));
	}

	/**
	 * A logout still pending in the session is carried out with a redirect to the URL the browser
	 * asked for, the forwarding servlet's, which then decides anew.
	 */
	public void testPendingLogoutRedirectsToServlet() throws Exception {
		request(PLAIN_SERVLET);
		PendingSessionAction.requestLogout(_client.getSession(false));

		WebResponse response = request(PLAIN_SERVLET);

		assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, response.getResponseCode());
		assertEquals(url(PLAIN_SERVLET).substring(HOST.length()), response.getHeaderField("Location"));
	}

	/**
	 * The redirect of a pending logout keeps a URL of the application unchanged, including its query.
	 */
	public void testPendingLogoutKeepsURL() throws Exception {
		for (String contextPath : CONTEXT_PATHS) {
			String uri = contextPath + "/view/a%2Fb/%C3%BC";
			assertLogoutRedirect(uri + "?" + VIEW_QUERY, contextPath, uri, VIEW_URL);
			assertLogoutRedirect(contextPath + PLAIN_SERVLET + "?" + PLAIN_QUERY, contextPath,
				contextPath + PLAIN_SERVLET, url(PLAIN_SERVLET));
		}
	}

	/**
	 * The redirect of a pending logout does not lead out of the application, whatever URL the client
	 * has sent.
	 */
	public void testPendingLogoutStaysInApplication() throws Exception {
		assertLogoutStaysInApplication(VIEW_URL);
	}

	/**
	 * Like {@link #testPendingLogoutStaysInApplication()}, for a request another servlet forwards to
	 * the {@link ViewServlet}.
	 */
	public void testPendingLogoutOfForwardStaysInApplication() throws Exception {
		assertLogoutStaysInApplication(url(PLAIN_SERVLET));
	}

	private void assertLogoutStaysInApplication(String url) throws Exception {
		for (String contextPath : CONTEXT_PATHS) {
			String startPage = contextPath + ApplicationPages.getInstance().getStartPage();
			for (String uri : new String[] { "//host/..;" + contextPath + "/view/",
				contextPath + "//host/..;/view/" }) {
				assertLogoutRedirect(startPage, contextPath, uri, url);
			}
		}
		// Another application, whose context path starts with that of this one.
		assertLogoutRedirect("/app" + ApplicationPages.getInstance().getStartPage(), "/app", "/application/view/",
			url);
	}

	private static final String[] CONTEXT_PATHS = { "", "/app" };

	private static final String PLAIN_QUERY = NR_PARAM + "=" + NR_VALUE;

	private static final String VIEW_QUERY = PLAIN_QUERY + "&" + ViewServlet.WINDOW_PARAM + "=" + WindowName.create();

	private static final String VIEW_URL = HOST + ViewServlet.ROOT_PATH + "?" + VIEW_QUERY;

	/**
	 * Requests the given URL while a logout is pending, with the given context path and request URI
	 * reported by the container.
	 */
	private void assertLogoutRedirect(String expected, String contextPath, String requestURI, String url)
			throws Exception {
		request(PLAIN_SERVLET);
		PendingSessionAction.requestLogout(_client.getSession(false));

		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest(url));
		HttpServletRequest request = new HttpServletRequestWrapper(invocation.getRequest()) {
			@Override
			public String getContextPath() {
				return contextPath;
			}

			@Override
			public String getRequestURI() {
				return requestURI;
			}
		};
		invocation.getServlet().service(request, invocation.getResponse());
		_client.putCookie(ServletUnitHttpSession.SESSION_COOKIE_NAME, request.getSession(false).getId());

		WebResponse response = invocation.getServletResponse();
		assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, response.getResponseCode());
		assertEquals(expected, response.getHeaderField("Location"));
	}

	/**
	 * A page requested from the {@link ViewServlet} itself and the bootstrap page preceding it are
	 * not stored by the browser, and both name the product in their metadata.
	 */
	public void testViewPages() throws Exception {
		// The session a page is displayed in.
		request(PLAIN_SERVLET);

		String url = HOST + ViewServlet.ROOT_PATH + VIEW + "?" + NR_PARAM + "=" + NR_VALUE;
		WebResponse bootstrap = service(_client.newInvocation(new GetMethodWebRequest(url)));
		assertEquals(HttpServletResponse.SC_OK, bootstrap.getResponseCode());
		assertTrue("Without a window name, the bootstrap page is answered.",
			bootstrap.getText().contains(BOOTSTRAP_MARKER));
		assertGenerator(bootstrap);
		assertTrue("The bootstrap page stays on its host.", bootstrap.getText().contains(BOOTSTRAP_TARGET));
		assertNotStored(bootstrap);

		WebResponse page = service(_client.newInvocation(new GetMethodWebRequest(
			url + "&" + ViewServlet.WINDOW_PARAM + "=" + WindowName.create())));
		assertEquals(HttpServletResponse.SC_OK, page.getResponseCode());
		assertFalse("With a window name, the page itself is answered.",
			page.getText().contains(BOOTSTRAP_MARKER));
		assertTrue("The view is rendered: " + page.getText(), page.getText().contains(NR_VALUE));
		assertGenerator(page);
		assertNotStored(page);
	}

	/**
	 * The responses of another {@link TopLogicServlet} keep the {@link CachePolicy} of the
	 * application.
	 */
	public void testOtherServletKeepsCachePolicy() throws Exception {
		// The session the TopLogicServlet requires.
		request(PLAIN_SERVLET);

		String cacheControl = request(OTHER_SERVLET).getHeaderField(CacheControlFilter.CACHE_CONTROL_HEADER);
		assertFalse("Only the pages of the view application are excluded from storing: " + cacheControl,
			cacheControl != null && cacheControl.contains(NO_STORE));
	}

	/**
	 * Only an anonymous entry point can be forwarded to.
	 */
	public void testOnlyAnonymousEntryPoints() throws Exception {
		assertRejected("app.view.xml");
		assertRejected("login-page.view.xml");
		assertRejected("no-such.view.xml");
	}

	private void assertRejected(String view) throws Exception {
		InvocationContext invocation = _client.newInvocation(new GetMethodWebRequest(url(PLAIN_SERVLET)));
		try {
			ViewServlet.forwardToView(invocation.getRequest(), invocation.getResponse(), view, STATUS, Map.of());
			fail("View '" + view + "' is no anonymous entry point.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	private void assertForwardedPage(WebResponse response) throws IOException {
		String page = response.getText();
		assertEquals(page, STATUS, response.getResponseCode());
		assertNull("The view is no redirect.", response.getHeaderField("Location"));
		assertFalse("The view is rendered without bootstrap page.", page.contains(BOOTSTRAP_MARKER));
		assertTrue("The page keeps the URL of the servlet.", page.contains(ViewServlet.FIXED_URL_ATTR));
		assertTrue("The parameter reaches the view's channel: " + page, page.contains(NR_VALUE));
		assertGenerator(response);
		assertNotStored(response);
	}

	private static void assertGenerator(WebResponse response) throws IOException {
		String page = response.getText();
		int tag = page.indexOf(GENERATOR_TAG);
		assertTrue("The page names the product in its head: " + page, tag >= 0 && tag < page.indexOf("</head>"));
	}

	private static void assertNotStored(WebResponse response) {
		String cacheControl = response.getHeaderField(CacheControlFilter.CACHE_CONTROL_HEADER);
		assertNotNull("The page has a cache policy.", cacheControl);
		assertTrue("The browser must not store the page: " + cacheControl, cacheControl.contains(NO_STORE));
	}

	private WebResponse request(String servlet) throws Exception {
		return service(_client.newInvocation(new GetMethodWebRequest(url(servlet))));
	}

	/**
	 * Lets the servlet answer the given request, keeping the session the request ends with for the
	 * client's next request.
	 *
	 * <p>
	 * The response is read as text: the client does not load the scripts and stylesheets the page
	 * refers to, which only a browser would.
	 * </p>
	 */
	private WebResponse service(InvocationContext invocation) throws Exception {
		invocation.service();
		HttpSession session = invocation.getRequest().getSession(false);
		if (session != null) {
			_client.putCookie(ServletUnitHttpSession.SESSION_COOKIE_NAME, session.getId());
		}
		return invocation.getServletResponse();
	}

	private static String url(String servlet) {
		return HOST + servlet + "?" + NR_PARAM + "=" + NR_VALUE;
	}

	private Person createPerson(String name, Locale language) {
		return ThreadContext.inSystemContext(TestForwardToView.class, () -> {
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
				Person result = Person.create(kb, name,
					PersonManager.getManager().getRoot().getAuthenticationDevice());
				result.setLanguage(language);
				tx.commit();
				_created.add(result);
				return result;
			}
		});
	}

	/**
	 * The suite of tests to execute, with sessions, persons and the services rendering a page of
	 * the view application.
	 */
	public static Test suite() {
		Test test = ServiceTestSetup.createSetup(new TestSuite(TestForwardToView.class),
			SessionService.Module.INSTANCE, CachePolicy.Module.INSTANCE, SchedulerService.Module.INSTANCE, UIThemeService.Module.INSTANCE,
			ClientResources.Module.INSTANCE);
		return PersonManagerSetup.createPersonManagerSetup(test);
	}

}
