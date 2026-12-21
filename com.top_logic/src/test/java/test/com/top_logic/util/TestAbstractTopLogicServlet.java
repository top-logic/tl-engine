/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import junit.framework.Test;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.meterware.httpunit.GetMethodWebRequest;
import com.meterware.servletunit.InvocationContext;
import com.meterware.servletunit.ServletRunner;
import com.meterware.servletunit.ServletUnitClient;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.util.AbstractTopLogicServlet;
import com.top_logic.util.CachePolicy;
import com.top_logic.util.TopLogicServlet;

/**
 * Test of the redirects of {@link AbstractTopLogicServlet} and of the cookie check of
 * {@link TopLogicServlet}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TestAbstractTopLogicServlet extends BasicTestCase {

	/**
	 * {@link TopLogicServlet} that never finds a session and redirects every request to its start
	 * page.
	 */
	public static class RedirectingServlet extends TopLogicServlet {

		/** The entry page of the request, <code>null</code> for the default. */
		String _entryPage;

		@Override
		protected TLSessionContext getSession(HttpServletRequest request, HttpServletResponse response) {
			return null;
		}

		@Override
		protected String getEntryPage(HttpServletRequest request) {
			return _entryPage == null ? super.getEntryPage(request) : _entryPage;
		}

		@Override
		protected void handleNoSession(HttpServletRequest request, HttpServletResponse response)
				throws IOException, ServletException {
			redirectToStartPage(request, response);
		}

	}

	private static final String SERVLET_NAME = "servlet";

	private static final String START_PAGE = AbstractTopLogicServlet.PARAM_START_PAGE + "=";

	private ServletUnitClient _client;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		ServletRunner runner = new ServletRunner();
		runner.registerServlet(SERVLET_NAME, RedirectingServlet.class.getName());
		_client = runner.newClient();
	}

	@Override
	protected void tearDown() throws Exception {
		_client = null;

		super.tearDown();
	}

	/**
	 * Encoded URLs below the context are pages of the application.
	 */
	public void testApplicationPath() {
		assertInside("/");
		assertInside("/servlet/LayoutServlet");
		assertInside("/servlet/LayoutServlet?id=1&url=https://host/..//x");
		assertInside("/view/a/b?tl-window=w1#part/../x");
		assertInside("/view/%C3%9Cber%20uns/a%2Fb/.hidden/a..b/...");
		assertInside("/view//a");
		assertInside("/@host:80/");
		// Browsers keep an encoded control character as content of the path.
		assertInside("/%09/host");
	}

	private static void assertInside(String target) {
		assertTrue(target, AbstractTopLogicServlet.isApplicationPath(target));
		assertEquals("app", URI.create("http://app").resolve(target).getHost());
	}

	/**
	 * Everything a browser could take for another host is no page of the application.
	 */
	public void testForeignHost() {
		assertOutside("");
		assertOutside("host");
		assertOutside(".host");
		assertOutside("@host");
		assertOutside("?id=1");
		assertOutside("https://host/");
		assertOutside("https:/host/");
		assertOutside("javascript:alert(1)");
		assertOutside("//host");
		assertOutside("///host");
		assertOutside("/\\host");
		assertOutside("\\\\host");
		assertOutside("\\/host");
		assertOutside("/%2Fhost");
		assertOutside("/%5chost");
		assertOutside("%2F%2Fhost");
	}

	/**
	 * Characters that browsers remove, or that a servlet container truncates, are refused wherever
	 * they occur.
	 */
	public void testUnencodedCharacters() {
		assertOutside(" /servlet");
		assertOutside(" //host");
		assertOutside("/\t/host");
		assertOutside("/\n/host");
		assertOutside("/\r/host");
		assertOutside("\t//host");
		assertOutside("/\u0000/host");
		assertOutside("/\u007f/host");
		assertOutside("/servlet?id=1\r\nSet-Cookie: a=b");
		assertOutside("/a b");
		assertOutside("/a\\b");
		// Truncated to a byte, the character is a slash.
		assertOutside("/\u012fhost");
	}

	/**
	 * A path must not leave the context.
	 */
	public void testDotSegments() {
		assertOutside("/..");
		assertOutside("/../other");
		assertOutside("/a/../../other");
		assertOutside("/./a");
		assertOutside("/.//host");
		assertOutside("/%2e%2E/other");
		assertOutside("/.%2e/other");
		assertOutside("/..;x/other");
		assertOutside("/a/%2e%2e%2fother");
		assertOutside("/a/..%5cother");
		assertOutside("/a/..?id=1");
		assertOutside("/a/..#x");
	}

	private static void assertOutside(String target) {
		assertFalse(target, AbstractTopLogicServlet.isApplicationPath(target));
	}

	/**
	 * Parameters of the request are added to those of the target; the target wins for a parameter
	 * both have, and its fragment stays at the end. The same holds for every context path.
	 */
	public void testRedirectTarget() throws Exception {
		for (String contextPath : new String[] { "", "/app" }) {
			assertRedirect(contextPath, "/page?id=1", START_PAGE + "/page&id=1");
			assertRedirect(contextPath, "/page?id=1", START_PAGE + encode("/page?id=1"));
			assertRedirect(contextPath, "/page?id=1&b=c+d", START_PAGE + encode("/page?id=1") + "&b=c%20d");
			assertRedirect(contextPath, "/page?id=1", START_PAGE + encode("/page?id=1") + "&id=2");
			assertRedirect(contextPath, "/page?id=1&b=2#part", START_PAGE + encode("/page?id=1#part") + "&b=2");
			assertRedirect(contextPath, "/page?b=2#part", START_PAGE + encode("/page#part") + "&b=2");
			assertRedirect(contextPath, "/page?id=1&id=2", START_PAGE + encode("/page?id=1&id=2"));
			assertRedirect(contextPath, "/page", START_PAGE + "/page&" + ExternalAuthenticationServlet.WINDOW_PARAM + "=w1");
		}
	}

	/**
	 * A target outside of the application leads to the start page, for every context path.
	 */
	public void testForeignRedirectTarget() throws Exception {
		String startPage = ApplicationPages.getInstance().getStartPage();
		for (String contextPath : new String[] { "", "/app" }) {
			for (String target : new String[] { "", "//host", "/\\host", "/\t/host", " //host", "https://host/",
				"/../other", ".host", "@host" }) {
				assertRedirect(contextPath, startPage + "?id=1", START_PAGE + encode(target) + "&id=1");
			}
		}
	}

	private void assertRedirect(String contextPath, String expected, String query) throws Exception {
		assertEquals(contextPath + expected, location(null, contextPath, true, query));
	}

	/**
	 * An entry page taken from the URL of the request does not lead out of the application.
	 */
	public void testForeignEntryPage() throws Exception {
		String startPage = ApplicationPages.getInstance().getStartPage();
		assertEquals("/view/a", location("/view/a", "", true, ""));
		assertEquals(startPage, location("//host/..;/view/", "", true, ""));
		assertEquals(startPage + "?" + TopLogicServlet.SESSION_CHECK + "=true",
			location("//host/..;/view/", "", false, ""));
	}

	/**
	 * The redirect of the cookie check keeps the start page, which the request returning from the
	 * check is sent to.
	 */
	public void testCookieCheckKeepsStartPage() throws Exception {
		String startPage = ApplicationPages.getInstance().getStartPage();
		String location = location(null, "", false, START_PAGE + encode("/page?id=1&b=2") + "&c=3");
		assertEquals(startPage + "?c=3&" + START_PAGE + encode("/page?id=1&b=2") + "&"
			+ TopLogicServlet.SESSION_CHECK + "=true", location);

		String query = location.substring(location.indexOf('?') + 1);
		assertEquals("/page?id=1&b=2&c=3", location(null, "", true, query));
	}

	/**
	 * The URL the client requested is kept unchanged, if it is a page of the application, and
	 * replaced by the start page otherwise. For a forwarded request, the original URL counts.
	 */
	public void testRequestedURL() throws Exception {
		String startPage = ApplicationPages.getInstance().getStartPage();
		for (String contextPath : new String[] { "", "/app" }) {
			String page = contextPath + "/view/a%2Fb/%C3%BC";
			assertRequestedURL(page, contextPath, page, null);
			assertRequestedURL(page + "?a=b%20c&d=//host", contextPath, page, "a=b%20c&d=//host");

			assertRequestedURL(contextPath + startPage, contextPath, "//host/..;" + contextPath + "/view/", "a=b");
			assertRequestedURL(contextPath + startPage, contextPath, contextPath + "//host/..;/view/", null);
		}
		assertRequestedURL("/app" + startPage, "/app", "/application/view/", null);
	}

	private void assertRequestedURL(String expected, String contextPath, String uri, String query) throws Exception {
		HttpServletRequest plain =
			_client.newInvocation(new GetMethodWebRequest("http://ignore/" + SERVLET_NAME)).getRequest();

		assertEquals(expected, AbstractTopLogicServlet.requestedURL(
			new RequestWithURL(plain, contextPath, uri, query)));

		HttpServletRequest forwarded = new RequestWithURL(plain, contextPath, contextPath + "/forwarded", "x=y");
		forwarded.setAttribute(RequestDispatcher.FORWARD_REQUEST_URI, uri);
		if (query != null) {
			forwarded.setAttribute(RequestDispatcher.FORWARD_QUERY_STRING, query);
		}
		assertEquals(expected, AbstractTopLogicServlet.requestedURL(forwarded));
	}

	/**
	 * Request reporting a given URL.
	 */
	private static class RequestWithURL extends HttpServletRequestWrapper {

		private final String _contextPath;

		private final String _uri;

		private final String _query;

		RequestWithURL(HttpServletRequest request, String contextPath, String uri, String query) {
			super(request);
			_contextPath = contextPath;
			_uri = uri;
			_query = query;
		}

		@Override
		public String getContextPath() {
			return _contextPath;
		}

		@Override
		public String getRequestURI() {
			return _uri;
		}

		@Override
		public String getQueryString() {
			return _query;
		}

	}

	private String location(String entryPage, String contextPath, boolean cookieReturned, String query)
			throws Exception {
		InvocationContext invocation =
			_client.newInvocation(new GetMethodWebRequest("http://ignore/" + SERVLET_NAME + "?" + query));
		RedirectingServlet servlet = (RedirectingServlet) invocation.getServlet();
		servlet._entryPage = entryPage;
		HttpServletRequest request = new HttpServletRequestWrapper(invocation.getRequest()) {
			@Override
			public String getContextPath() {
				return contextPath;
			}

			@Override
			public boolean isRequestedSessionIdFromCookie() {
				return cookieReturned;
			}
		};
		servlet.service(request, invocation.getResponse());
		return invocation.getServletResponse().getHeaderField("Location");
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	/**
	 * The suite of tests to execute.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(TestAbstractTopLogicServlet.class, SessionService.Module.INSTANCE,
				CachePolicy.Module.INSTANCE));
	}

}
