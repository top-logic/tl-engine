/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.ServletResponseWrapper;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.codec.digest.MessageDigestAlgorithms;

import com.top_logic.base.accesscontrol.ApplicationPages;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLInteractionContext;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.CalledFromJSP;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.scan.UploadGuardRequest;
import com.top_logic.basic.io.binary.scan.UploadRejectedException;
import com.top_logic.basic.logging.LogConfigurator;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.RunnableEx2;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.event.infoservice.InfoServiceXMLStringConverter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.ProcessingInfo;
import com.top_logic.layout.ProcessingKind;
import com.top_logic.layout.URLPathBuilder;
import com.top_logic.layout.admin.component.PerformanceMonitor;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.filter.CompressionFilter;
import com.top_logic.util.filter.CompressionServletResponseWrapper;

/**
 * {@link AbstractTopLogicServlet} that checks that a valid session exists for the request.
 *
 * <p>
 * A request with a valid session runs {@link #doService(HttpServletRequest, HttpServletResponse)}
 * with the {@link TLSessionContext session} installed, but with no {@link TLSubSessionContext
 * sub-session}. The user a request acts for, the {@link TLContext#currentUser() current user}, and
 * the revision at which it reads the knowledge base belong to a sub-session, not to the session:
 * each browser window of a session has a sub-session of its own, and the windows of one session
 * can act for different users. Only a request that addresses a window therefore has a user. A
 * servlet serving windows installs the sub-session of the addressed window itself, see
 * {@link com.top_logic.basic.InteractionContext#installSubSessionContext(com.top_logic.basic.SubSessionContext)}.
 * In a request that addresses no window, {@link TLContext#currentUser()} is <code>null</code> and
 * the knowledge base cannot be read at a session revision. Content that depends on the user is
 * therefore delivered within a window, e.g. through a {@link com.top_logic.layout.ContentHandler}
 * registered in the scope of the window.
 * </p>
 *
 * <p>
 * A request that reaches a {@link TopLogicServlet} from another one, through an include or a
 * forward, keeps the sub-session the outer request runs in.
 * </p>
 *
 * <p>
 * Every request entering a {@link TopLogicServlet} is wrapped into an {@link UploadGuardRequest},
 * so that uploaded files are inspected once per request, no matter which servlet or control
 * consumes them. The wrapped request is the one the {@link DisplayContext} of the interaction hands
 * out, see {@link DisplayContext#asRequest()}.
 * </p>
 * 
 * <p>
 * When an upload is rejected, the request is answered with the status
 * {@link #SC_UNPROCESSABLE_CONTENT} and the rejection message rendered as an info area item by
 * {@link InfoServiceXMLStringConverter#renderItemBox(DisplayContext, HTMLFragment)}.
 * The upload clients display that response body in their info area.
 * </p>
 * 
 * @see UploadRejectedException
 */
public class TopLogicServlet extends AbstractTopLogicServlet {

	/** Name of the header telling a client when to repeat a request that was refused. */
	private static final String RETRY_AFTER_HEADER = "Retry-After";

	/**
	 * Seconds after which a client repeats a request that arrived while the services were being
	 * restarted; the busy page reloads itself after this time.
	 *
	 * @see ApplicationPages.Config#getBuzzyPage()
	 */
	public static final String RETRY_AFTER_SECONDS = "3";

	/**
	 * Status code answering a request whose upload was refused.
	 * 
	 * <p>
	 * The request was syntactically well-formed and the content type is supported, but the
	 * transmitted content could not be processed.
	 * </p>
	 */
	public static final int SC_UNPROCESSABLE_CONTENT = 422;

	/**
	 * The name of log mark for the session id.
	 * <p>
	 * <em>When the value is changed, the Log4j configuration files have to be updated, as they use
	 * the value.</em>
	 * </p>
	 * <p>
	 * The value of this constant is used in Log4J configuration files to extract and log the
	 * session id with every log statement.
	 * </p>
	 */
	private static final String TL_SESSION_ID_LOG_MARK = "tl-session-id";

	private static final String TEST_SESSION = "testSession";

	/**
	 * Servlet-parameter for enabling adaptive compression.
	 */
    public static final String ALWAYS_ZIP_PARAM = "alwaysZip";

