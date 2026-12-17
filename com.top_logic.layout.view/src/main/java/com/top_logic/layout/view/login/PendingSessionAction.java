/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.io.IOException;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.AbstractTopLogicServlet;

/**
 * Coordinates the deferred session swap for a logout initiated from the React view UI.
 *
 * <p>
 * A React command cannot safely swap the HTTP session itself: the command pipeline keeps using the
 * (then invalidated) session for post-processing, and the SSE stream is bound to it. Instead, the
 * logout command records the logout on the current session via {@link #requestLogout} and triggers
 * a client reload. The reload {@code GET} on the {@link com.top_logic.layout.view.ViewServlet} then
 * performs the actual {@link SessionService#loginUser} swap to the anonymous user through
 * {@link #apply}, which is the natural place for it (the servlet already establishes the anonymous
 * session there for fresh requests).
 * </p>
 *
 * <p>
 * A login does not swap the session, see {@link LoginAction}.
 * </p>
 */
public class PendingSessionAction {

	/** Session attribute (Boolean) requesting a switch back to the anonymous user. */
	public static final String PENDING_LOGOUT = "com.top_logic.layout.view.login.pendingLogout";

	private PendingSessionAction() {
		// Utility class.
	}

	/**
	 * Records that the session should switch back to the anonymous user on the next view request.
	 */
	public static void requestLogout(HttpSession session) {
		session.setAttribute(PENDING_LOGOUT, Boolean.TRUE);
	}

	/**
	 * Performs a pending logout session swap if one is recorded on the current session.
	 *
	 * <p>
	 * On a swap, the current session is invalidated, a new session is created for the anonymous
	 * user, and a redirect back to the current URL is sent so the browser re-requests the view with
	 * the new session cookie.
	 * </p>
	 *
	 * @return {@code true} if a swap was performed and a redirect was sent (the caller must stop
	 *         processing the request), {@code false} otherwise.
	 */
	public static boolean apply(HttpServletRequest request, HttpServletResponse response) throws IOException {
		HttpSession session = request.getSession(false);
		if (session == null) {
			return false;
		}

		if (!Boolean.TRUE.equals(session.getAttribute(PENDING_LOGOUT))) {
			return false;
		}
		session.removeAttribute(PENDING_LOGOUT);

		// Runs within the current request's interaction context (the session being replaced). The
		// swap must NOT run in a system interaction: invalidateSession fires a logout event that
		// opens a knowledge-base transaction, which requires a valid session context.
		Person anonymous = PersonManager.getManager().getAnonymous();

		SessionService service = SessionService.getInstance();
		service.invalidateSession(request.getSession());
		service.loginUser(request, response, anonymous);

		// loginUser performs the session-cookie check redirect itself; only redirect explicitly if
		// it did not already commit the response.
		if (!response.isCommitted()) {
			response.sendRedirect(currentUrl(request));
		}
		return true;
	}

	/**
	 * The URL the browser requested, which it is sent back to.
	 *
	 * <p>
	 * A request another servlet {@link RequestDispatcher#forward(jakarta.servlet.ServletRequest,
	 * jakarta.servlet.ServletResponse) forwarded} reports the URL it was forwarded to; the browser
	 * is sent back to the URL it asked for, so that the servlet it addressed decides anew.
	 * </p>
	 *
	 * <p>
	 * The URL is taken as the client sent it, so it may lead the browser out of the application even
	 * though the container has mapped it to a servlet of the application. Such a URL is replaced by
	 * the {@link ApplicationPages.Config#getStartPage() start page}.
	 * </p>
	 *
	 * @see AbstractTopLogicServlet#isApplicationPath(String)
	 */
	private static String currentUrl(HttpServletRequest request) {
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
		String url = query == null ? uri : uri + '?' + query;
		String contextPath = request.getContextPath();
		if (url.startsWith(contextPath)
			&& AbstractTopLogicServlet.isApplicationPath(url.substring(contextPath.length()))) {
			return url;
		}
		return contextPath + ApplicationPages.getInstance().getStartPage();
	}

}
