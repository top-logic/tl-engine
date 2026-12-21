/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.auth.pac4j.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;

import org.pac4j.core.context.CallContext;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.engine.AbstractExceptionAwareLogic;
import org.pac4j.core.engine.DefaultCallbackLogic;
import org.pac4j.core.engine.DefaultSecurityLogic;
import org.pac4j.core.exception.http.HttpAction;
import org.pac4j.core.exception.http.OkAction;
import org.pac4j.core.http.adapter.HttpActionAdapter;
import org.pac4j.core.util.HttpActionHelper;
import org.pac4j.core.util.Pac4jConstants;
import org.pac4j.jee.context.JEEContext;
import org.pac4j.jee.context.session.JEESessionStore;

import com.nimbusds.oauth2.sdk.util.URLUtils;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalAuthenticationServlet;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.base.accesscontrol.I18NConstants;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.URLPathBuilder;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.security.auth.pac4j.login.Pac4jLoginMethod;
import com.top_logic.util.AbstractTopLogicServlet;
import com.top_logic.util.Resources;

/**
 * Logics of pac4j keeping the browser within the application: A failed single-sign-on is answered
 * with the page for a new login attempt instead of an internal error, a successful one that pac4j
 * knows no target for with the start page of the application.
 *
 * <p>
 * A login with an external identity provider fails e.g. when the provider refuses the client
 * credentials of the application (<code>unauthorized_client</code>), is not reachable, or answers
 * the authentication with an error. pac4j reports such failures as exceptions; the logics log them
 * as warning and send the browser to the {@link ApplicationPages.Config#getLoginRetrySSOPage()
 * login retry page}, using the error URL of {@link AbstractExceptionAwareLogic}. The page tells the
 * visitor about the failure through the {@link ExternalLoginFailure} reported.
 * </p>
 *
 * <p>
 * pac4j remembers the address requested before the login only until the first answer of the identity
 * provider. A further answer in the same session (e.g. after going back to the provider in the
 * browser) leads to the {@link ApplicationPages.Config#getStartPage() start page}, see
 * {@link Callback}.
 * </p>
 */
public class LoginFailureLogic {

	private static final String ACCEPT_LANGUAGE_HEADER = "Accept-Language";

	/** Parameters of the login that are no part of the page requested before. */
	private static final Set<String> LOGIN_PARAMETERS =
		Set.of(ExternalAuthenticationServlet.VERIFICATION_PARAM, Pac4jLoginMethod.CLIENT_PARAM);

	/**
	 * {@link DefaultCallbackLogic} processing the answer of the identity provider.
	 */
	public static class Callback extends DefaultCallbackLogic {

		private final Supplier<String> _errorUrl;

		private final Supplier<String> _startUrl;

		/**
		 * Creates a {@link Callback} logic.
		 *
		 * @param errorUrl
		 *        The URL the browser is sent to when the login fails, asked for at the failure.
		 * @param startUrl
		 *        The URL the browser is sent to after a login without a remembered address, asked for
		 *        at the redirect.
		 */
		public Callback(Supplier<String> errorUrl, Supplier<String> startUrl) {
			_errorUrl = errorUrl;
			_startUrl = startUrl;
		}

		/**
		 * Redirects to the address requested before the login, or to the start URL of the
		 * application, if none is remembered.
		 *
		 * <p>
		 * A default URL configured at the filter takes precedence over the start URL, except for
		 * {@link Pac4jConstants#DEFAULT_URL_VALUE}, which pac4j also passes if none is configured.
		 * </p>
		 *
		 * <p>
		 * An answer without an identity, e.g. because the visitor has cancelled the login at the
		 * identity provider, is a {@link LoginFailureLogic#failureAction(WebContext, String, ResKey)
		 * failure}. The address requested before would send the browser to the identity provider
		 * again.
		 * </p>
		 */
		@Override
		protected HttpAction redirectToOriginallyRequestedUrl(CallContext ctx, String defaultUrl) {
			if (ctx.profileManagerFactory().apply(ctx.webContext(), ctx.sessionStore()).getProfile().isEmpty()) {
				Logger.info("Single sign-on not completed, the identity provider confirmed no identity.",
					LoginFailureLogic.class);
				return failureAction(ctx.webContext(), _errorUrl.get(),
					I18NConstants.ERROR_EXTERNAL_LOGIN_NOT_COMPLETED);
			}

			boolean unspecified = Pac4jConstants.DEFAULT_URL_VALUE.equals(defaultUrl);
			return super.redirectToOriginallyRequestedUrl(ctx, unspecified ? _startUrl.get() : defaultUrl);
		}

		@Override
		protected Object handleException(Exception ex, HttpActionAdapter adapter, WebContext context) {
			return super.handleException(toAction(ex, adapter, context, _errorUrl), adapter, context);
		}

	}

	/**
	 * {@link DefaultSecurityLogic} starting a login with the identity provider.
	 */
	public static class Security extends DefaultSecurityLogic {

		private final Supplier<String> _errorUrl;

		/**
		 * Creates a {@link Security} logic.
		 *
		 * @param errorUrl
		 *        The URL the browser is sent to when the login fails, asked for at the failure.
		 */
		public Security(Supplier<String> errorUrl) {
			_errorUrl = errorUrl;
		}

		@Override
		protected Object handleException(Exception ex, HttpActionAdapter adapter, WebContext context) {
			return super.handleException(toAction(ex, adapter, context, _errorUrl), adapter, context);
		}

	}

	/**
	 * The URL of the login retry page in the application with the given context path.
	 */
	public static String loginRetryUrl(String contextPath) {
		return contextPath + ApplicationPages.getInstance().getLoginRetrySSOPage();
	}