    /** Used when logging without actual session*/
    public static final String NO_SESSION = "*** No Session ***";

	/**
	 * Request parameter to indicate that the session check is currently processed.
	 * 
	 * @see #initSessionCheck(HttpServletRequest, HttpServletResponse)
	 * @see #processSessionCheck(HttpServletRequest)
	 */
	public static final String SESSION_CHECK = "sessionCheckInProgress";

    /** Default {@link #maxServiceTime} if nothing else is configured */
	public static final long MAX_SERVICE_TIME = TimeUnit.SECONDS.toMillis(2);
    
    /** Subclasses may configure there maximal Service time here  */
    public static final String MAX_SERVICE_ATTR = TopLogicServlet.class.getName() + "maxServiceTime";

    /** When this amount of milli-seconds is exceeded a warning will be logged. */
    protected long maxServiceTime;

    /** Always use gzip compression, if possible */
	private boolean alwaysZip;

	/**
	 * Configuration for {@link TopLogicServlet}.
	 */
	public interface Config extends ConfigurationItem {
		/**
		 * Maximal service time according to configuration. See {@link Config#getMaxServiceTime}.
		 */
		String MAX_SERVICE_TIME_CONFIG = "maxServiceTime";

		/** Getter for {@link Config#MAX_SERVICE_TIME_CONFIG}. */
		@Name(MAX_SERVICE_TIME_CONFIG)
		@StringDefault(StringServices.EMPTY_STRING)
		String getMaxServiceTime();
	}

	/**
	 * Getter for the configuration.
	 */
	public Config getConfig() {
		return ApplicationConfig.getInstance().getConfig(Config.class);
	}

	/**
	 * Getter for {@link Config#MAX_SERVICE_TIME_CONFIG}.
	 */
	public String getMaxServiceTime() {
		return getConfig().getMaxServiceTime();
	}

    /**
	 * Configure the maximum service time by web.xml or top-logic.config.xml.
	 */
    @Override
	public void init(ServletConfig aConfig) throws ServletException {
        super.init(aConfig);
        
        alwaysZip     = StringServices.parseBoolean(aConfig.getInitParameter(ALWAYS_ZIP_PARAM));
        initMaxServiceTime();
    }

    /**
	 * Setup the maximum service time for this {@link TopLogicServlet}.
	 */
    public void initMaxServiceTime() throws NumberFormatException {
        String maxServiceTimeS = this.getInitParameter("maxServiceTime"); 
        maxServiceTime = MAX_SERVICE_TIME;
        if (StringServices.isEmpty(maxServiceTimeS)) {
			maxServiceTimeS = getMaxServiceTime();
        }
        if (!StringServices.isEmpty(maxServiceTimeS)) {
            maxServiceTime = Long.parseLong(maxServiceTimeS);
        }
    }

	/**
	 * Validate request and set context information for current thread.
	 * 
	 * @param request
	 *        The send request.
	 * @param response
	 *        The send response.
	 * 
	 * @throws ServletException
	 *         If the request could not be handled.
	 * @throws IOException
	 *         If an input or output error is detected.
	 */
	@Override
	public final void service(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		/* The type parameters are necessary here. Without them, Eclipse reports an error. */
		TopLogicServlet.<IOException, ServletException> withSessionIdLogMark(request,
			() -> serviceWithLogMark(request, response));
	}

	private void serviceWithLogMark(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		if (rejectUnparsableRequest(request, response)) {
			return;
		}

		setCachePolicy(response);

		if (!SessionService.Module.INSTANCE.isActive()) {
			// The services are being restarted, e.g. the persistency layer after a history
			// compaction, and every session has ended.
			sendUnavailable(request, response);
			return;
		}

		boolean cookieCheck = isCookieCheckRequired(request);
		if (cookieCheck && !processSessionCheck(request)) {
			this.forwardToPage(ApplicationPages.getInstance().getNoCookiePage(), request, response);
			return;
		}

		TLSessionContext session = this.getSession(request, response);
		if (session == null) {

			if (cookieCheck && initSessionCheck(request, response)) {
				return;
			}

			handleNoSession(request, response);
			return;
		}

		TLSubSessionContext subession = TLContextManager.getSubSession();
		if (subession == null) {
			enterContext(session, request, response);
			return;
		}

		if (subession.getSessionContext() != session) {
			// There is something really wrong. A per-thread context is already set up that does not
			// match the current session context.
			Logger.error(
				"Enforcing logout due to session missmatch: " + subession.getPerson() + " vs. "
					+ session.getOriginalUser(), TopLogicServlet.class);
			invalidateSession(request);
			redirectTo(ApplicationPages.getInstance().getTriggerLogoutPage(), request, response);
			return;
		}

		// Recursive call, through a request dispatcher include call.
		inContext(request, response);
	}

