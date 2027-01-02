/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.base.accesscontrol.Login.InMaintenanceModeException;
import com.top_logic.base.accesscontrol.Login.LoginDeniedException;
import com.top_logic.base.accesscontrol.Login.LoginFailedException;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

/**
 * {@link BasicAuthenticationServlet} is a login servlet which authenticates the user by simple HTTP
 * basic authentication.
 * 
 * <p>
 * A request without credentials that can be read is answered with the challenge
 * {@link AuthorizationUtil#AUTHENTICATE_RESPONSE_HEADER_NAME}. Rejected credentials lead to the
 * {@link ApplicationPages.Config#getLoginRetrySSOPage() login retry page}, which shows the reason.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class BasicAuthenticationServlet extends ExternalAuthenticationServlet {

	private static ResKey I18N_NO_AUTHORIZATION_SENT =
		I18NConstants.ERROR_BASIC_AUTHENTICATION_FAILED;

	@Override
	protected LoginCredentials retrieveLoginCredentials(HttpServletRequest request, HttpServletResponse response)
			throws ForwardRequiredException, LoginDeniedException, LoginFailedException {
		if (!AuthorizationUtil.authorizationSent(request)) {
			throw requestCredentials(request, response);
		}
		String header = AuthorizationUtil.getAuthorizationHeader(request);
		if (!AuthorizationUtil.isBasicAuthentiation(header)) {
			Logger.info("Requesting credentials: The authorization header does not use basic authentication.",
				BasicAuthenticationServlet.class);
			throw requestCredentials(request, response);
		}
		try {
			return AuthorizationUtil.retrieveBasicAuthCredentials(header, LoginCredentials::fromUsernameAndPassword);
		} catch (UnreadableCredentialsException ex) {
			Logger.info("Requesting credentials: " + ex.getMessage(), BasicAuthenticationServlet.class);
			throw requestCredentials(request, response);
		}
	}

	/**
	 * Answers a request without readable credentials by requesting them.
	 * 
	 * <p>
	 * The page of the answer leads to the login retry page, when the user cancels the login dialog
	 * of the browser.
	 * </p>
	 * 
	 * @return The exception to throw, since the request is completely answered.
	 */
	private static BreakCheckRequestException requestCredentials(HttpServletRequest request,
			HttpServletResponse response) {
		response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
		AuthorizationUtil.setBasicAuthAuthenticationRequestHeader(response);
		response.setCharacterEncoding(AuthorizationUtil.UTF8.name());
		try {
			String target = request.getContextPath() + ApplicationPages.getInstance().getLoginRetrySSOPage();
			String message = Resources.getInstance().getMessage(I18N_NO_AUTHORIZATION_SENT, target);
			String page = "<html><head></head><body onload='window.location=\"" + target + "\"'>" + message + "</body></html>";
			response.getWriter().println(page);
		} catch (IOException ex) {
			throw new RuntimeException(ex);
		}
		return new BreakCheckRequestException();
	}

	@Override
	protected void checkLoginCredentials(LoginCredentials credentials, HttpServletRequest request,
			HttpServletResponse response)
			throws InMaintenanceModeException, LoginDeniedException, LoginFailedException {
		Login.getInstance().checkLoginByPassword(credentials);
	}

	@Override
	protected FailedLoginMetric getFailedLoginMetric() {
		return FailedLoginMetric.PASSWORD;
	}

}