	/**
	 * The URL of the start page in the application with the given context path.
	 */
	public static String startUrl(String contextPath) {
		return contextPath + ApplicationPages.getInstance().getStartPage();
	}

	/**
	 * Logs the given exception, if it is a failure of the login, and translates it to the answer for
	 * the browser.
	 *
	 * @return The {@link #failureAction(WebContext, String, ResKey) answer to the failure}, or the
	 *         given exception, if it is an answer pac4j sends deliberately (e.g. the redirect to the
	 *         identity provider), or there is no browser to answer.
	 */
	private static Exception toAction(Exception ex, HttpActionAdapter adapter, WebContext context,
			Supplier<String> errorUrl) {
		if (ex instanceof HttpAction) {
			return ex;
		}
		Logger.warn("Single sign-on failed: " + ex.getMessage(), ex, LoginFailureLogic.class);
		if (adapter == null || context == null) {
			return ex;
		}
		return failureAction(context, errorUrl.get(), I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED);
	}

	/**
	 * The answer to the browser after a login that has established no identity.
	 *
	 * <p>
	 * The visitor is sent to the login retry page with the parameters the login was requested with,
	 * as after a login rejected by the {@link ExternalAuthenticationServlet}, so that a further login
	 * leads to the page requested before. The message is {@link ExternalLoginFailure reported} to the
	 * login page. The page named by {@link AbstractTopLogicServlet#PARAM_START_PAGE} is only
	 * respected, if it {@link AbstractTopLogicServlet#isApplicationPath(String) belongs to the
	 * application}.
	 * </p>
	 *
	 * <p>
	 * If the identity of a logged in user was to be
	 * {@link ExternalAuthenticationServlet#VERIFICATION_PARAM confirmed}, the window opened for that
	 * tells the outcome. The window waiting for the confirmation keeps waiting, and offers to try
	 * again or to cancel.
	 * </p>
	 *
	 * @param errorUrl
	 *        The URL of the login retry page including the context path.
	 * @param message
	 *        The message for the visitor.
	 */
	static HttpAction failureAction(WebContext context, String errorUrl, ResKey message) {
		if (!(context instanceof JEEContext jeeContext)) {
			return HttpActionHelper.buildRedirectUrlAction(context, errorUrl);
		}
		HttpServletRequest request = jeeContext.getNativeRequest();
		Map<String, String> parameters = takeRequestedParameters(context);
		if (!StringServices.isEmpty(parameters.get(ExternalAuthenticationServlet.VERIFICATION_PARAM))) {
			return verificationFailed(context);
		}
		ExternalLoginFailure.report(request, parameters.get(ExternalAuthenticationServlet.WINDOW_PARAM), message);
		return HttpActionHelper.buildRedirectUrlAction(context, retryUrl(request, errorUrl, parameters));
	}

	/**
	 * The parameters of the address requested before the login, which pac4j remembers in the session.
	 * The address is forgotten.
	 */
	private static Map<String, String> takeRequestedParameters(WebContext context) {
		JEESessionStore store = new JEESessionStore();
		Object requested = store.get(context, Pac4jConstants.REQUESTED_URL).orElse(null);
		if (!(requested instanceof String url)) {
			return Map.of();
		}
		store.set(context, Pac4jConstants.REQUESTED_URL, null);

		int queryStart = url.indexOf('?');
		if (queryStart < 0) {
			return Map.of();
		}
		Map<String, String> result = new LinkedHashMap<>();
		URLUtils.parseParameters(url.substring(queryStart + 1))
			.forEach((name, values) -> result.put(name, StringServices.nonNull(values.get(0))));
		return result;
	}

	private static String retryUrl(HttpServletRequest request, String errorUrl, Map<String, String> parameters) {
		String contextPath = request.getContextPath();
		String startPage = parameters.get(AbstractTopLogicServlet.PARAM_START_PAGE);
		boolean hasTarget = startPage != null && AbstractTopLogicServlet.isApplicationPath(startPage);

		URLPathBuilder target = URLPathBuilder.fromURL(hasTarget ? contextPath + startPage : errorUrl);
		parameters.forEach((name, value) -> {
			if (!LOGIN_PARAMETERS.contains(name) && !AbstractTopLogicServlet.isAuthenticationParameter(request, name)
				&& !target.containsParameter(name)) {
				target.appendParameter(name, value);
			}
		});
		if (!hasTarget || isBelow(errorUrl, contextPath + startPage)) {
			return target.getURL();
		}

		// The login retry page is not the one that displays the target.
		URLPathBuilder result = URLPathBuilder.fromURL(errorUrl);
		result.appendParameter(AbstractTopLogicServlet.PARAM_START_PAGE,
			target.getURL().substring(contextPath.length()));
		return result.getURL();
	}

	/**
	 * Whether the given URL addresses the given page, or a page below it.
	 */
	private static boolean isBelow(String page, String url) {
		if (!url.startsWith(page)) {
			return false;
		}
		return page.endsWith("/") || url.length() == page.length() || "/?#".indexOf(url.charAt(page.length())) >= 0;
	}

	private static HttpAction verificationFailed(WebContext context) {
		Resources resources =
			Resources.getAcceptLanguageInstance(context.getRequestHeader(ACCEPT_LANGUAGE_HEADER).orElse(null));
		TagWriter out = new TagWriter();
		try {
			ExternalAuthenticationServlet.writeVerificationPage(out, resources,
				I18NConstants.ERROR_IDENTITY_NOT_CONFIRMED, false);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		context.setResponseContentType(
			HTMLConstants.CONTENT_TYPE_TEXT_HTML + "; charset=" + StringServices.UTF8);
		return new OkAction(out.toString());
	}

}
