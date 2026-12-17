/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.util;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.layout.URLPathBuilder;

/**
 * Abstract {@link HttpServlet} as marker for all servlet implementation used by
 * <code>TopLogic</code>.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AbstractTopLogicServlet extends HttpServlet {

	/**
	 * @see #isAuthenticationParameter(HttpServletRequest, String)
	 */
	private static final Set<String> AUTHENTICATION_PARAMS = new HashSet<>(Arrays.asList(
		Login.USER_NAME,
		Login.PASSWORD,
		TopLogicServlet.SESSION_CHECK,
		ExternalAuthenticationServlet.WINDOW_PARAM,
		AbstractTopLogicServlet.PARAM_START_PAGE));

	/**
	 * Request attribute holding the {@link Set} of parameter names that the authentication handling
	 * the request uses in addition to {@link #AUTHENTICATION_PARAMS}.
	 * 
	 * @see #declareAuthenticationParameters(HttpServletRequest, Set)
	 */
	private static final String AUTHENTICATION_PARAMS_ATTRIBUTE =
		AbstractTopLogicServlet.class.getName() + ".authenticationParameters";

	/** A percent-encoded dot, which browsers evaluate in <code>.</code> and <code>..</code> segments. */
	private static final Pattern ENCODED_DOT = Pattern.compile("%2e", Pattern.CASE_INSENSITIVE);

	/** A percent-encoded slash or backslash, which a server may take for a path separator. */
	private static final Pattern ENCODED_SEPARATOR = Pattern.compile("%2f|%5c", Pattern.CASE_INSENSITIVE);

	/**
	 * The parameter that declares which start page to use.
	 * 
	 * <p>
	 * The value is an encoded URL relative to the context, which may have a query string and a
	 * fragment. A value that does not {@link #isApplicationPath(String) name a page of this
	 * application} is ignored.
	 * </p>
	 */
	public static final String PARAM_START_PAGE = "startPage";

	/**
	 * Redirects the request to the page it continues with, now that a session for it exists.
	 * 
	 * <p>
	 * A request that names its target in the {@link #PARAM_START_PAGE} parameter is sent there,
	 * if that {@link #isApplicationPath(String) is a page of this application}, every other one to
	 * {@link #getEntryPage(HttpServletRequest)}. The {@link #appendCustomParameters(URLPathBuilder,
	 * HttpServletRequest) custom parameters} of the request are added to the target.
	 * </p>
	 * 
	 * @throws ServletException
	 *         If forwarding fails.
	 */
	protected void redirectToStartPage(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		String startPage  = request.getParameter(PARAM_START_PAGE);
		if (startPage == null) {
			startPage = checkedEntryPage(request);
		} else if (!isApplicationPath(startPage)) {
			Logger.info("Ignoring start page outside of the application: "
				+ URLEncoder.encode(startPage, StandardCharsets.UTF_8), AbstractTopLogicServlet.class);
			startPage = checkedEntryPage(request);
		}
		response.sendRedirect(createRedirectURL(startPage, request).toString());
	}

	/**
	 * The {@link #getEntryPage(HttpServletRequest) entry page}, or the start page of the application,
	 * if the request leads the entry page {@link #isApplicationPath(String) out of the application}.
	 */
	final String checkedEntryPage(HttpServletRequest request) {
		String entryPage = getEntryPage(request);
		return isApplicationPath(entryPage) ? entryPage : ApplicationPages.getInstance().getStartPage();
	}

	/**
	 * Whether a browser redirected to the given target, prefixed with the context path, stays within
	 * this application.
	 * 
	 * <p>
	 * The target is judged as a browser interprets it, for an empty context path as well:
	 * </p>
	 * 
	 * <ul>
	 * <li>It starts with exactly one slash. Two of them start a host name.</li>
	 * <li>It consists of printable ASCII characters only, as every encoded URL does. Browsers remove
	 * tabs and line breaks from a URL, and a servlet container may truncate other characters to a
	 * single byte when writing the header.</li>
	 * <li>It contains no backslash, which browsers treat as a slash.</li>
	 * <li>No segment of its path is <code>.</code> or <code>..</code>, not even percent-encoded or
	 * followed by a path parameter. A percent-encoded slash or backslash counts as a slash, since a
	 * server may decode it.</li>
	 * </ul>
	 * 
	 * @param target
	 *        The encoded URL to check, relative to the context, optionally with query string and
	 *        fragment.
	 */
	public static boolean isApplicationPath(String target) {
		if (!target.startsWith("/")) {
			return false;
		}
		int pathEnd = target.length();
		for (int n = target.length() - 1; n >= 0; n--) {
			char ch = target.charAt(n);
			if (ch <= ' ' || ch > '~' || ch == '\\') {
				return false;
			}
			if (ch == '?' || ch == '#') {
				pathEnd = n;
			}
		}
		String path = target.substring(0, pathEnd);
		path = ENCODED_DOT.matcher(path).replaceAll(".");
		path = ENCODED_SEPARATOR.matcher(path).replaceAll("/");
		if (path.startsWith("//")) {
			return false;
		}
		for (String segment : path.split("/")) {
			int parameterStart = segment.indexOf(';');
			String name = parameterStart < 0 ? segment : segment.substring(0, parameterStart);
			if (name.equals(".") || name.equals("..")) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The URL the client requested, with its query string, to send the browser back to.
	 * 
	 * <p>
	 * A request another servlet {@link RequestDispatcher#forward(ServletRequest,
	 * jakarta.servlet.ServletResponse) forwarded} reports the URL it was forwarded to; the result is
	 * the URL the client asked for.
	 * </p>
	 * 
	 * @return The requested URL including the context path, or the start page of the application, see
	 *         {@link #applicationURL(HttpServletRequest, String)}.
	 */
	public static String requestedURL(HttpServletRequest request) {
		String uri;
		String query;
		Object forwardedUri = request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI);
		if (forwardedUri != null) {
			uri = (String) forwardedUri;
			query = (String) request.getAttribute(RequestDispatcher.FORWARD_QUERY_STRING);
		} else {
			uri = request.getRequestURI();
			query = request.getQueryString();
		}
		return applicationURL(request, query == null ? uri : uri + '?' + query);
	}

	/**
	 * The given URL, if it {@link #isApplicationPath(String) is a page of this application},
	 * otherwise the start page of the application.
	 * 
	 * <p>
	 * To be used for a URL derived from {@link HttpServletRequest#getRequestURI()}: that is the URL as
	 * the client sent it, which may lead a browser out of the application even though the container
	 * has mapped it to a servlet of the application.
	 * </p>
	 * 
	 * @param url
	 *        The encoded URL including the context path, optionally with query string and fragment.
	 * @return The URL to redirect to, including the context path.
	 */
	public static String applicationURL(HttpServletRequest request, String url) {
		String contextPath = request.getContextPath();
		if (url.startsWith(contextPath) && isApplicationPath(url.substring(contextPath.length()))) {
			return url;
		}
		return contextPath + ApplicationPages.getInstance().getStartPage();
	}

	/**
	 * The page a request that arrives without a session is sent to, once the session exists.
	 * 
	 * <p>
	 * The check whether the browser keeps cookies navigates there, and so does the redirect that
	 * follows the establishment of the session. The application's start page is the answer of a
	 * servlet whose pages are reached from there; a servlet whose URLs name a page of their own
	 * answers with the one the request asked for.
	 * </p>
	 * 
	 * <p>
	 * The result is relative to the context:
	 * {@link #createRedirectURL(String, HttpServletRequest)} prepends the context path and appends
	 * the parameters of the request.
	 * </p>
	 * 
	 * @param request
	 *        The request being served.
	 * @return The page to navigate to, relative to the context.
	 */
	protected String getEntryPage(HttpServletRequest request) {
		return ApplicationPages.getInstance().getStartPage();
	}

	/**
	 * Forward the request to the given page.
	 *
	 * @param        aRequest            The send request.
	 * @param        aResponse           The send response.
	 * @param        aPage               The page to be forwarded to.
	 * @exception    IOException         If I/O operation fails.
	 * @exception    ServletException    If an error in servlet occures.
	 */
	protected void forwardToPage(String aPage, HttpServletRequest aRequest, HttpServletResponse aResponse) throws IOException, ServletException {
		getServletContext().getRequestDispatcher(aPage).forward(aRequest, aResponse);
	}

	/**
	 * Decide, whether the given {@link ServletRequest} parameter is internally used during
	 * authentication and should therefore not forwarded to the start page.
	 * 
	 * @param request
	 *        The request the parameter belongs to.
	 * @param param
	 *        The parameter name to test.
	 * @return Whether the given parameter is a parameter that is used only during authentication.
	 */
	private static boolean isAuthenticationParameter(HttpServletRequest request, String param) {
		if (AUTHENTICATION_PARAMS.contains(param)) {
			return true;
		}
		return request.getAttribute(AUTHENTICATION_PARAMS_ATTRIBUTE) instanceof Set<?> declared
			&& declared.contains(param);
	}

	/**
	 * Declares parameters of the given request that only its authentication uses, so that they are
	 * not {@link #appendCustomParameters(URLPathBuilder, HttpServletRequest) passed on}.
	 * 
	 * <p>
	 * The declaration belongs to the request: it also holds for the page the request is forwarded
	 * to, e.g. after a rejected login.
	 * </p>
	 */
	protected static void declareAuthenticationParameters(HttpServletRequest request, Set<String> parameters) {
		request.setAttribute(AUTHENTICATION_PARAMS_ATTRIBUTE, parameters);
	}

	/**
	 * Appends custom parameters from the given request to the given URL buffer.
	 * 
	 * <p>
	 * Custom parameters are those that are not used in authenticating the request. A parameter that
	 * the URL already {@link URLPathBuilder#containsParameter(String) contains} keeps its value there
	 * and is not appended.
	 * </p>
	 * 
	 * @param url
	 *        The URL buffer.
	 * @param request
	 *        The request to take the parameters from.
	 */
	public static void appendCustomParameters(URLPathBuilder url, HttpServletRequest request) {
		for (Enumeration<String> it = request.getParameterNames(); it.hasMoreElements();) {
			String param = it.nextElement();
			if (isAuthenticationParameter(request, param) || url.containsParameter(param)) {
				continue;
			}

			url.appendParameter(param, StringServices.nonNull(request.getParameter(param)));
		}
	}

	/**
	 * Creates the redirect URL to the given page.
	 * 
	 * @param aPage
	 *        The encoded URL of the page relative to the context, optionally with query string and
	 *        fragment.
	 * @param aRequest
	 *        The request to take the context path and the
	 *        {@link #appendCustomParameters(URLPathBuilder, HttpServletRequest) custom parameters}
	 *        from.
	 */
	public static URLPathBuilder createRedirectURL(String aPage, HttpServletRequest aRequest) {
		URLPathBuilder url = URLPathBuilder.fromURL(aRequest.getContextPath() + aPage);
		appendCustomParameters(url, aRequest);
		return url;
	}

}

