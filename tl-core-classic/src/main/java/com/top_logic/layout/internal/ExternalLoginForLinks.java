/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.internal;

import java.io.IOException;
import java.util.Collections;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthentication;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.URLPathBuilder;
import com.top_logic.util.AbstractTopLogicServlet;
import com.top_logic.util.TLContext;

/**
 * Sends an anonymous user who opens a link directly to the external login, if
 * {@link ExternalAuthentication#getLoginForLinks()} is set.
 * 
 * <p>
 * A browser is sent to the external login at most once without an action of the user: The session the
 * login starts in remembers the attempt. If the browser returns without a login, for whatever reason,
 * the login dialog is displayed, see {@link #finishAttempt(HttpServletRequest)}.
 * </p>
 */
public final class ExternalLoginForLinks {

	private static final String ATTEMPT_ATTRIBUTE = ExternalLoginForLinks.class.getName() + ".attempt";

	/**
	 * Parameters that configure the window being opened, but do not name anything to display in it.
	 */
	private static final Set<String> WINDOW_PARAMETERS = Set.of(
		ContentHandlersRegistry.LAYOUT_PARAMETER,
		ContentHandlersRegistry.LANG_PARAMETER,
		ContentHandlersRegistry.ZONE_PARAMETER);

	private ExternalLoginForLinks() {
		// Static utility.
	}

	/**
	 * The page a login returns to: the layout servlet with the parameters of the link the user has
	 * opened.
	 * 
	 * @return An encoded URL relative to the context.
	 */
	public static String requestedPage(HttpServletRequest request) {
		URLPathBuilder result = URLPathBuilder.fromURL(ApplicationPages.getInstance().getLayoutServletPath());
		AbstractTopLogicServlet.appendCustomParameters(result, request);
		return result.getURL();
	}

	/**
	 * Whether the given request must be answered with
	 * {@link #redirectToLoginPage(DisplayContext)}.
	 * 
	 * <p>
	 * This is not the case,
	 * </p>
	 * <ul>
	 * <li>if the {@link SubsessionHandler#BOOKMARK_HANDLED link is handled} otherwise,</li>
	 * <li>if the browser returns from an external login without being logged in, with or without a
	 * {@link ExternalLoginFailure reported failure},</li>
	 * <li>if the {@link ApplicationPages.Config#getLoginPage() login page} is the layout servlet
	 * itself, which has no other login than its dialog.</li>
	 * </ul>
	 */
	public static boolean isRequired(DisplayContext context) {
		ExternalAuthentication config = ApplicationConfig.getInstance().getConfig(ExternalAuthentication.class);
		if (!config.getIsEnabled() || !config.getLoginForLinks()) {
			return false;
		}
		if (!TLContext.isAnonymous() || context.get(SubsessionHandler.BOOKMARK_HANDLED)) {
			return false;
		}
		HttpServletRequest request = context.asRequest();
		if (!isLink(request)) {
			return false;
		}
		HttpSession session = request.getSession(false);
		if (ExternalLoginFailure.isReported(session) || isAttempted(session)) {
			return false;
		}
		ApplicationPages.Config pages = ApplicationPages.getInstance();
		return !pages.getLoginPage().equals(pages.getLayoutServletPath());
	}

	/**
	 * Whether the given request names something to display, e.g. an object.
	 */
	private static boolean isLink(HttpServletRequest request) {
		return Collections.list(request.getParameterNames()).stream()
			.anyMatch(param -> !WINDOW_PARAMETERS.contains(param)
				&& !AbstractTopLogicServlet.isAuthenticationParameter(request, param));
	}

	/**
	 * Ends the current (anonymous) session and redirects to the
	 * {@link ApplicationPages.Config#getLoginPage() login page}, which returns to the
	 * {@link #requestedPage(HttpServletRequest) requested page}.
	 */
	public static void redirectToLoginPage(DisplayContext context) throws IOException {
		HttpServletRequest request = context.asRequest();
		URLPathBuilder url =
			URLPathBuilder.fromURL(context.getContextPath() + ApplicationPages.getInstance().getLoginPage());
		url.appendParameter(AbstractTopLogicServlet.PARAM_START_PAGE, requestedPage(request));

		SessionService.getInstance().invalidateSession(request.getSession());
		request.getSession().setAttribute(ATTEMPT_ATTRIBUTE, Boolean.TRUE);

		context.asResponse().sendRedirect(url.getURL());
	}

	private static boolean isAttempted(HttpSession session) {
		return session != null && session.getAttribute(ATTEMPT_ATTRIBUTE) != null;
	}

	/**
	 * Forgets that the browser has been sent to the external login, so that the next link leads there
	 * again.
	 * 
	 * <p>
	 * To be called when the browser has returned. If the user is still anonymous and no
	 * {@link ExternalLoginFailure} tells why, an uncompleted login is reported.
	 * </p>
	 * 
	 * @param request
	 *        The request opening the window, <code>null</code> if the window is created without a
	 *        browser.
	 */
	public static void finishAttempt(HttpServletRequest request) {
		if (request == null) {
			// The window is not opened by a browser.
			return;
		}
		HttpSession session = request.getSession(false);
		if (!isAttempted(session)) {
			return;
		}
		session.removeAttribute(ATTEMPT_ATTRIBUTE);
		if (TLContext.isAnonymous() && !ExternalLoginFailure.isReported(session)) {
			ExternalLoginFailure.report(request, I18NConstants.ERROR_EXTERNAL_LOGIN_NOT_COMPLETED);
		}
	}

}
