/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import com.top_logic.base.accesscontrol.Login.InMaintenanceModeException;
import com.top_logic.base.accesscontrol.Login.LoginDeniedException;
import com.top_logic.base.accesscontrol.Login.LoginFailedException;
import com.top_logic.base.accesscontrol.Login.UnknownAccountException;
import com.top_logic.base.accesscontrol.loginmethod.LoginMethod;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.StopWatch;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.URLPathBuilder;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.DeferredBootUtil;
import com.top_logic.util.NoContextServlet;
import com.top_logic.util.Resources;

/**
 * Authenticate against external Systems (NTLM, GROPS, Site Minder, LDAP, ...).
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public abstract class ExternalAuthenticationServlet extends NoContextServlet {

	/**
	 * This exception can be thrown in certain methods (subclass hooks), to indicate that the user
	 * has to be forwarded to the page specified by {@link ForwardRequiredException#getTarget()}.
	 * For example, to a Non Disclosure Agreement that any user of the system has to sign before the
	 * login is allowed.
	 */
	public static class ForwardRequiredException extends RuntimeException {

		private final String target;

		/**
		 * @param target
		 *        Must not be <code>null</code>.
		 */
		public ForwardRequiredException(String target) {
			if (target == null) {
				String message = "The target must not be null. It does not make sense to request a forward to 'null'!";
				throw new NullPointerException(message);
			}
			this.target = target;
		}

		/**
		 * Where the user has to be forwarded to.
		 */
		public String getTarget() {
			return target;
		}

	}

	/**
	 * This exception can be thrown in certain methods (subclass hooks), to indicate that the
	 * {@link ExternalAuthenticationServlet#checkRequest(HttpServletRequest, HttpServletResponse)}
	 * method should exit without any further processing.
	 */
	public static class BreakCheckRequestException extends RuntimeException {
		/* Nothing needed */
	}

	/**
	 * Name of the request parameter naming the {@link PendingIdentityVerification} that a request
	 * completes.
	 *
	 * <p>
	 * A request carrying it is not a login: it brings back the identity the external authentication
	 * has just confirmed for the user of the running session, and the session it arrives in is the
	 * one that asked. The token is issued by
	 * {@link IdentityVerifications#register(Person, IdentityVerificationHandler)} and travels to the
	 * external authentication and back.
	 * </p>
	 *
	 * @see LoginMethod#getReauthenticationUrl(String)
	 * @see LoginMethod#getIdentificationUrl(String)
	 */
	public static final String VERIFICATION_PARAM = "verification";

	/**
	 * Name of the request parameter naming the browser window a login applies to.
	 *
	 * <p>
	 * Its value is the ID of a {@link TLSubSessionContext sub-session} of the session the login
	 * arrives in, see {@link TLSessionContext#getSubSession(String)}. The user is then logged in
	 * within that window only
	 * ({@link SessionService#loginUserInWindow(HttpServletRequest, HttpServletResponse, Person)}):
	 * the other windows of the session keep their user. Without it, or for a window the session does
	 * not know, the user is logged in for the whole session
	 * ({@link SessionService#loginUser(HttpServletRequest, HttpServletResponse, Person)}).
	 * </p>
	 *
	 * <p>
	 * Like the start page, the parameter travels to the external authentication and back.
	 * </p>
	 *
	 * @see LoginMethod#getInitiationUrl(String, String)
	 */
	public static final String WINDOW_PARAM = "loginWindow";

	/**
	 * Request attribute holding the resolved message for the visitor when the
	 * {@link ApplicationPages.Config#getLoginRetrySSOPage() login retry page} is shown after a failed
	 * login.
	 */
	public static final String ERROR_MESSAGE_ATTRIBUTE = "errorMessage";

	/**
	 * Name of the query parameter under which the
	 * {@link ApplicationPages.Config#getUnknownAccountPage() unknown account page} receives the
	 * name that the external authentication system has authenticated.
	 *
	 * @see #redirectToUnknownAccountPage(String, HttpServletRequest, HttpServletResponse)
	 */
	public static final String LOGIN_NAME_PARAM = "login";

	private static final TypedAnnotatable.Property<UserTokens> TOKENS =
		TypedAnnotatable.property(UserTokens.class, "userTokens");

	private static final String XML_CONFIG_SECTION_NAME = "ExternalAuthentication";

	private static final String XML_KEY_REQUEST_HEADER = "HeaderKey";
	private static final String XML_KEY_EXTAUTH_ACTIVATE = "isEnabled";
	private static final String XML_KEY_REUSE_SESSION = "reuseSession";

	private boolean extAuthEnabled;
	private boolean reuseSession;

	/**
	 * Configure this calls via the {@link #XML_CONFIG_SECTION_NAME}.
	 */
	public ExternalAuthenticationServlet() {
		ExternalAuthentication cfg = ApplicationConfig.getInstance().getConfig(ExternalAuthentication.class);

		extAuthEnabled = cfg.getIsEnabled();
		reuseSession = cfg.getReuseSession();
	}

	/**
	 * {@link #doGet(HttpServletRequest, HttpServletResponse)} is just forwarded to
	 * {@link #doPost(HttpServletRequest, HttpServletResponse)}.
	 */
	@Override
	public void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		this.doPost(request, response);
	}

	/**
	 * {@link #checkRequest(HttpServletRequest, HttpServletResponse)} and care for the Environment.
	 */
	@Override
	public void doPost(final HttpServletRequest request, final HttpServletResponse response)
			throws IOException, ServletException {
		/* interpret content as UTF-8, independent of the default encoding of the container. The
		 * login.jsp delivers the content in UTF-8, so the content is expected to be in UTF-8. */
		request.setCharacterEncoding(StringServices.UTF8);

		if (DeferredBootUtil.redirectOnPendingBoot(request, response)) {
			return;
		}

		declareAuthenticationParameters(request, getAuthenticationParameters());

		StopWatch watch = StopWatch.createStartedWatch();

		checkRequest(request, response);

		DebugHelper.logTiming(request, "Login user", watch, 100, ExternalAuthenticationServlet.class);
	}

	/**
	 * Hook for subclasses: The names of the request parameters that only this authentication uses.
	 *
	 * <p>
	 * They are not passed on to the page the user is sent to after the login, nor to the page that
	 * shows a rejected login, where they would be taken for a part of a link. {@link #WINDOW_PARAM}
	 * and {@link #PARAM_START_PAGE} are never passed on and need not be named.
	 * </p>
	 *
	 * <p>
	 * By default only {@link #VERIFICATION_PARAM}.
	 * </p>
	 */
	protected Set<String> getAuthenticationParameters() {
		return Set.of(VERIFICATION_PARAM);
	}

	private final synchronized void checkRequest(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		try {
			internalCheckRequest(request, response);
		} catch (BreakCheckRequestException exception) {
			Logger.debug("Breaking 'checkRequest(...)'.", ExternalAuthenticationServlet.class);
		} catch (ForwardRequiredException exception) {
			Logger.debug("Forwarding user to: " + exception.getTarget(), ExternalAuthenticationServlet.class);
			forwardToPage(exception.getTarget(), request, response);
		} catch (InMaintenanceModeException exception) {
			String userName = exception.getPerson() == null ? "null" : getLoginName(exception.getPerson());
			String message = "User " + userName + " tried to login while the system was in maintenance mode.";
			Logger.debug(message, ExternalAuthenticationServlet.class);
			rejectAuthentication(request, response);
			forwardToSSOLoginFailed(request, response, ResKey.text(Login.getI18NedMaintenanceMessage(userName)));
		} catch (UnknownAccountException exception) {
			Logger.info("No account for externally authenticated user: " + exception.getMessage(),
				ExternalAuthenticationServlet.class);
			rejectAuthentication(request, response);
			redirectToUnknownAccountPage(exception.getLoginName(), request, response);
		} catch (LoginDeniedException exception) {
			Logger.debug("Access denied: " + exception.getMessage(), exception, ExternalAuthenticationServlet.class);
			rejectAuthentication(request, response);
			ResKey reason = exception.getReason();
			forwardToSSOLoginFailed(request, response,
				reason != null ? reason : I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED);
		} catch (LoginFailedException exception) {
			Logger.error("Login failed: " + exception.getMessage(), exception, ExternalAuthenticationServlet.class);
			rejectAuthentication(request, response);
			forwardToSSOLoginFailed(request, response, I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED);
		} catch (Throwable exception) {
			Logger.error("Problem during login: " + exception.getMessage(), exception,
				ExternalAuthenticationServlet.class);
			rejectAuthentication(request, response);
			forwardToSSOLoginFailed(request, response, I18NConstants.ERROR_EXTERNAL_LOGIN_FAILED);
		}
	}

	/**
	 * Calls {@link #discardRejectedAuthentication(HttpServletRequest, HttpServletResponse)} for a
	 * rejected login, before the rejection is shown.
	 *
	 * <p>
	 * A failure of the hook is only logged: the visitor is told about the rejection anyway.
	 * </p>
	 */
	private void rejectAuthentication(HttpServletRequest request, HttpServletResponse response) {
		if (getVerificationToken(request) == null) {
			getFailedLoginMetric().count();
		}
		try {
			discardRejectedAuthentication(request, response);
		} catch (Throwable ex) {
			if (ex instanceof VirtualMachineError) {
				throw ex;
			}
			Logger.error("Failed to discard the authentication of a rejected login.", ex,
				ExternalAuthenticationServlet.class);
		}
	}

	/**
	 * Hook for subclasses: The metric that counts the rejected logins of this authentication.
	 *
	 * <p>
	 * By default {@link FailedLoginMetric#EXTERNAL}.
	 * </p>
	 */
	protected FailedLoginMetric getFailedLoginMetric() {
		return FailedLoginMetric.EXTERNAL;
	}

	/**
	 * Hook for subclasses: Discards what the external authentication has left for the given request
	 * after the login has been rejected.
	 *
	 * <p>
	 * Called once for every rejected login (no account, a denied or failed login, maintenance mode,
	 * an unexpected error), before the rejection is shown to the visitor. Not called when the login
	 * is forwarded elsewhere ({@link ForwardRequiredException}), breaks off
	 * ({@link BreakCheckRequestException}), or succeeds.
	 * </p>
	 *
	 * <p>
	 * An authentication that keeps the identity it has established (e.g. in the HTTP session)
	 * removes it here, so that the next login attempt asks the external authentication again
	 * instead of presenting the rejected identity once more. The HTTP session itself must be kept: it
	 * carries the reason of the rejection to the page that shows it (see
	 * {@link ExternalLoginFailure}).
	 * </p>
	 *
	 * <p>
	 * By default nothing is discarded.
	 * </p>
	 */
	protected void discardRejectedAuthentication(HttpServletRequest request, HttpServletResponse response) {
		// Nothing kept by default.
	}

	private synchronized void internalCheckRequest(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException, InMaintenanceModeException,
			ForwardRequiredException, LoginDeniedException, LoginFailedException {
		if (!isExtAuthEnabled()) {
			String message =
				"Attempted to access via external authentication, but that is disabled in config. Authentication denied.";
			Logger.warn(message, ExternalAuthenticationServlet.class);
			throw new LoginDeniedException(message);
		}
		String verificationToken = getVerificationToken(request);
		if (verificationToken != null) {
			completeIdentityVerification(verificationToken, request, response);
			return;
		}
		LoginCredentials credentials = retrieveLoginCredentials(request, response);
		checkLoginCredentials(credentials, request, response);
		if (reuseSession) {
			if (SessionService.getInstance().getLoggedInUser(request) != null) {
				String message = "Reusing an existing session for user '" + credentials.getUsername() + "'.";
				Logger.debug(message, ExternalAuthenticationServlet.class);
				redirectToStartPage(request, response);
				return;
			} else {
				// Either no session at all, or only an anonymous one (e.g. the session the React view
				// layer boots for every browser). An anonymous session is not a real login, so it must
				// not suppress the external login - otherwise the user would stay anonymous.
				String message = "No authenticated session to reuse for user '" + credentials.getUsername()
						+ "', logging in.";
				Logger.debug(message, ExternalAuthenticationServlet.class);
			}
		}
		String sessionBefore = sessionId(request);
		boolean loggedIn = false;
		try {
			loginUser(credentials.getPerson(), request, response);
			loggedIn = true;
		} finally {
			if (!loggedIn) {
				abortLogin(sessionBefore, request);
			}
		}
		redirectToStartPage(request, response);
	}

	/**
	 * The ID of the session of the given request, or <code>null</code> if the request has none.
	 */
	private static String sessionId(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		return session == null ? null : session.getId();
	}

	/**
	 * Ends the session of the given request, if the failed login has already changed it.
	 *
	 * <p>
	 * Every login changes the session: it creates a session or changes the ID of the existing one,
	 * before it sets the user and announces the login. A session whose ID still is the given one
	 * has not been touched and is kept, whatever made the login fail (e.g. a denied login). A
	 * changed session misses what the login would have installed afterwards (e.g. the
	 * {@link #userTokens() tokens} of the external authentication). It must not stay logged in,
	 * since a later request would reuse it (see {@link ExternalAuthentication#getReuseSession()}).
	 * </p>
	 *
	 * <p>
	 * Called while the exception of the failed login propagates, so a failure of its own is only
	 * logged and does not replace that exception.
	 * </p>
	 *
	 * @param sessionBefore
	 *        The {@link #sessionId(HttpServletRequest) session ID} of the request before the login.
	 */
	private static void abortLogin(String sessionBefore, HttpServletRequest request) {
		try {
			HttpSession session = request.getSession(false);
			if (session == null || session.getId().equals(sessionBefore)) {
				return;
			}
			Logger.warn("Ending the session of a failed login.", ExternalAuthenticationServlet.class);
			SessionService.getInstance().invalidateSession(session);
		} catch (Throwable ex) {
			if (ex instanceof VirtualMachineError) {
				throw ex;
			}
			Logger.error("Failed to end the session of a failed login.", ex, ExternalAuthenticationServlet.class);
		}
	}

	/**
	 * The token of the {@link PendingIdentityVerification} that the given request completes, or
	 * <code>null</code> if the request is an ordinary login.
	 *
	 * <p>
	 * The single place that decides where the token is read from, so that an authentication
	 * mechanism which cannot carry it in {@link #VERIFICATION_PARAM} can put it elsewhere and say so
	 * here.
	 * </p>
	 */
	protected String getVerificationToken(HttpServletRequest request) {
		return StringServices.nonEmpty(request.getParameter(VERIFICATION_PARAM));
	}

	/**
	 * Completes the identity verification the given request brings the answer for and reports the
	 * result to the browser window it arrived in.
	 *
	 * <p>
	 * Deliberately none of the login steps: the session is already established and stays as it is.
	 * Logging in here would replace the HTTP session, which is right for a login and wrong for a
	 * confirmation - every window of the session would lose its ground. The identity is handed to
	 * the handler of the verification as {@link #retrieveVerifiedIdentity(HttpServletRequest,
	 * HttpServletResponse) the authentication confirmed it}; an account is resolved only if that
	 * handler asks for it.
	 * </p>
	 *
	 * @param token
	 *        The token from {@link #getVerificationToken(HttpServletRequest)}.
	 *
	 * @throws LoginDeniedException
	 *         If there is no authenticated session the confirmation could belong to.
	 */
	protected void completeIdentityVerification(String token, HttpServletRequest request,
			HttpServletResponse response) throws IOException, LoginDeniedException {
		if (SessionService.getInstance().getLoggedInUser(request) == null) {
			throw new LoginDeniedException("Identity confirmation without an authenticated session.");
		}
		VerifiedIdentity identity = retrieveVerifiedIdentity(request, response);
		VerificationResult result = IdentityVerifications.forCurrentSession().complete(token, identity);
		Logger.debug("Identity confirmation of " + identity + ": " + result, ExternalAuthenticationServlet.class);
		writeVerificationResult(response, result);
	}

	/**
	 * The identity the external authentication of the given request has confirmed, when the request
	 * {@link #getVerificationToken(HttpServletRequest) completes an identity verification}.
	 *
	 * <p>
	 * By default an identity known only by its account, which
	 * {@link #retrieveLoginCredentials(HttpServletRequest, HttpServletResponse)} resolves when the
	 * handler of the verification asks for it. An authentication that knows the client and subject
	 * of the user names them, so that a handler can use them without resolving an account.
	 * </p>
	 */
	protected VerifiedIdentity retrieveVerifiedIdentity(HttpServletRequest request, HttpServletResponse response) {
		return new VerifiedIdentity(null, null, () -> retrieveLoginCredentials(request, response).getPerson());
	}

	/**
	 * Writes the page the window that carried the confirmation ends on.
	 *
	 * <p>
	 * A page of its own, with nothing to click and nowhere to go: the work the confirmation unblocks
	 * continues in the window that asked for it. A result that has been
	 * {@link VerificationResult#isDelivered() delivered} there - accepted, refused, or expired - is
	 * shown in that window, and the page closes itself; it reads as a complete answer where the
	 * browser refuses to close a window. A result that reached no window (an unknown token, or a
	 * window that is gone) is told by this page alone.
	 * </p>
	 */
	protected void writeVerificationResult(HttpServletResponse response, VerificationResult result)
			throws IOException {
		response.setCharacterEncoding(StringServices.UTF8);
		response.setContentType(HTMLConstants.CONTENT_TYPE_TEXT_HTML);

		TagWriter out = new TagWriter(response.getWriter());
		writeVerificationPage(out, Resources.getInstance(), result.getMessage(), result.isDelivered());
		out.flush();
	}

	/**
	 * Writes the page that tells the outcome of an identity verification in the window opened for it.
	 *
	 * @param resources
	 *        The {@link Resources} of the user.
	 * @param messageKey
	 *        The outcome.
	 * @param close
	 *        Whether the page closes its window, because the outcome is shown elsewhere.
	 */
	public static void writeVerificationPage(TagWriter out, Resources resources, ResKey messageKey, boolean close)
			throws IOException {
		String title = resources.getString(I18NConstants.IDENTITY_VERIFICATION_TITLE);
		String message = resources.getString(messageKey);

		out.writeContent(HTMLConstants.DOCTYPE_HTML);
		out.beginTag(HTMLConstants.HTML);
		{
			out.beginTag(HTMLConstants.HEAD);
			{
				out.beginBeginTag(HTMLConstants.META);
				out.writeAttribute(HTMLConstants.CHARSET_ATTR, StringServices.UTF8);
				out.endEmptyTag();

				out.beginTag(HTMLConstants.TITLE);
				out.writeText(title);
				out.endTag(HTMLConstants.TITLE);
			}
			out.endTag(HTMLConstants.HEAD);

			out.beginTag(HTMLConstants.BODY);
			{
				out.beginTag(HTMLConstants.H1);
				out.writeText(title);
				out.endTag(HTMLConstants.H1);

				out.beginTag(HTMLConstants.PARAGRAPH);
				out.writeText(message);
				out.endTag(HTMLConstants.PARAGRAPH);

				if (close) {
					out.beginScript();
					out.append("window.close();");
					out.endScript();
				}
			}
			out.endTag(HTMLConstants.BODY);
		}
		out.endTag(HTMLConstants.HTML);
	}

	/** Whether external authentication is enabled. */
	protected boolean isExtAuthEnabled() {
		return extAuthEnabled;
	}

	/**
	 * Forwards to the configured login failed page for SSO logins, which tells the visitor the
	 * given message.
	 *
	 * <p>
	 * The message is given to the page both as request attribute {@value #ERROR_MESSAGE_ATTRIBUTE}
	 * and as {@link ExternalLoginFailure} of the session.
	 * </p>
	 */
	protected void forwardToSSOLoginFailed(HttpServletRequest req, HttpServletResponse res, ResKey message)
			throws IOException, ServletException {
		req.setAttribute(ERROR_MESSAGE_ATTRIBUTE, Resources.getInstance().getString(message));
		ExternalLoginFailure.report(req, message);
		forwardToPage(ApplicationPages.getInstance().getLoginRetrySSOPage(), req, res);
	}

	/**
	 * Sends the user to the {@link ApplicationPages.Config#getUnknownAccountPage() page} that
	 * explains that this application has no account for them.
	 * 
	 * <p>
	 * A redirect, not a forward: the address the browser then shows is the page itself, not the URL
	 * through which the external authentication has delivered its answer, and the page can be
	 * reloaded without replaying the authentication.
	 * </p>
	 * 
	 * @param loginName
	 *        The name the external authentication system has authenticated. It is handed to the
	 *        page in the {@link #LOGIN_NAME_PARAM} parameter.
	 */
	protected void redirectToUnknownAccountPage(String loginName, HttpServletRequest request,
			HttpServletResponse response) throws IOException {
		URLPathBuilder url = URLPathBuilder.newEmptyBuilder();
		url.appendRaw(request.getContextPath());
		url.appendRaw(ApplicationPages.getInstance().getUnknownAccountPage());
		url.appendParameter(LOGIN_NAME_PARAM, StringServices.nonNull(loginName));

		response.sendRedirect(url.getURL());
	}

	/**
	 * Retrieves the {@link LoginCredentials} from the external authentication. The
	 * {@link LoginCredentials} can be checked in
	 * {@link #checkLoginCredentials(LoginCredentials, HttpServletRequest, HttpServletResponse)}.
	 * 
	 * @return Not <code>null</code>. Instead a {@link LoginFailedException} must be thrown.
	 * 
	 * @throws ForwardRequiredException
	 *         If retrieving the {@link LoginCredentials} reveals that the user has to be forwarded
	 *         to somewhere else, this method can throw an {@link ForwardRequiredException} and it
	 *         is taken care of the forwarding.
	 * @throws LoginDeniedException
	 *         If the login is denied.
	 * @throws LoginFailedException
	 *         If a login check fails with an error.
	 */
	protected abstract LoginCredentials retrieveLoginCredentials(HttpServletRequest request, HttpServletResponse response)
			throws ForwardRequiredException, LoginDeniedException, LoginFailedException;

	/**
	 * Hook for subclasses: After the {@link LoginCredentials} have been retrieved in
	 * {@link #retrieveLoginCredentials(HttpServletRequest, HttpServletResponse)}, they may need
	 * further checks. This is the place to check them.
	 * 
	 * @param credentials
	 *        {@link LoginCredentials} containing the {@link Person} to login.
	 * @param request
	 *        The incoming request.
	 * @param response
	 *        The outgoing response.
	 * 
	 * @throws InMaintenanceModeException
	 *         If the application is in maintenance mode and the user is not allowed to login
	 *         because of that.
	 * @throws ForwardRequiredException
	 *         If the checks reveal that the user has to be forwarded to somewhere else, this method
	 *         can throw an {@link ForwardRequiredException} and it is taken care of the forwarding.
	 * @throws LoginDeniedException
	 *         If the login is denied.
	 * @throws LoginFailedException
	 *         If a login check fails with an error.
	 */
	protected void checkLoginCredentials(LoginCredentials credentials, HttpServletRequest request,
			HttpServletResponse response)
			throws InMaintenanceModeException, ForwardRequiredException, LoginDeniedException, LoginFailedException {
		Login.getInstance().checkMayLogIn(credentials.getPerson());
	}

	/**
	 * Login the given {@link Person}.
	 * 
	 * <p>
	 * A request naming a window of its session in {@link #WINDOW_PARAM} logs the user in within that
	 * window, any other request for the whole session.
	 * </p>
	 * 
	 * @param response The current response.
	 * 
	 * @throws LoginFailedException
	 *         If an {@link Exception} is thrown, it is caught, annotated with further information
	 *         and rethrown wrapped in a {@link LoginFailedException}.
	 */
	protected void loginUser(Person person, HttpServletRequest request, HttpServletResponse response)
			throws InMaintenanceModeException {
		try {
			TLSubSessionContext window = loginWindow(request);
			if (window == null) {
				Login.getInstance().loginFromExternalAuth(request, response, person);
			} else {
				Login.getInstance().checkMayLogIn(person);
				ThreadContextManager.inContext(window,
					() -> SessionService.getInstance().loginUserInWindow(request, response, person));
			}
			String message = "The user with the loginName '" + getLoginName(person) + "' logged in successfully.";
			Logger.debug(message, ExternalAuthenticationServlet.class);
		} catch (InMaintenanceModeException exception) {
			throw exception;
		} catch (LoginDeniedException exception) {
			throw exception;
		} catch (LoginFailedException exception) {
			throw exception;
		} catch (Exception exception) {
			String message = "The user with the loginName '" + getLoginName(person)
				+ "' had passed all checks and was about to be logged in. But an error occurred!";
			throw new LoginFailedException(message, exception);
		}
	}

	/**
	 * The window of the current session the login of the given request applies to, or
	 * <code>null</code> if the login applies to the whole session.
	 *
	 * @see #WINDOW_PARAM
	 */
	private static TLSubSessionContext loginWindow(HttpServletRequest request) {
		return loginWindow(request.getSession(false), request.getParameter(WINDOW_PARAM));
	}

	/**
	 * The window of the given session with the given {@link #WINDOW_PARAM name}, or <code>null</code>
	 * if there is none.
	 */
	static TLSubSessionContext loginWindow(HttpSession session, String windowName) {
		if (session == null || StringServices.isEmpty(windowName)) {
			return null;
		}
		TLSessionContext sessionContext = SessionService.getInstance().getSession(session);
		if (sessionContext == null) {
			return null;
		}
		return sessionContext.getSubSession(windowName);
	}

	/**
	 * Calls {@link Person#getFullName()}.
	 */
	protected static String getLoginName(Person person) {
		return person.getName();
	}

	/**
	 * Retrieves the {@link UserTokens} for the current session if the user has logged in via OIDC.
	 * 
	 * @return May be <code>null</code>, if the user has not logged in via OIDC.
	 */
	public static UserTokens userTokens() {
		SessionContext session = ThreadContextManager.getSession();
		if (session == null) {
			return null;
		}
		return session.get(TOKENS);
	}

	/**
	 * Installs the {@link UserTokens} for the current session.
	 */
	public void installUserTokens(UserTokens tokens) {
		SessionContext session = ThreadContextManager.getSession();
		if (session == null) {
			throw new IllegalStateException("No session available.");
		}
		session.set(TOKENS, Objects.requireNonNull(tokens));

	}

}