	/**
	 * Answers a request whose parameters cannot be parsed with the status
	 * {@link HttpServletResponse#SC_BAD_REQUEST}.
	 *
	 * <p>
	 * The parameters are read once, before any other processing. A servlet container that refuses
	 * a malformed query string or form body (e.g. an incomplete percent escape as in
	 * <code>?q=50%</code>) reports this with a {@link RuntimeException} on the first parameter
	 * access. Such a request is a client error: it is logged as a single warning without stack
	 * trace and answered with the container's plain error page. A container that silently drops
	 * malformed parameters instead passes the check.
	 * </p>
	 *
	 * @return Whether the request was rejected and must not be processed any further.
	 */
	private boolean rejectUnparsableRequest(HttpServletRequest request, HttpServletResponse response)
			throws IOException {
		try {
			request.getParameterMap();
			return false;
		} catch (RuntimeException ex) {
			Logger.warn("Rejecting request with unparsable parameters '" + request.getRequestURI() + "': "
				+ ex.getMessage(), TopLogicServlet.class);
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return true;
		}
	}

	/**
	 * Answers a request that arrives while the services handling it are not running, e.g. while
	 * the persistency layer is restarted, with the busy page, which reloads itself a moment later.
	 *
	 * @see ApplicationPages.Config#getBuzzyPage()
	 */
	private void sendUnavailable(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
		response.setHeader(RETRY_AFTER_HEADER, RETRY_AFTER_SECONDS);
		request.getRequestDispatcher(ApplicationPages.getInstance().getBuzzyPage()).forward(request, response);
	}

	/**
	 * Callback for subclasses to handle requests for which no session exist.
	 * 
	 * @param request
	 *        Request handled in {@link #service(HttpServletRequest, HttpServletResponse)}.
	 * @param response
	 *        Request handled in {@link #service(HttpServletRequest, HttpServletResponse)}.
	 * @throws ServletException
	 *         If the request could not be handled.
	 * @throws IOException
	 *         If an input or output error is detected.
	 */
	protected void handleNoSession(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		// Nothing to do here
	}

	/**
	 * Whether a request without a valid session must pass the check that the browser accepts
	 * cookies.
	 *
	 * <p>
	 * The check costs a redirect round-trip and stores a one-shot marker on the session, which
	 * {@link #processSessionCheck(HttpServletRequest)} consumes and whose session it then
	 * invalidates.
	 * </p>
	 *
	 * <p>
	 * That is only ever right for a top-level navigation. An endpoint answering
	 * {@code XMLHttpRequest}s should return {@code false}: a redirect to an HTML page is of no use
	 * to its caller, and the check cannot fail there for its intended reason anyway, since such a
	 * request follows a page that was already loaded with a session, and thus with cookies.
	 * </p>
	 *
	 * @return Whether to run the check; {@code true} by default. A servlet returning {@code false}
	 *         must answer {@link #handleNoSession(HttpServletRequest, HttpServletResponse)} in a way
	 *         its caller understands, because that is where a request without a session then ends.
	 */
	protected boolean isCookieCheckRequired() {
		return true;
	}

	/**
	 * Whether the given request without a valid session must pass the check that the browser
	 * accepts cookies.
	 *
	 * <p>
	 * A servlet answering some of its requests in a way the check does not fit - e.g. a request
	 * another servlet has forwarded to it, whose response must be the page itself rather than a
	 * redirect - decides here per request.
	 * </p>
	 *
	 * @param request
	 *        The request being served.
	 * @return Whether to run the check; {@link #isCookieCheckRequired()} by default.
	 */
	protected boolean isCookieCheckRequired(HttpServletRequest request) {
		return isCookieCheckRequired();
	}

