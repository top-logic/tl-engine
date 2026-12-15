/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.auth.pac4j.config;

import java.util.function.Supplier;

import org.pac4j.core.context.CallContext;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.engine.AbstractExceptionAwareLogic;
import org.pac4j.core.engine.DefaultCallbackLogic;
import org.pac4j.core.engine.DefaultSecurityLogic;
import org.pac4j.core.exception.http.HttpAction;
import org.pac4j.core.http.adapter.HttpActionAdapter;
import org.pac4j.core.util.Pac4jConstants;
import org.pac4j.jee.context.JEEContext;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.ExternalLoginFailure;
import com.top_logic.basic.Logger;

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
		 */
		@Override
		protected HttpAction redirectToOriginallyRequestedUrl(CallContext ctx, String defaultUrl) {
			boolean unspecified = Pac4jConstants.DEFAULT_URL_VALUE.equals(defaultUrl);
			return super.redirectToOriginallyRequestedUrl(ctx, unspecified ? _startUrl.get() : defaultUrl);
		}

		@Override
		protected Object handleException(Exception ex, HttpActionAdapter adapter, WebContext context) {
			if (handleFailure(ex, context)) {
				setErrorUrl(_errorUrl.get());
			}
			return super.handleException(ex, adapter, context);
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
			if (handleFailure(ex, context)) {
				setErrorUrl(_errorUrl.get());
			}
			return super.handleException(ex, adapter, context);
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
	 * Logs the given exception of a login and reports it as {@link ExternalLoginFailure}, if it is a
	 * failure.
	 *
	 * @return Whether the exception is a failure, not an answer pac4j sends deliberately (e.g. the
	 *         redirect to the identity provider).
	 */
	static boolean handleFailure(Exception ex, WebContext context) {
		if (ex instanceof HttpAction) {
			return false;
		}
		Logger.warn("Single sign-on failed: " + ex.getMessage(), ex, LoginFailureLogic.class);
		if (context instanceof JEEContext jeeContext) {
			ExternalLoginFailure.report(jeeContext.getNativeRequest());
		}
		return true;
	}

}