	/** Sets a log mark with the session id while executing the runnable. */
	public static <E1 extends Throwable, E2 extends Throwable> void withSessionIdLogMark(HttpServletRequest request,
			RunnableEx2<E1, E2> runnable) throws E1, E2 {
		LogConfigurator logConfigurator = LogConfigurator.getInstance();
		String oldLogMark = logConfigurator.getLogMark(TL_SESSION_ID_LOG_MARK);
		logConfigurator.addLogMark(TL_SESSION_ID_LOG_MARK, getSessionIdForLog(request));
		try {
			runnable.run();
		} finally {
			if (oldLogMark == null) {
				logConfigurator.removeLogMark(TL_SESSION_ID_LOG_MARK);
			} else {
				logConfigurator.addLogMark(TL_SESSION_ID_LOG_MARK, oldLogMark);
			}
		}
	}

	private static String getSessionIdForLog(HttpServletRequest request) {
		if (request == null) {
			/* This happens in tests. */
			return null;
		}
		String sessionId = getSessionId(request);
		if (StringServices.isEmpty(sessionId) || sessionId.equals(NO_SESSION)) {
			return null;
		}
		return hashSessionIdForLog(sessionId);
	}

	/**
	 * The session id in a form in which it can be logged.
	 * <p>
	 * The session id must not be logged directly. That would be a security hole. It would allow a
	 * reader of the log to take over the session.
	 * </p>
	 */
	public static String hashSessionIdForLog(String rawSessionId) {
		try {
			MessageDigest digester = MessageDigest.getInstance(MessageDigestAlgorithms.SHA3_256);
			byte[] digest = digester.digest(rawSessionId.getBytes(StandardCharsets.UTF_8));
			return "S(" + Base64.getEncoder().encodeToString(digest) + ") ";
		} catch (NoSuchAlgorithmException exception) {
			throw new RuntimeException(exception);
		}
	}

	/**
	 * Invalidates the current session.
	 */
	@CalledFromJSP
	protected final void invalidateSession(final HttpServletRequest aRequest) {
		HttpSession session = aRequest.getSession(false);
		if (session != null) {
			session.invalidate();
		}
	}

	void inContext(final HttpServletRequest aRequest, final HttpServletResponse aResponse) {
		try {
			{
				boolean debug = Logger.isDebugEnabled(this);
				if (debug) {
					Logger.debug("Going to super.service()...", TopLogicServlet.class);
				}
				doService(aRequest, aResponse);
				if (debug) {
					Logger.debug("End super.service()!", TopLogicServlet.class);
				}
			}
		} catch (IOException ex) {
			Throwable cause = ex;
			do {
				final String message = cause.getMessage();
				if (message != null
					&& (message.contains("Connection reset by peer") || message.contains("Output closed"))) {
					Logger
						.debug("Problem in service, stream was probably closed by browser", ex, TopLogicServlet.class);
					break;
				}
				cause = cause.getCause();
			} while (cause != null);

			// no inner exceptions contains text which causes us to ignore it
			if (cause == null) {
				Logger.error("Internal error.", ex, TopLogicServlet.class);
				throw new RuntimeException(ex); // will be handled by ErrorPage
			}
		} catch (ServletException ex) {
			// so it is logged here, too
			Logger.error("Internal error.", ex, TopLogicServlet.class);
			throw new RuntimeException(ex);
		} catch (UploadRejectedException ex) {
			answerUploadRejected(ex, aResponse);
		} catch (RuntimeException ex) {
			// so it is logged here, too
			Logger.error("Internal error.", ex, TopLogicServlet.class);
			throw ex;
		} catch (Error ex) {
			// so it is logged here, too
			Logger.error("Internal error.", ex, TopLogicServlet.class);
			throw ex;
		}
	}

	/**
	 * Answers a request whose upload was refused by the {@link UploadGuardRequest}.
	 * 
	 * <p>
	 * A refused upload is a regular outcome of a request and not a malfunction of the application,
	 * therefore it is logged at info level. The response carries the status
	 * {@link #SC_UNPROCESSABLE_CONTENT} and, as body, the rejection message rendered as an info
	 * area item, which the upload clients display in the info area of the top-level window.
	 * </p>
	 * 
	 * @param ex
	 *        The rejection reported by the {@link UploadGuardRequest}.
	 * @param response
	 *        The response to the request that transmitted the refused upload.
	 */
	private void answerUploadRejected(UploadRejectedException ex, HttpServletResponse response) {
		Logger.info("Upload refused: " + Resources.getInstance().getString(ex.getErrorKey()), TopLogicServlet.class);

		if (response.isCommitted()) {
			return;
		}

		try {
			response.setStatus(SC_UNPROCESSABLE_CONTENT);
			response.setContentType(HTMLConstants.CONTENT_TYPE_TEXT_HTML_UTF_8);

			DisplayContext context = DefaultDisplayContext.getDisplayContext();
			response.getWriter().write(
				InfoServiceXMLStringConverter.renderItemBox(context, InfoService.errorItem(InfoService.messages(ex))));
		} catch (IOException problem) {
			Logger.debug("Problem answering a refused upload.", problem, TopLogicServlet.class);
		}
	}

	private void enterContext(final TLSessionContext sessionContext, final HttpServletRequest rawRequest,
			final HttpServletResponse rawResponse) throws IOException {
		// The per-thread context has not yet been set up. This is the first hit of the request
		// to a servlet.

		/* Inspect uploaded files once for the whole request. */
		final HttpServletRequest request = UploadGuardRequest.guard(rawRequest);

		/* Compress response if configured */
		final HttpServletResponse wrappedResponse;
		boolean wrapResponse =
			alwaysZip &&
				CompressionFilter.supportsCompression(rawRequest) &&
				!alreadyCompressed(rawResponse);
		if (wrapResponse) { // avoid
			CompressionServletResponseWrapper compressedResponse =
				new CompressionServletResponseWrapper(rawResponse);
			compressedResponse.setCompressionThreshold(CompressionFilter.MIN_THRESHOLD);
			wrappedResponse = compressedResponse;
		} else {
			wrappedResponse = rawResponse;
		}

		/* Variable is used in finally block to ensure that the IOException that might be thrown
		 * during finishing response doesn't mask the application specific exception. */
		boolean errorOccurred = true;
		try {
			/* Ensure a consistent handling of multi-part and simple requests. */
			TLContextManager.inInteraction(sessionContext, getServletContext(), request, wrappedResponse,
				new InContext() {
				@Override
				public void inContext() {
					long start = System.currentTimeMillis();
						TopLogicServlet.this.inContext(request, wrappedResponse);
					doPerformanceMeasuring(start, TLContextManager.getInteraction());
						logTiming(request, start);
				}
			});
			errorOccurred = false;
		} finally {
			if (wrapResponse) {
				try {
					((CompressionServletResponseWrapper) wrappedResponse).finishResponse();
				} catch (IOException ex) {
					/* Such an exception happens for example when a download was requested using
					 * IE, but it was canceled in the the dialog to select store, open, or
					 * cancel. In that case finishing will force an ClientAbortException in IE.
					 * (see #3654) */
					Logger.debug("Problem finishing compressed response.", ex, TopLogicServlet.class);
					if (!errorOccurred) {
						// No other exception thrown, so rethrow IOEx
						throw ex;
					}
				}
			}
		}
	}

	private boolean alreadyCompressed(ServletResponse response) {
		while (response instanceof ServletResponseWrapper) {
			if (response instanceof CompressionServletResponseWrapper) {
				return true;
			}
			response = ((ServletResponseWrapper) response).getResponse();
		}
		return false;
	}

	/**
	 * Record performance data
	 * 
	 * @param startTime
	 *        the time when the processing started
	 * @param aContext
	 *        the current {@link DisplayContext}
	 */
	protected void doPerformanceMeasuring(long startTime, TLInteractionContext aContext) {
		if (PerformanceMonitor.isEnabled() && aContext != null) {
			ProcessingInfo processingInfo = aContext.getProcessingInfo();
			ResKey commandInfo = processingInfo.getCommandName();
			Object contextInfo = processingInfo.getComponentName();

			String theContext = (contextInfo != null) ? contextInfo.toString() : "";
			ProcessingKind processingKind = processingInfo.getProcessingKind();
			if (contextInfo == null && processingKind == ProcessingKind.JSP_RENDERING) {
				theContext = processingInfo.getJSPName();
			}

			PerformanceMonitor.getInstance().stopMeasurement(startTime, processingKind, theContext, commandInfo, "");
		}
	}

	/**
	 * Does the actual work of this {@link HttpServlet}. This method is called
	 * from within {@link #service(HttpServletRequest, HttpServletResponse)} to
	 * ensure that all subclasses do the same security mechanism.
	 * 
	 * @see #service(HttpServletRequest, HttpServletResponse)
	 */
	protected void doService(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		// respond to request
		super.service(request, response);
	}

    /** 
     * In case the service method took longer than desired log a warning.
     * 
     * When debug is enabled it will always log a the timing message.
     * @param start time in milliseconds when {@link #service(HttpServletRequest, HttpServletResponse)} started.
     */
	protected void logTiming(HttpServletRequest aRequest, long start) {
        long   maxTime             = maxServiceTime;
        Number maxServiceReqNumber = (Number) aRequest.getAttribute(MAX_SERVICE_ATTR);
        if (maxServiceReqNumber != null) {
            maxTime = maxServiceReqNumber.longValue();
        }
		long elapsed = System.currentTimeMillis() - start;
		DebugHelper.logTiming(aRequest, "Processing request", elapsed, maxTime, TopLogicServlet.class);
    }

    /**
	 * Redirects the client to the given page.
	 *
	 * @param aRequest
	 *        The send request.
	 * @param aResponse
	 *        The send response.
	 * @param aPage
	 *        The page to be forwarded to.
	 * @exception IOException
	 *            If I/O operation fails.
	 * @exception ServletException
	 *            If an error in servlet occures.
	 */
	protected void redirectTo(String aPage, HttpServletRequest aRequest, HttpServletResponse aResponse)
			throws IOException, ServletException {
		URLPathBuilder url = createRedirectURL(aPage, aRequest);

		aResponse.sendRedirect(url.getURL());
    }

	/** Set the Cache policy at teh Response.
     * 
     * Some Subclasses override this to set theire own cache Policy
     */
    protected void setCachePolicy(HttpServletResponse aResponse)
    {
        CachePolicy.getInstance().setCachePolicy(aResponse);
    }

    /**
     * Set TLContext information in the current thread that can
     * be used in the services, i.e. the current User etc.
     *
     * @param     aRequest     The send request.
     * @param     aResponse    The send response.
     * @return    true, if user is logged in. 
     *
     * @throws    ServletException    If the request could not be handled.
     * @throws    IOException         If an input or output error is detected. 
     */
	protected TLSessionContext getSession(HttpServletRequest aRequest, HttpServletResponse aResponse)
			throws IOException, ServletException {
        // requires valid user
        boolean debug = Logger.isDebugEnabled (this);
        
        // Check session is session is valid, that means :
        // != null AND known to session service AND valid and a User is bound to it
        HttpSession theSession = SessionService.getInstance ().getSession (aRequest);

        if (theSession == null) {
            if (debug)
                Logger.debug ("Trying to set Contexts, but session was not valid", TopLogicServlet.class);
			return null;
        }

        if (debug) {
            Logger.debug ("Try to set TLContext...", TopLogicServlet.class);
        }
		TLSessionContext theContext = SessionService.getInstance().getSession(theSession);

        if (debug) {
            Logger.debug ("End of setContext() reached!", TopLogicServlet.class);
        }

		return theContext;
    }

	/**
	 * The current {@link HttpSession#getId()}, or {@link #NO_SESSION}, if no session
	 * exists.
	 * 
	 * <p>
	 * Note: For logging purposes only.
	 * </p>
	 * 
	 * @param req
	 *        The current {@link HttpServletRequest}.
	 * @return An identifier for the current session.
	 */
	protected static String getSessionId(HttpServletRequest req) {
		HttpSession session = req.getSession(false);
		if (session == null) {
			return NO_SESSION;
		} else {
			return session.getId();
		}
	}

	/**
	 * Whether the browser returned the session id it was given, which it can only do by storing the
	 * cookie carrying it.
	 *
	 * <p>
	 * This is the whole question the cookie check asks. It is answered by the request itself, and
	 * it stays answered when the session behind the id has meanwhile ended - what the check is
	 * about is the browser, not the session.
	 * </p>
	 *
	 * @implNote Reading the answer off the request rather than off the marker
	 *           {@link #initSessionCheck(HttpServletRequest, HttpServletResponse)} leaves behind is
	 *           what lets the check tolerate a request its first half did not send: a reload of the
	 *           parameter's URL, or a sibling window whose check consumed the marker first. The
	 *           price is a client that returns a session id but never stores the replacement - it
	 *           is sent to the start page again for every request instead of being told once that
	 *           cookies cannot be set. A browser stores the cookie, a script may not.
	 */
	private static boolean cookieReturned(HttpServletRequest request) {
		return request.isRequestedSessionIdFromCookie();
	}

	/**
	 * 
	 * Checks whether cookies can be set.
	 * 
	 * <p>
	 * This method is the second part of the check whether cookies can be set.
	 * </p>
	 * 
	 * <p>
	 * The question is whether the browser sent back the session that
	 * {@link #initSessionCheck(HttpServletRequest, HttpServletResponse)} gave it, so only a request
	 * that carries no session cookie fails. The marker set there is consumed if it is still
	 * present, but it is not what decides: the parameter outlives the check in the address bar, so
	 * the page carrying it can be loaded again long after the marker was consumed - by the user, or
	 * by a reload the server requested - and such a request must neither be told that cookies are
	 * impossible nor lose a session that is not the test's.
	 * </p>
	 *
	 * @return <code>true</code> if cookies are enabled.
	 * 
	 * @see #initSessionCheck(HttpServletRequest, HttpServletResponse)
	 */
	private boolean processSessionCheck(HttpServletRequest request) {
		if (request.getParameter(TopLogicServlet.SESSION_CHECK) == null) {
			// Not the second half of a check.
			return true;
		}

		HttpSession session = request.getSession(false);
		if (session != null && session.getAttribute(TEST_SESSION) instanceof Boolean) {
			// The session created for the check has served its purpose and must not linger as a
			// session of its own.
			session.removeAttribute(TEST_SESSION);
			session.invalidate();
		}

		// The marker of this particular check need not be there to answer the question: the
		// parameter outlives the check in the address bar, so the page carrying it can be loaded
		// again long after the marker was consumed - by the user, or by a reload the server
		// requested. Such a request must neither be told that cookies are impossible nor lose a
		// session that is not the test's.
		return cookieReturned(request);
	}

	/**
	 * Initializes the check whether cookies can be set.
	 * 
	 * <p>
	 * This method is the first part of the check whether cookies can be set.
	 * </p>
	 * 
	 * <p>
	 * This method creates a session and sets a cookie. The method
	 * {@link #processSessionCheck(HttpServletRequest)} checks whether the cookie can be read.
	 * </p>
	 *
	 * <p>
	 * A request that already returned a session id starts no check at all: the browser has shown
	 * that it keeps what it is given, whether or not the session behind the id still exists. That
	 * happens whenever somebody is logged out without their HTTP session being invalidated - the
	 * maintenance mode, an administrator terminating a session - and the check would then mark a
	 * session it did not create.
	 * </p>
	 * 
	 * @return <code>true</code> iff a redirect was sent.
	 * 
	 * @see #processSessionCheck(HttpServletRequest)
	 */
	private boolean initSessionCheck(HttpServletRequest request, HttpServletResponse response) throws IOException {
		if (cookieReturned(request)) {
			// Nothing to check: the browser stores cookies. Starting a check anyway would cost a
			// redirect round-trip and, worse, attach the check's marker to a session it did not
			// create - a session without a login is not this check's to discard.
			return false;
		}

		if (request.getParameter(TopLogicServlet.SESSION_CHECK) == null) {
			HttpSession testSession = request.getSession(true);
			testSession.setAttribute(TEST_SESSION, true);

			URLPathBuilder url = createRedirectURL(checkedEntryPage(request), request);
			String startPage = request.getParameter(PARAM_START_PAGE);
			if (startPage != null) {
				// The target is evaluated when the request returns from the check.
				url.appendParameter(PARAM_START_PAGE, startPage);
			}
			url.appendParameter(TopLogicServlet.SESSION_CHECK, "true");

			response.sendRedirect(url.getURL());
			return true;
		}
		return false;
	}

}
