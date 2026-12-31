/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.FaviconTag;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.protocol.RouteResumeEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.layout.react.theme.UITheme;
import com.top_logic.layout.react.theme.UIThemeService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.table.TableViewPreferences;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.react.protocol.RouteChangeEvent;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.routing.RefusedNavigation;
import com.top_logic.layout.react.routing.RouteEncoding;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RegionalSettings;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowName;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.layout.servlet.CacheControl;
import com.top_logic.layout.view.login.PendingSessionAction;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.TopLogicServlet;
import com.top_logic.util.license.LicenseTool;

/**
 * Servlet that bootstraps the view-based UI.
 *
 * <p>
 * Loads a {@code .view.xml} file via {@link ViewLoader}, creates per-session control trees via
 * {@link UIElement#createControl(ViewContext)}, and renders the initial HTML page using
 * {@link TagWriter} and {@link IReactControl#write(TagWriter)}.
 * </p>
 *
 * <p>
 * The servlet is mapped to {@code /view/*}. The path below it is the address of the page, the
 * window name of the browser tab travels in the query parameter {@link #WINDOW_PARAM}:
 * </p>
 * <ul>
 * <li>A request without a valid {@link #WINDOW_PARAM} is answered with the window-name bootstrap
 * page.</li>
 * <li>{@code /view/?tl-window=<windowName>} - Renders the default view for the given tab</li>
 * <li>{@code /view/<route>?tl-window=<windowName>} - Renders the default view and resolves the route
 * inside it.</li>
 * <li>{@code /view/some.view.xml?tl-window=<windowName>} - Renders a specific view for the given
 * tab. Only the default view and the views the application registers as
 * {@link ViewConfig#getEntryPoints()} can be named here; any other view file is answered with
 * {@link HttpServletResponse#SC_NOT_FOUND}.</li>
 * <li>{@code /view/some.view.xml/<route>?tl-window=<windowName>} - Renders a specific view and
 * resolves the route inside it.</li>
 * </ul>
 *
 * <p>
 * The view file of an entry point other than the default view is part of every URL of its page:
 * the {@link RouteManager#setPagePath(String) page path} the routes inside the page follow. The
 * default view is addressed without one, by the routes alone.
 * </p>
 *
 * <p>
 * <b>Login view:</b> An application that configures a {@link ViewConfig#getLoginView() login
 * view} shows it to every session that belongs to no account, in place of whatever the URL names.
 * The display it renders is not the application, so it takes up no URL: the route manager
 * {@link RouteManager#holdUrl(String) holds} the requested route instead of adopting it, which
 * keeps the address the visitor asked for until the page is reloaded under a session of their own.
 * An entry point marked {@link ViewConfig.EntryPoint#isAnonymous() anonymous} is the exception: a
 * URL naming it is answered with that view, which is the page the URL addresses and therefore
 * takes the URL up like any other.
 * </p>
 *
 * <p>
 * <b>Tab identity:</b> Each browser tab is identified by a unique window name. The browser's
 * {@code window.name} property persists across page reloads (F5) but is empty in new or duplicated
 * tabs. On a request without a window name, the servlet serves a small JavaScript bootstrap page
 * that checks or creates {@code window.name} and loads the same URL again with the window name
 * added as the query parameter {@link #WINDOW_PARAM}. This ensures that each tab gets its own
 * independent subsession. The window name is never part of the address the browser shows: the
 * client removes the parameter from the address bar as soon as the page is loaded, so a link or a
 * bookmark names the page alone.
 * </p>
 *
 * <p>
 * <b>Forwarded views:</b> Another servlet of the application answers a request with a view through
 * {@link #forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map)}. Such a request
 * keeps the URL of the servlet it was sent to: it needs no cookie check and no bootstrap page, a
 * visitor without a session is logged in anonymously and shown the page at once, and the page is
 * rendered in a window whose name the server assigns. The page leaves the address bar and the
 * history of the browser unchanged, see {@link #FIXED_URL_ATTR}.
 * </p>
 *
 * <p>
 * <b>Language:</b> A URL can name the language of its page in the query parameter
 * {@link ContentHandlersRegistry#LANG_PARAMETER}, e.g. in a link sent to somebody without an
 * account. It takes the place of the language the browser asks for, so it applies to a session whose
 * user has no own language, see {@link TLSessionContext#getLocale(Person)}. A value that names no
 * supported language is ignored.
 * </p>
 */
public class ViewServlet extends TopLogicServlet {

	/**
	 * The path of the view application, relative to the context: the URL a browser loads to enter
	 * it.
	 */
	public static final String ROOT_PATH = "/view/";

	/**
	 * The ending by which a path names a view file rather than a route.
	 */
	private static final String VIEW_FILE_SUFFIX = ".view.xml";

	/** Separates the segments of the path of a URL. */
	private static final char PATH_SEPARATOR = '/';

	/** Separates the query string from the path of a URL. */
	private static final char QUERY_START = '?';

	/** Separates the parameters of a query string. */
	private static final char QUERY_SEPARATOR = '&';

	/** Separates the name of a query parameter from its value. */
	private static final char QUERY_ASSIGN = '=';

	/**
	 * Attribute of the page body carrying the token of the rendered page, which the page reports
	 * back when it is unloaded.
	 *
	 * @see ReactWindowRegistry#issuePageLoad(String)
	 */
	private static final String PAGE_LOAD_ATTRIBUTE = "data-page-load";

	/**
	 * Attribute of the body of a page that goes away with the page that opened it, see
	 * {@link WindowOptions#isCloseWithOpener()}.
	 */
	private static final String CLOSE_WITH_OPENER_ATTR = "data-close-with-opener";

	/**
	 * Attribute of the page body naming the {@link ViewConfig#getBusyDelay() delay} in milliseconds
	 * after which a command the user waits for locks the page.
	 *
	 * <p>
	 * Must match {@code BUSY_DELAY_ATTR} in {@code busy.ts} of the React bridge.
	 * </p>
	 */
	public static final String BUSY_DELAY_ATTR = "data-busy-delay";

	/**
	 * Attribute of the page body marking a page whose URL is not one of the view application: the
	 * page was {@link #forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map)
	 * forwarded to} by another servlet, whose URL the browser keeps showing.
	 *
	 * <p>
	 * Such a page changes neither the address bar nor the history of the browser. Must match
	 * {@code FIXED_URL_ATTR} in {@code route-sync.ts} of the React bridge.
	 * </p>
	 */
	public static final String FIXED_URL_ATTR = "data-fixed-url";

	/**
	 * Attribute of the page body marking a page the window keeps although another URL was loaded:
	 * unsaved changes refuse to leave it, or the URL could not be taken up. The value is the URL
	 * refused, as {@link RouteResumeEvent#getUrl()} names it.
	 *
	 * <p>
	 * The client goes back to the history entry the kept page belongs to, so that the entry of the
	 * refused URL stays as it is. Must match {@code REFUSED_LOAD_ATTR} in {@code route-sync.ts} of the
	 * React bridge.
	 * </p>
	 */
	public static final String REFUSED_LOAD_ATTR = "data-refused-load";

	/**
	 * Request attribute carrying the {@link ForwardedView} a request was
	 * {@link #forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map) forwarded}
	 * with.
	 */
	public static final String FORWARDED_VIEW_ATTRIBUTE = ViewServlet.class.getName() + ".forwardedView";

	/**
	 * The query parameter carrying the window name of the browser tab a page is requested for.
	 *
	 * <p>
	 * The bootstrap page adds it to the URL it loads, and the client removes it from the address bar
	 * right away. The name is reserved: no route may bind a query parameter of this name.
	 * </p>
	 *
	 * <p>
	 * Must match {@code WINDOW_PARAM} in {@code page-context.ts} of the React bridge.
	 * </p>
	 *
	 * @see #windowName(String)
	 */
	public static final String WINDOW_PARAM = "tl-window";

	/**
	 * The view a request was forwarded to by
	 * {@link ViewServlet#forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map)}.
	 *
	 * @param viewFile
	 *        The view file of an {@link ViewConfig.EntryPoint#isAnonymous() anonymous} entry point,
	 *        relative to {@link ViewLoader#VIEW_BASE_PATH}.
	 * @param status
	 *        The HTTP status the page is answered with.
	 * @param parameters
	 *        The parameters the view receives as the query of its URL.
	 */
	private record ForwardedView(String viewFile, int status, Map<String, String> parameters) {

		/**
		 * The address of the page, as {@link PageAddress#parse(String)} reads it: the view file
		 * followed by the parameters as query.
		 */
		String address() {
			StringBuilder result = new StringBuilder();
			for (String segment : viewFile.split(String.valueOf(PATH_SEPARATOR), -1)) {
				if (result.length() > 0) {
					result.append(PATH_SEPARATOR);
				}
				result.append(RouteEncoding.encodeSegment(segment));
			}
			RouteManager.appendQuery(result, parameters);
			return result.toString();
		}
	}

	/**
	 * Answers the given request with a view of the view application, in this very response and
	 * with the given HTTP status.
	 *
	 * <p>
	 * Called by another servlet of the application to show a page of its own making - an error
	 * page, say - instead of redirecting the browser elsewhere. The address bar keeps the URL the
	 * request was sent to, so a reload asks the calling servlet again, which decides anew. The
	 * page writes neither the address bar nor the history.
	 * </p>
	 *
	 * <p>
	 * Only an entry point declared {@link ViewConfig.EntryPoint#isAnonymous() anonymous} can be
	 * shown this way: it is displayed in the session of the request, whether it belongs to an
	 * account or not, and a visitor without a session is logged in anonymously, as on every first
	 * visit of the view application.
	 * </p>
	 *
	 * <p>
	 * The request is {@link jakarta.servlet.RequestDispatcher#forward(jakarta.servlet.ServletRequest,
	 * jakarta.servlet.ServletResponse) forwarded} to {@link #ROOT_PATH}, so the caller must not have
	 * committed the response.
	 * </p>
	 *
	 * @param request
	 *        The request to answer.
	 * @param response
	 *        The response to the request.
	 * @param viewFile
	 *        The view file of the entry point, as the application's {@link ViewConfig} names it.
	 * @param status
	 *        The HTTP status of the response, e.g. {@link HttpServletResponse#SC_NOT_FOUND}.
	 * @param parameters
	 *        Values the view receives as the query of its URL, which its {@code query-bindings}
	 *        write into its channels; in the order of the query.
	 * @throws IllegalArgumentException
	 *         If the given view is no anonymous entry point.
	 */
	public static void forwardToView(HttpServletRequest request, HttpServletResponse response, String viewFile,
			int status, Map<String, String> parameters) throws ServletException, IOException {
		ViewConfig config = ApplicationConfig.getInstance().getConfig(ViewConfig.class);
		if (!isAnonymousEntryPoint(config, viewFile)) {
			throw new IllegalArgumentException(
				"View '" + viewFile + "' is no anonymous entry point of the view application.");
		}
		request.setAttribute(FORWARDED_VIEW_ATTRIBUTE,
			new ForwardedView(viewFile, status, Collections.unmodifiableMap(new LinkedHashMap<>(parameters))));
		request.getRequestDispatcher(ROOT_PATH).forward(request, response);
	}

	/**
	 * The view the given request was forwarded to, or {@code null} for a request sent to this
	 * servlet itself.
	 */
	private static ForwardedView forwardedView(HttpServletRequest request) {
		return (ForwardedView) request.getAttribute(FORWARDED_VIEW_ATTRIBUTE);
	}

	@Override
	protected boolean isCookieCheckRequired(HttpServletRequest request) {
		// A forwarded request is answered with the page itself: the check's redirect would replace it.
		return forwardedView(request) == null && super.isCookieCheckRequired(request);
	}

	/**
	 * Keeps the browser from storing the page.
	 *
	 * <p>
	 * A page belongs to a window that the server discards after the browser has left the page.
	 * Returning through the browser history must therefore request the page anew instead of showing
	 * a stored document, whose commands would address a window that is gone.
	 * </p>
	 */
	@Override
	protected void setCachePolicy(HttpServletResponse response) {
		super.setCachePolicy(response);
		CacheControl.setNoCache(response);
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session == null) {
			response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "No session.");
			return;
		}

		ForwardedView forwarded = forwardedView(request);
		String windowName;
		if (forwarded != null) {
			// The page is answered right away under the URL of the forwarding servlet, which cannot
			// carry a window name: the page gets a window of its own.
			windowName = WindowName.create();
		} else {
			windowName = windowName(request.getParameter(WINDOW_PARAM));
			if (windowName == null) {
				writeBootstrapPage(request, response);
				return;
			}
		}

		ReactWindowRegistry windowRegistry = ReactWindowRegistry.forSession(session);

		// Collect the windows whose page was unloaded and did not come back within the grace period
		// - before the subsession of this window is looked up, and sparing this window, whose page
		// comes back with this request: otherwise a tab returning from another site after the grace
		// period would be torn down after its subsession was installed for the page, and the page
		// would be displayed in a subsession no later command finds.
		try (Interaction interaction = windowRegistry.beginInteraction()) {
			windowRegistry.sweepUnloadedWindows(windowName);
		}

		// Create or reuse the SubSession for this browser tab. On F5 (page reload) the
		// window name is the same, so the existing SubSession is reused. In a new tab, a
		// fresh SubSession is created. This mirrors the traditional layout system's
		// ContentHandlersRegistry.startLogin() but without the SubsessionHandler /
		// MainLayout setup that is specific to the traditional layout engine.
		TLSubSessionContext subSession = ensureSubSession(request, windowName);
		applyRequestedLanguage(request, subSession);

		// A logout initiated from the React UI swaps the underlying session here, on the reload
		// request, rather than inside the command pipeline (see PendingSessionAction). This runs
		// after the subsession context is installed, because the logout event fired by
		// invalidateSession opens a knowledge-base transaction that requires a valid session
		// context.
		if (PendingSessionAction.apply(request, response)) {
			return;
		}

		String address;
		if (forwarded != null) {
			address = forwarded.address();
			// Not sendError(): the container would answer with its error page instead of the view.
			response.setStatus(forwarded.status());
		} else {
			address = requestedAddress(request);
		}

		// Rendering the page attaches the window's tree, and that changes the display like any
		// command does - on a reload, while the report of the page just unloaded detaches the same
		// tree. The trees are therefore only touched within an interaction.
		try (Interaction interaction = windowRegistry.beginInteraction()) {
			// The page sees the current state of the knowledge base, including the commits other
			// threads made since the window's last request: the session revision of a window that
			// exists already only advances when its model events are synthesized, and a reloaded page
			// renders the control tree the window keeps.
			windowRegistry.synthesizeModelEvents(windowName);

			displayWindow(request, response, subSession, windowRegistry, windowName, address);

			// The client of the rendered page connects within seconds. One that never does - the tab
			// was closed while the page loaded - leaves a window that is torn down like one whose
			// client went away, which is what the heartbeat started here checks.
			SSEUpdateQueue sseQueue = windowRegistry.getQueue(windowName);
			TLSessionContext sessionContext = TLContextManager.getSession();
			if (sseQueue != null && sessionContext != null) {
				sseQueue.setWindowContext(windowName, sessionContext, windowRegistry);
				sseQueue.expectClient(System.currentTimeMillis());
			}
		}
	}

	/**
	 * The address of the page the given request asks for: the one its URL names, or the start page
	 * of the user where it names none.
	 *
	 * @return The address - see {@link #pageAddress(String, String)}; {@code null} where neither the
	 *         URL nor the user name a page.
	 */
	private static String requestedAddress(HttpServletRequest request) {
		String address = pageAddress(rawPathInfo(request), request.getQueryString());
		if (address == null) {
			// Entered without naming a page, so the user's own choice of where to begin applies.
			// A URL that does name one - a route, or the view file of an entry point - asks for that
			// page and is never overridden.
			return startPage();
		}
		return address;
	}

	/**
	 * Renders the page of the given window, reusing the control tree it already holds where possible.
	 *
	 * <p>
	 * Called within an {@link Interaction} of the given registry.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the window, installed on the current thread.
	 * @param windowRegistry
	 *        The registry of the session's windows.
	 * @param windowName
	 *        The name of the window whose page is requested.
	 * @param address
	 *        The URL requested for the window, as the client shows it: the view file naming the page
	 *        if any, the route inside it and the query, without leading slash; {@code null} where it
	 *        names no page.
	 */
	private void displayWindow(HttpServletRequest request, HttpServletResponse response,
			TLSubSessionContext subSession, ReactWindowRegistry windowRegistry, String windowName,
			String address) throws IOException {
		PageAddress page = PageAddress.parse(address);
		// A page forwarded to from another servlet is shown under that servlet's URL.
		boolean fixedUrl = forwardedView(request) != null;
		SSEUpdateQueue sseQueue = windowRegistry.getOrCreateQueue(windowName);
		// The page rendered now replaces the one the window displayed: the previous page's stream and
		// poll end, and what is enqueued from here on waits for this page's client.
		sseQueue.beginPage();
		// Every window is represented by an entry, an ordinary browser tab as well: it holds the tree
		// the window displays, which the registry detaches when the page is unloaded and disposes when
		// the window is torn down.
		WindowEntry windowEntry = windowRegistry.getOrCreateWindow(windowName);
		windowEntry.markConnected();

		// A reload renders the tree the window still holds instead of replacing it: everything the tree
		// holds - a table's selection, its scroll position and expansion, the input of a form, the
		// position of a pager - is state the user produced, and a rebuild throws all of it away. Only a
		// window that asks to be rebuilt is an exception: what its tree was built from is gone or
		// outdated, so the tree goes with it.
		ReactControl displayed = windowEntry.getRootControl();
		boolean rebuildRequested = windowEntry.isRebuildRequested();
		RenderedView rendered = RenderedView.lookup(subSession);
		// A rebuild for other regional settings waits while the page shows running work, whose progress
		// and result would be lost with it.
		boolean workShown = displayed != null && rendered != null && windowEntry.isWorkRunning();
		if (workShown) {
			rendered.settings().applyTo(subSession);
		} else if (rebuildRequested) {
			adoptUserSettings(subSession, windowEntry);
		}
		boolean reusable = displayed != null && (workShown || !rebuildRequested);

		// Reuse is correct only for the same view with the same regional settings for the same user.
		RegionalSettings settings = currentSettings();
		Person user = subSession == null ? null : subSession.getPerson();

		// A programmatically opened window brings its own control provider instead of a view file.
		ReactControlProvider controlProvider = windowEntry.getControlProvider();
		if (controlProvider != null) {
			// The provider and the model of a window never change, so there is no view to compare.
			if (reusable && (rendered == null || rendered.matches(null, null, settings, user))) {
				if (workShown) {
					windowEntry.postponeRebuild();
				}
				renderAgain(request, response, displayed, sseQueue, "", page.route(), false, fixedUrl,
					address);
				return;
			}
			if (workShown) {
				adoptUserSettings(subSession, windowEntry);
				settings = currentSettings();
			}
			if (keepUnsaved(request, response, subSession, windowEntry, rendered, user, address)) {
				return;
			}
			if (displayed != null) {
				// The old tree is never rendered again, so release the model listeners its controls
				// hold.
				disposeReplaced(displayed, windowName);
			}

			ReactContext baseContext = new DefaultReactContext(
				request.getContextPath(), windowName, sseQueue, windowRegistry);
			// The window displays what its provider creates, not a view a URL may name: only the route
			// is taken up.
			wireRouteManager(baseContext, sseQueue, "", page.route(), false, fixedUrl);
			ReactSnackbarControl snackbar = createWindowSnackbar(baseContext);
			// The window's overlays report the results of their commands - a menu selection, say - to
			// the window snackbar.
			ReactContext reportingContext = withWindowErrorSink(baseContext, snackbar);
			ReactMenuControl menu = createWindowMenu(reportingContext);
			ReactDialogManagerControl dialogs = new ReactDialogManagerControl(reportingContext);
			ReactContext displayContext = withWindowContextMenu(reportingContext, createWindowMenuOpener(menu));
			ReactControl content = controlProvider.createControl(
				displayContext, windowEntry.getModel());
			ReactControl rootControl =
				new ReactStackControl(displayContext, List.of(content, snackbar, menu, dialogs));
			windowEntry.setRootControl(rootControl);
			sseQueue.setRootControl(rootControl);
			RenderedView.store(subSession, new RenderedView(null, null, settings, user, dirtyChannel(content)));
			renderPage(request, response, rootControl, displayContext, address, false, null);
			return;
		}

		ViewConfig viewConfig = ApplicationConfig.getInstance().getConfig(ViewConfig.class);
		// Which account the session belongs to decides what is displayed, so it is read where the
		// session context is installed and handed to the decision as a value.
		boolean anonymous = TLContext.isAnonymous();
		String viewFile = page.decodedViewFile();
		ViewResolution resolution = resolveNamedView(viewConfig, viewFile, anonymous);
		String viewPath = resolution.viewPath();
		boolean loginView = resolution.loginView();
		// The parameters of a forwarded page reach it as the query of its URL, which a held URL would
		// withhold from the display.
		boolean holdUrl = resolution.holdsUrl() && !fixedUrl;
		if (viewPath == null) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "No such entry point.");
			return;
		}

		String pagePath;
		String url;
		if (loginView) {
			// The login view stands in for the page the URL names: the URL is held as the client
			// shows it, view file included, so that the page reloaded after the login is the one the
			// visitor asked for.
			pagePath = "";
			url = address;
		} else if (viewFile == null || isDefaultView(viewConfig, viewFile)) {
			// The default view is addressed by its routes alone, also where the URL names its file:
			// the address bar is corrected to that form by what the display reports.
			pagePath = "";
			url = page.route();
		} else {
			// In the form the client shows and sends the URLs of the page, which is what the page
			// path has to lead.
			pagePath = page.viewFile();
			url = address;
		}

		ViewElement view;
		try {
			view = ViewLoader.getOrLoadView(viewPath);
		} catch (ConfigurationException ex) {
			Logger.error("Failed to load view: " + viewPath, ex, ViewServlet.class);
			response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
				"Failed to load view: " + ex.getMessage());
			return;
		}

		if (reusable && rendered != null && rendered.matches(viewPath, view, settings, user)) {
			if (workShown) {
				windowEntry.postponeRebuild();
			}
			renderAgain(request, response, displayed, sseQueue, pagePath, url, holdUrl, fixedUrl, address);
			return;
		}
		if (workShown) {
			// The page showing the work is left for another one.
			adoptUserSettings(subSession, windowEntry);
			settings = currentSettings();
		}
		if (keepUnsaved(request, response, subSession, windowEntry, rendered, user, address)) {
			return;
		}
		if (displayed != null) {
			// Another view, a view file edited in the meantime, a language or a user the tree was not
			// built for, or a rebuild asked for because what the tree was built from is gone: the old tree is
			// never rendered again, so release the model listeners its controls hold.
			disposeReplaced(displayed, windowName);
		}

		ReactContext baseContext = new DefaultReactContext(
			request.getContextPath(), windowName, sseQueue, windowRegistry);
		wireRouteManager(baseContext, sseQueue, pagePath, url, holdUrl, fixedUrl);
		ReactSnackbarControl snackbar = createWindowSnackbar(baseContext);
		// The window's overlays report the results of their commands - a menu selection, say - to
		// the window snackbar.
		ReactContext reportingContext = withWindowErrorSink(baseContext, snackbar);
		ReactMenuControl menu = createWindowMenu(reportingContext);
		ReactDialogManagerControl dialogs = new ReactDialogManagerControl(reportingContext);
		ReactContext displayContext = withWindowContextMenu(reportingContext, createWindowMenuOpener(menu));
		ViewContext viewContext = new DefaultViewContext(displayContext, viewPath);

		ViewUnitControl content = ViewUnitControl.forView(viewContext, viewPath, view);
		ReactControl rootControl =
			new ReactStackControl(displayContext, List.of(content, snackbar, menu, dialogs));
		sseQueue.setRootControl(rootControl);
		windowEntry.setRootControl(rootControl);
		RenderedView.store(subSession,
			new RenderedView(viewPath, view, settings, user, viewContext.getDirtyChannel()));

		renderPage(request, response, rootControl, displayContext, address, false, null);
	}

	/**
	 * Lets the given window, about to be built anew, take the {@link RegionalSettings} its user has in
	 * this session.
	 *
	 * <p>
	 * A window kept because of unsaved changes goes on with its former settings, see
	 * {@link #keepUnsaved}. It takes the current ones when it is built anew.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the window, {@code null} if there is no session.
	 */
	private static void adoptUserSettings(TLSubSessionContext subSession, WindowEntry windowEntry) {
		windowEntry.beginRebuild();
		if (subSession == null || subSession.getPerson() == null) {
			return;
		}
		RegionalSettings.of(subSession.getSessionContext(), subSession.getPerson()).applyTo(subSession);
	}

	/**
	 * The settings the current request renders with.
	 */
	private static RegionalSettings currentSettings() {
		return new RegionalSettings(Resources.getCurrentLocale(), ThreadContext.getTimeZone());
	}

	/**
	 * The channel to which the forms of the given window content report their unsaved changes,
	 * {@code null} if the content is not built from a view.
	 */
	private static DirtyChannel dirtyChannel(ReactControl content) {
		return content.getReactContext() instanceof ViewContext context ? context.getDirtyChannel() : null;
	}

	/**
	 * Keeps the page of a window whose tree is to be replaced while the tree holds unsaved changes
	 * the user has not decided about.
	 *
	 * <p>
	 * The page is rendered again with the regional settings it was built with, and so is everything the
	 * window displays until its tree is replaced.
	 * </p>
	 *
	 * @param rendered
	 *        What the window displays, {@code null} for nothing.
	 * @param user
	 *        The user the request renders for.
	 * @return Whether the request has been answered with the page that is kept.
	 *
	 * @see #renderKept(HttpServletRequest, HttpServletResponse, ReactControl, SSEUpdateQueue, String, ChannelVetoException)
	 */
	private boolean keepUnsaved(HttpServletRequest request, HttpServletResponse response,
			TLSubSessionContext subSession, WindowEntry windowEntry, RenderedView rendered, Person user,
			String address) throws IOException {
		ReactControl displayed = windowEntry.getRootControl();
		if (displayed == null || rendered == null) {
			return false;
		}
		SSEUpdateQueue sseQueue = windowEntry.getQueue();
		List<StateHandler> unsaved =
			rendered.unsavedChangesLost(windowEntry.isUnsavedDiscarded(), user, sseQueue.getDialogManager());
		if (unsaved.isEmpty()) {
			return false;
		}
		Logger.info("Page load refused by unsaved changes of the displayed view for url '" + address + "'.",
			ViewServlet.class);
		rendered.settings().applyTo(subSession);
		ChannelVetoException refusal = new ChannelVetoException(unsaved, () -> {
			// The client loads the page again once the user has decided, see renderPage().
		});
		renderKept(request, response, displayed, sseQueue, address, refusal);
		return true;
	}

	/**
	 * Disposes the tree the given window displayed before. A failure is logged and does not keep the
	 * page replacing the tree from being rendered.
	 */
	private static void disposeReplaced(ReactControl displayed, String windowName) {
		try {
			displayed.cleanupTree();
		} catch (RuntimeException | Error ex) {
			Logger.error("Failed to dispose the replaced content of window '" + windowName + "'.", ex,
				ViewServlet.class);
		}
	}

	/**
	 * Renders a control tree the browser tab already holds into a freshly loaded page.
	 *
	 * <p>
	 * The rendered output carries the full state of every control and reuses their IDs, so the new
	 * client addresses the same controls as the old one. The events queued for the previous client
	 * are dropped already ({@link SSEUpdateQueue#beginPage()}): they describe steps towards a state
	 * the rendering below contains.
	 * </p>
	 *
	 * @param pagePath
	 *        The page path of the displayed page - see
	 *        {@link #wireRouteManager(ReactContext, SSEUpdateQueue, String, String, boolean, boolean)}.
	 * @param url
	 *        The URL requested, adopted by the tree while it is rendered (a deep link entered in an
	 *        existing tab).
	 * @param holdUrl
	 *        Whether the page keeps the requested URL instead of taking it up - the login view, and
	 *        an entry point that {@link ViewConfig.EntryPoint#isHoldUrl() holds its URL}. See
	 *        {@link #wireRouteManager(ReactContext, SSEUpdateQueue, String, String, boolean, boolean)}.
	 * @param fixedUrl
	 *        Whether the page is shown under a URL that is not its own - see
	 *        {@link #wireRouteManager(ReactContext, SSEUpdateQueue, String, String, boolean, boolean)}.
	 * @param address
	 *        The URL requested for the window, as the client shows it - see
	 *        {@link #renderPage(HttpServletRequest, HttpServletResponse, ReactControl, ReactContext, String, boolean, ChannelVetoException)}.
	 */
	private void renderAgain(HttpServletRequest request, HttpServletResponse response,
			ReactControl rootControl, SSEUpdateQueue sseQueue, String pagePath, String url,
			boolean holdUrl, boolean fixedUrl, String address) throws IOException {
		ReactContext context = rootControl.getReactContext();

		// Decided against the URL the tree shows, before the requested one is handed to it.
		RouteManager routeManager = context.getRouteManager();
		boolean leavesPage =
			routeManager != null && RefusedNavigation.leavesPage(routeManager, url == null ? "" : url);

		sseQueue.setRootControl(rootControl);
		wireRouteManager(context, sseQueue, pagePath, url, holdUrl, fixedUrl);

		renderPage(request, response, rootControl, context, address, leavesPage, null);
	}

	/**
	 * Renders a control tree the browser tab already holds into a freshly loaded page, although the
	 * page asks for a tree of its own.
	 *
	 * <p>
	 * The tree no longer fits the request - another view file is asked for, the view file was edited
	 * or the language changed - but it holds unsaved changes, which replacing it would throw away.
	 * The page is kept as it is, under the address it was shown with, and the user is asked about the
	 * changes; once they decided, the client loads the requested address again, which then replaces
	 * the tree.
	 * </p>
	 *
	 * @param unsaved
	 *        The refusal naming the unsaved changes, see
	 *        {@link RenderedView#unsavedChangesLost(boolean, Person, com.top_logic.layout.react.control.overlay.DialogManager)}.
	 */
	private void renderKept(HttpServletRequest request, HttpServletResponse response,
			ReactControl rootControl, SSEUpdateQueue sseQueue, String address, ChannelVetoException unsaved)
			throws IOException {
		ReactContext context = rootControl.getReactContext();

		sseQueue.setRootControl(rootControl);
		RouteManager routeManager = context.getRouteManager();
		if (routeManager != null) {
			sseQueue.setRouteManager(routeManager);
		}

		renderPage(request, response, rootControl, context, address, false, unsaved);
	}

	/**
	 * The title the pages of the given window are named after, following the label of the
	 * displayed page in the title of the browser tab.
	 *
	 * <p>
	 * A window opened with a {@link WindowOptions#getTitleKey() title} of its own - a help window, a
	 * tool side-window - is that title; any other window is the application.
	 * </p>
	 */
	private static ResKey applicationTitle(ReactContext context) {
		ReactWindowRegistry registry = context.getWindowRegistry();
		WindowEntry window = registry == null ? null : registry.getWindow(context.getWindowName());
		ResKey title = window == null ? null : window.getOptions().getTitleKey();
		return title == null ? com.top_logic.layout.I18NConstants.APPLICATION_TITLE : title;
	}

	/**
	 * Creates the window-level snackbar that renders error and info notifications in windows whose
	 * view does not embed an app shell (which carries its own snackbar), e.g. tool side-windows.
	 */
	private static ReactSnackbarControl createWindowSnackbar(ReactContext context) {
		return new ReactSnackbarControl(context, "", ReactSnackbarControl.Variant.SUCCESS, () -> {
			// No dismiss handling needed.
		});
	}

	/**
	 * Derives a context whose {@link ReactContext#getErrorSink()} routes to the window snackbar, so
	 * command errors and action feedback are user-visible in every view window.
	 */
	/**
	 * Whether the window of the given context goes away with the window that opened it.
	 */
	private static boolean closesWithOpener(ReactContext context) {
		ReactWindowRegistry registry = context.getWindowRegistry();
		WindowEntry window = registry == null ? null : registry.getWindow(context.getWindowName());
		return window != null && window.getOptions().isCloseWithOpener();
	}

	private static ReactContext withWindowErrorSink(ReactContext context, ReactSnackbarControl snackbar) {
		ErrorSink errorSink = snackbar.asErrorSink();
		return new ForwardingReactContext(context) {
			@Override
			public ErrorSink getErrorSink() {
				return errorSink;
			}
		};
	}

	/**
	 * Creates the context menu overlay of the browser window, serving every view it displays.
	 *
	 * <p>
	 * A {@link ReactMenuControl} positions itself at viewport coordinates, so exactly one overlay per
	 * browser window is required. The control must be part of the window's root control tree to be
	 * rendered; see {@link #withWindowContextMenu(ReactContext, ContextMenuOpener)} for publishing the
	 * matching {@link ContextMenuOpener} to the view.
	 * </p>
	 */
	private static ReactMenuControl createWindowMenu(ReactContext context) {
		return new ReactMenuControl(context, null, List.of(),
			// The select handler is installed per open() by the ContextMenuOpener.
			itemId -> {},
			() -> {
				// The close handler is installed per open() by the ContextMenuOpener.
			});
	}

	/**
	 * Creates the {@link ContextMenuOpener} rendering into the given window menu overlay.
	 */
	private static ContextMenuOpener createWindowMenuOpener(ReactMenuControl menu) {
		return new ContextMenuOpener(new ContextMenuOpener.MenuRenderer() {
			@Override
			public void show(int x, int y, List<ReactMenuControl.MenuEntry> items,
					Consumer<String> selectHandler, Runnable closeHandler) {
				menu.updateItems(items);
				menu.setSelectHandler(selectHandler);
				menu.setCloseHandler(closeHandler);
				menu.open(x, y);
			}

			@Override
			public void show(String anchorId, List<ReactMenuControl.MenuEntry> items,
					Consumer<String> selectHandler, Runnable closeHandler) {
				menu.updateItems(items);
				menu.setSelectHandler(selectHandler);
				menu.setCloseHandler(closeHandler);
				menu.setAnchorId(anchorId);
				menu.open();
			}

			@Override
			public void hide() {
				menu.close();
			}

			@Override
			public void update(List<ReactMenuControl.MenuEntry> items) {
				menu.updateItems(items);
			}
		});
	}

	/**
	 * Derives a context whose {@link ReactContext#getContextMenuOpener()} is the window-level opener,
	 * so any view the window displays can open a context menu.
	 */
	private static ReactContext withWindowContextMenu(ReactContext context, ContextMenuOpener opener) {
		ReactContext result = new ForwardingReactContext(context) {
			@Override
			public ContextMenuOpener getContextMenuOpener() {
				return opener;
			}
		};
		opener.bindReactContext(() -> result);
		return result;
	}

	/**
	 * Creates a new {@link TLSubSessionContext} for the given window name, or reuses the existing
	 * one (e.g. on page reload).
	 *
	 * <p>
	 * The SubSession is stored in the {@link TLSessionContext} under the window name so that
	 * {@link com.top_logic.layout.react.servlet.ReactServlet} can look it up when handling
	 * subsequent commands and uploads.
	 * </p>
	 */
	private TLSubSessionContext ensureSubSession(HttpServletRequest request, String windowName) {
		TLSessionContext sessionContext = TLContextManager.getSession();
		if (sessionContext == null) {
			return null;
		}

		TLSubSessionContext subSession = sessionContext.getSubSession(windowName);
		if (subSession == null) {
			subSession = (TLSubSessionContext) ThreadContextManager.getManager().newSubSessionContext();
			subSession.setSessionContext(sessionContext);
			subSession = sessionContext.setIfAbsent(windowName, subSession);
			subSession.setPerson(sessionContext.getOriginalUser());
			HistoryUtils.moveToCurrentRevision(subSession);
		}

		// Install on the current thread so that TLContext.getContext() is available during
		// view rendering (e.g. for locale resolution).
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext(request);
		displayContext.installSubSessionContext(subSession);

		return subSession;
	}

	/**
	 * Lets the session and the given window speak the language the request names in its parameter
	 * {@link ContentHandlersRegistry#LANG_PARAMETER}, unless the user has an own one.
	 *
	 * <p>
	 * A request naming no supported language changes nothing.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the window, {@code null} if there is no session.
	 */
	private static void applyRequestedLanguage(HttpServletRequest request, TLSubSessionContext subSession) {
		if (subSession == null) {
			return;
		}
		Locale requested =
			Resources.findSupportedLocale(request.getParameter(ContentHandlersRegistry.LANG_PARAMETER));
		if (requested == null) {
			return;
		}
		TLSessionContext session = subSession.getSessionContext();
		session.setRequestLocale(requested);
		// A window that exists already has been given its language when it was created.
		subSession.setCurrentLocale(session.getLocale(subSession.getPerson()));
	}

	/**
	 * The window name the given value of the query parameter {@link #WINDOW_PARAM} names.
	 *
	 * <p>
	 * Only a name of the form the window names are created in is one, see {@link WindowName}.
	 * </p>
	 *
	 * @param parameter
	 *        The value of {@link #WINDOW_PARAM}, {@code null} for a request without the parameter.
	 * @return The window name, or {@code null} where the value is no window name.
	 */
	public static String windowName(String parameter) {
		if (!WindowName.isValid(parameter)) {
			return null;
		}
		return parameter;
	}

	/**
	 * The address of the page a URL names: its path below the servlet, followed by its query
	 * without the {@link #WINDOW_PARAM}.
	 *
	 * <p>
	 * For the path {@code /property/42}, returns {@code "property/42"}, for
	 * {@code /demo/x.view.xml/property/42} {@code "demo/x.view.xml/property/42"} - the form in which
	 * the client shows the URL, and which {@link PageAddress#parse(String)} splits into the view file
	 * and the route inside it. A URL naming a view file names a page, even with an empty route: it
	 * asks for the view it names rather than for the page the user last chose.
	 * </p>
	 *
	 * <p>
	 * The query belongs to the route: it carries the values that refine what the named page shows -
	 * a filter term, a sorting - and the display takes them up together with the path. It stays raw,
	 * because a query travels percent-encoded and the routing decodes it.
	 * </p>
	 *
	 * @param pathInfo
	 *        The path below the servlet, with its segments percent-encoded - see
	 *        {@link #rawPathInfo(HttpServletRequest)}; {@code null} for none.
	 * @param query
	 *        The raw query string of the URL, {@code null} for none.
	 * @return The address without leading slash, or {@code null} where the URL names no page at all.
	 */
	public static String pageAddress(String pathInfo, String query) {
		if (pathInfo == null) {
			return null;
		}
		String address = pathInfo.startsWith("/") ? pathInfo.substring(1) : pathInfo;
		if (address.isEmpty()) {
			return null;
		}
		String routeQuery = withoutWindowParam(query);
		if (routeQuery.isEmpty()) {
			return address;
		}
		return address + QUERY_START + routeQuery;
	}

	/**
	 * The given raw query string without the parameter {@link #WINDOW_PARAM}, which names the
	 * browser tab rather than something of the page.
	 *
	 * @param query
	 *        The raw query string, {@code null} for none.
	 * @return The remaining parameters in their order and raw form; empty for none.
	 */
	private static String withoutWindowParam(String query) {
		if (query == null || query.isEmpty()) {
			return "";
		}
		StringBuilder result = new StringBuilder();
		for (String parameter : query.split(String.valueOf(QUERY_SEPARATOR))) {
			if (parameter.isEmpty()) {
				continue;
			}
			int nameEnd = parameter.indexOf(QUERY_ASSIGN);
			String name = nameEnd < 0 ? parameter : parameter.substring(0, nameEnd);
			if (name.equals(WINDOW_PARAM)) {
				continue;
			}
			if (result.length() > 0) {
				result.append(QUERY_SEPARATOR);
			}
			result.append(parameter);
		}
		return result.toString();
	}

	/**
	 * The address of the page the current user starts on, or {@code null} where they have chosen
	 * none.
	 *
	 * <p>
	 * A start page is the URL of a page the user displayed, view file included. A start page naming
	 * a view the application no longer offers as an entry point is no page to begin on, and the
	 * application is entered as if none were chosen.
	 * </p>
	 *
	 * @see StartPage
	 */
	private static String startPage() {
		String stored = StartPage.get();
		if (stored == null) {
			return null;
		}
		String viewFile = PageAddress.parse(stored).decodedViewFile();
		ViewConfig config = ApplicationConfig.getInstance().getConfig(ViewConfig.class);
		if (viewFile != null && !isEntryPoint(config, viewFile)) {
			return null;
		}
		return stored;
	}

	/**
	 * The path below the servlet in the form the browser requested it, with the percent-encoding of
	 * its segments intact.
	 *
	 * <p>
	 * A route carries values whose characters have a meaning in a URL, a slash above all, so the
	 * route is read in encoded form: the segments of the request URI are the ones the route pattern
	 * matches, and only the value a parameter captures is decoded.
	 * {@link HttpServletRequest#getPathInfo()} delivers the path already decoded by the servlet
	 * container, where such a value is indistinguishable from the segments around it - and where the
	 * URL a back navigation sends as a {@code navigateToRoute} command, which is the encoded one,
	 * would resolve differently than the same URL entered into the address bar.
	 * </p>
	 *
	 * @param request
	 *        The request being served.
	 * @return The path below the context and servlet path, starting with a slash, or {@code null}
	 *         for a request that names none.
	 */
	private static String rawPathInfo(HttpServletRequest request) {
		String uri = request.getRequestURI();
		String servletUrl = request.getContextPath() + request.getServletPath();
		if (!uri.startsWith(servletUrl)) {
			// The context or servlet path itself is encoded in the URI, so the path below it cannot
			// be cut off by length. Such an application has no place to put an encoded route.
			return request.getPathInfo();
		}
		String pathInfo = uri.substring(servletUrl.length());
		return pathInfo.isEmpty() ? null : pathInfo;
	}

	@Override
	protected String getEntryPage(HttpServletRequest request) {
		return requestedPage(request.getRequestURI(), request.getContextPath());
	}

	/**
	 * The page the given request URI names, relative to the context.
	 *
	 * <p>
	 * A request that arrives without a session is answered with a redirect to this page once the
	 * session exists, so that the URL a user asked for is the one they get. The segments keep the
	 * percent-encoding the browser sent them with, for the reason
	 * {@link #rawPathInfo(HttpServletRequest)} describes; the query string is not part of the page
	 * and is appended by {@link #createRedirectURL(String, HttpServletRequest)}.
	 * </p>
	 *
	 * @param requestURI
	 *        The URI of the request, as {@link HttpServletRequest#getRequestURI()} reports it:
	 *        beginning with the context path and encoded.
	 * @param contextPath
	 *        The context path of the application, as
	 *        {@link HttpServletRequest#getContextPath()} reports it: empty for an application
	 *        deployed at the root.
	 * @return The requested page, starting with a slash and relative to the context.
	 */
	public static String requestedPage(String requestURI, String contextPath) {
		if (!requestURI.startsWith(contextPath)) {
			// The context path is encoded in the URI, so the path below it cannot be cut off by
			// length. Such an application enters its view UI at the root of the servlet.
			return ROOT_PATH;
		}
		String page = requestURI.substring(contextPath.length());
		return page.isEmpty() ? ROOT_PATH : page;
	}

	/**
	 * Writes the {@link #BUSY_DELAY_ATTR} of the page body, while its begin tag is open.
	 *
	 * @param out
	 *        The writer of the page, within the begin tag of the body.
	 * @param config
	 *        The configuration naming the {@link ViewConfig#getBusyDelay() delay}.
	 */
	public static void writeBusyDelay(TagWriter out, ViewConfig config) {
		out.writeAttribute(BUSY_DELAY_ATTR, config.getBusyDelay());
	}

	/**
	 * Wires the {@link RouteManager} from the given context to the SSE queue.
	 *
	 * <p>
	 * Hands the route manager the page path and the URL the loaded page displays (for deep-link
	 * resolution) and installs a URL change handler that pushes {@link RouteChangeEvent}s via SSE.
	 * Also stores the route manager on the SSE queue so that
	 * {@link com.top_logic.layout.react.servlet.ReactServlet} can look it up for handling
	 * {@code navigateToRoute} commands.
	 * </p>
	 *
	 * @param pagePath
	 *        The view file of an entry point that is not the default view, which every URL of the
	 *        page starts with - see {@link RouteManager#setPagePath(String)}; empty for the default
	 *        view.
	 * @param url
	 *        The URL to take up, starting with the page path; {@code null} for none.
	 * @param holdUrl
	 *        Whether the page takes the URL up not at all, but {@link RouteManager#holdUrl(String)
	 *        holds} it. The login view is not the page the URL addresses, and an entry point that
	 *        {@link ViewConfig.EntryPoint#isHoldUrl() holds its URL} carries what it is about in its
	 *        address: both keep the address that was asked for.
	 * @param fixedUrl
	 *        Whether the page is shown under a URL that is not its own, because another servlet
	 *        {@link #forwardToView(HttpServletRequest, HttpServletResponse, String, int, Map)
	 *        forwarded} to it: the URL is taken up, but no change of the display is reported to the
	 *        client, whose address bar keeps the URL of that servlet.
	 */
	private void wireRouteManager(ReactContext context, SSEUpdateQueue sseQueue, String pagePath,
			String url, boolean holdUrl, boolean fixedUrl) {
		RouteManager routeManager = context.getRouteManager();
		if (routeManager == null) {
			return;
		}

		routeManager.setPagePath(pagePath);
		String requestedRoute = url == null ? "" : url;
		if (holdUrl) {
			routeManager.holdUrl(requestedRoute);
		} else {
			// Unconditionally, an empty route included: a freshly loaded page displays what its URL
			// says, which for a bare view is nothing - and the address bar has to be completed from
			// the display rather than left describing less than it shows.
			routeManager.adoptUrl(requestedRoute);
		}

		routeManager.setApplicationTitle(applicationTitle(context));
		if (fixedUrl) {
			routeManager.setUrlChangeHandler(null);
		} else {
			routeManager.setUrlChangeHandler((changedUrl, title, replace) -> {
				RouteChangeEvent event = RouteChangeEvent.create()
					.setUrl(changedUrl)
					.setTitle(title)
					.setReplace(replace);
				sseQueue.enqueue(event);
			});
		}

		sseQueue.setRouteManager(routeManager);
	}

	/**
	 * The view a request is answered with.
	 *
	 * <p>
	 * Which view is displayed and whether that view is the application's login view are one
	 * decision, made by {@link ViewServlet#resolveView(ViewConfig, String, boolean)}: the login
	 * view stands in for the page the URL names, while every other view <em>is</em> that page.
	 * The login view, and an entry point declared {@link ViewConfig.EntryPoint#isHoldUrl() to hold
	 * its URL}, keep the requested URL ({@link #holdsUrl()}); every other URL is
	 * {@link RouteManager#adoptUrl(String) adopted}.
	 * </p>
	 *
	 * @param viewPath
	 *        The path of the view file to load, below {@link ViewLoader#VIEW_BASE_PATH}, or
	 *        {@code null} where the URL names a view that is no entry point.
	 * @param loginView
	 *        Whether the displayed view is the {@link ViewConfig#getLoginView() login view} shown
	 *        in place of the page the URL names.
	 * @param holdsUrl
	 *        Whether the page keeps the URL it was requested with instead of taking it up: the login
	 *        view, which is not the page the URL addresses, and an entry point that
	 *        {@link ViewConfig.EntryPoint#isHoldUrl() holds its URL}.
	 */
	public record ViewResolution(String viewPath, boolean loginView, boolean holdsUrl) {
		// Pure result of the resolution.
	}

	/**
	 * Resolves the view a request displays from its path info.
	 *
	 * <p>
	 * A path that starts with a view file names that view. A path that does not name a view file is
	 * a route path handled by the {@link RouteManager}, so the default view is loaded and the route
	 * resolved inside it.
	 * </p>
	 *
	 * <p>
	 * A named view is loaded only where the application declares it as an entry point: the
	 * {@link ViewConfig#getDefaultView()} or one of the {@link ViewConfig#getEntryPoints()}. Every
	 * other view file is a fragment of a display, which the view enclosing it supplies with the
	 * channels it reads, and naming it here is refused.
	 * </p>
	 *
	 * <p>
	 * A session that belongs to no account sees the {@link ViewConfig#getLoginView() login view} of
	 * an application that has one, whatever the URL names: a route, the default view, an entry
	 * point, or a view that is none - the visitor is shown the login and nothing else. What the URL
	 * names is not lost with it, because the route is held while the login view is displayed. An
	 * entry point marked {@link ViewConfig.EntryPoint#isAnonymous() anonymous} is shown to such a
	 * session as the page it is, because it is written for a visitor without an account.
	 * </p>
	 *
	 * @param config
	 *        The application's view configuration, naming the views a URL may load.
	 * @param pathInfo
	 *        The path below the servlet, decoded as {@link HttpServletRequest#getPathInfo()}
	 *        delivers it; {@code null} for none.
	 * @param anonymous
	 *        Whether the session belongs to no account.
	 * @return What the request displays - see {@link ViewResolution}.
	 */
	public static ViewResolution resolveView(ViewConfig config, String pathInfo, boolean anonymous) {
		return resolveNamedView(config, namedView(pathInfo), anonymous);
	}

	/**
	 * Resolves the view a request displays from the view file its URL names.
	 *
	 * @param namedView
	 *        The view file the URL names, {@code null} where it names none.
	 * @see #resolveView(ViewConfig, String, boolean)
	 */
	private static ViewResolution resolveNamedView(ViewConfig config, String namedView, boolean anonymous) {
		if (anonymous && hasLoginView(config) && !isAnonymousEntryPoint(config, namedView)) {
			return new ViewResolution(config.getLoginView().fullPath(), true, true);
		}
		if (namedView == null) {
			return new ViewResolution(config.getDefaultView().fullPath(), false, false);
		}
		if (!isEntryPoint(config, namedView)) {
			return new ViewResolution(null, false, false);
		}
		ViewConfig.EntryPoint entryPoint = entryPoint(config, namedView);
		return new ViewResolution(ViewLoader.VIEW_BASE_PATH + namedView, false,
			entryPoint != null && entryPoint.isHoldUrl());
	}

	/**
	 * The view file the given path names, or {@code null} where it names none.
	 *
	 * <p>
	 * The path names a view where it starts with a view file - see
	 * {@link PageAddress#parse(String)}. Everything else is a route path handled by the
	 * {@link RouteManager} inside the default view.
	 * </p>
	 *
	 * @param pathInfo
	 *        The path below the servlet, e.g. {@code /}, {@code /app.view.xml},
	 *        {@code /demo/x.view.xml/a/b} or {@code /config-editor}; {@code null} for none.
	 */
	private static String namedView(String pathInfo) {
		if (pathInfo == null) {
			return null;
		}
		String path = pathInfo.startsWith("/") ? pathInfo.substring(1) : pathInfo;
		return PageAddress.parse(path).viewFile();
	}

	/**
	 * Whether the given view file may be named by a URL: the default view or a registered entry
	 * point.
	 */
	private static boolean isEntryPoint(ViewConfig config, String view) {
		return isDefaultView(config, view) || entryPoint(config, view) != null;
	}

	/**
	 * Whether the given view file is the {@link ViewConfig#getDefaultView() default view}.
	 */
	private static boolean isDefaultView(ViewConfig config, String view) {
		return view.equals(config.getDefaultView().getPath());
	}

	/**
	 * The page and the route inside it that an address of the view application names.
	 *
	 * <p>
	 * An address is the part of a URL after {@link #ROOT_PATH}, as the client shows it. It names a view where it starts with a view file: a path ending in
	 * {@link #VIEW_FILE_SUFFIX}, followed by the end of the address, a {@link #PATH_SEPARATOR} and
	 * the route inside the page, or the query. The view file may consist of several segments.
	 * </p>
	 *
	 * @param viewFile
	 *        The view file the address names, relative to {@link ViewLoader#VIEW_BASE_PATH}, in the
	 *        percent-encoded form of the address, or {@code null} where it names none and the route
	 *        is one of the default view.
	 * @param route
	 *        The route inside the page, without leading slash, with the query; empty for none.
	 */
	public record PageAddress(String viewFile, String route) {

		/**
		 * The {@link #viewFile()} as the configuration names it, its percent-escapes decoded, or
		 * {@code null} where the address names no view file.
		 */
		public String decodedViewFile() {
			return viewFile == null ? null : RouteEncoding.decodeSegment(viewFile);
		}

		/**
		 * Splits the given address into the view file it names and the route behind it.
		 *
		 * @param address
		 *        The address without leading slash, with the query; {@code null} for none.
		 */
		public static PageAddress parse(String address) {
			if (address == null) {
				return new PageAddress(null, "");
			}
			int queryStart = address.indexOf(QUERY_START);
			int pathEnd = queryStart < 0 ? address.length() : queryStart;
			int suffix = address.indexOf(VIEW_FILE_SUFFIX);
			while (suffix >= 0) {
				int fileEnd = suffix + VIEW_FILE_SUFFIX.length();
				if (fileEnd > pathEnd) {
					break;
				}
				if (fileEnd == pathEnd) {
					return new PageAddress(address.substring(0, fileEnd), address.substring(fileEnd));
				}
				if (address.charAt(fileEnd) == PATH_SEPARATOR) {
					return new PageAddress(address.substring(0, fileEnd), address.substring(fileEnd + 1));
				}
				// Only a segment ending in the suffix names a file.
				suffix = address.indexOf(VIEW_FILE_SUFFIX, suffix + 1);
			}
			return new PageAddress(null, address);
		}
	}

	/**
	 * Whether the application answers a session that belongs to no account with a
	 * {@link ViewConfig#getLoginView() login view} instead of showing itself.
	 */
	private static boolean hasLoginView(ViewConfig config) {
		return config.getLoginView() != null;
	}

	/**
	 * Whether the given view file is an entry point a session that belongs to no account is shown.
	 */
	private static boolean isAnonymousEntryPoint(ViewConfig config, String view) {
		if (view == null) {
			return false;
		}
		ViewConfig.EntryPoint entryPoint = entryPoint(config, view);
		return entryPoint != null && entryPoint.isAnonymous();
	}

	/**
	 * The registration of the given view file among the application's entry points, or {@code null}
	 * where it is none.
	 */
	private static ViewConfig.EntryPoint entryPoint(ViewConfig config, String view) {
		for (ViewConfig.EntryPoint entryPoint : config.getEntryPoints()) {
			if (view.equals(entryPoint.getView().getPath())) {
				return entryPoint;
			}
		}
		return null;
	}

	/**
	 * Writes the meta tag naming the {@link LicenseTool#productType() product} that creates the page.
	 */
	private static void writeGenerator(TagWriter out) throws IOException {
		out.beginBeginTag(HTMLConstants.META);
		out.writeAttribute(HTMLConstants.NAME_ATTR, "generator");
		out.writeAttribute(HTMLConstants.CONTENT_ATTR, LicenseTool.productType());
		out.endEmptyTag();
	}

	/**
	 * Serves a small HTML page that checks or creates the browser's {@code window.name} and loads
	 * the requested URL again with the window name as the query parameter {@link #WINDOW_PARAM}.
	 *
	 * <p>
	 * {@code window.name} persists across page reloads (F5) within the same tab, but is empty in
	 * newly opened or duplicated tabs. This ensures that each tab gets a unique window name, while
	 * reloads reuse the existing one. A {@code window.name} another page of the tab left behind is
	 * taken over only where it has the {@link WindowName form of a window name}.
	 * </p>
	 *
	 * <p>
	 * The path, the other query parameters and the fragment of the URL are kept; a
	 * {@link #WINDOW_PARAM} the URL carries already is replaced.
	 * </p>
	 */
	private void writeBootstrapPage(HttpServletRequest request, HttpServletResponse response)
			throws IOException {
		response.setContentType("text/html");
		response.setCharacterEncoding("UTF-8");

		TagWriter out = new TagWriter(response.getWriter());
		out.writeContent(HTMLConstants.DOCTYPE_HTML);
		out.beginBeginTag(HTMLConstants.HTML);
		out.endBeginTag();

		out.beginBeginTag(HTMLConstants.HEAD);
		out.endBeginTag();
		out.beginBeginTag(HTMLConstants.META);
		out.writeAttribute("charset", "UTF-8");
		out.endEmptyTag();
		writeGenerator(out);
		out.endTag(HTMLConstants.HEAD);

		out.beginBeginTag(HTMLConstants.BODY);
		out.endBeginTag();

		out.beginScript();
		out.writeScript("(function() {");
		out.writeScript("var wn = window.name;");
		out.writeScript("if (!new RegExp(");
		out.writeJsString("^(?:" + WindowName.PATTERN.pattern() + ")$");
		out.writeScript(").test(wn)) {");
		out.writeScript("var arr = new Uint8Array(" + WindowName.BYTES + ");");
		out.writeScript("crypto.getRandomValues(arr);");
		out.writeScript("wn = ");
		out.writeJsString(String.valueOf(WindowName.PREFIX));
		out.writeScript(";");
		out.writeScript("for (var i = 0; i < arr.length; i++) {");
		out.writeScript("wn += arr[i].toString(16).padStart(2, '0');");
		out.writeScript("}");
		out.writeScript("window.name = wn;");
		out.writeScript("}");
		out.writeScript("var params = new URLSearchParams(location.search);");
		out.writeScript("params.set(");
		out.writeJsString(WINDOW_PARAM);
		out.writeScript(", wn);");
		// With the origin in front, since a path starting with two slashes alone names another host.
		out.writeScript("window.location.replace(location.origin + location.pathname + '?' + params.toString() + location.hash);");
		out.writeScript("})();");
		out.endScript();

		out.endTag(HTMLConstants.BODY);
		out.endTag(HTMLConstants.HTML);

		out.flushBuffer();
	}

	/**
	 * Renders the HTML page with the root control using the {@link IReactControl#write} path.
	 *
	 * <p>
	 * The page about to be rendered is the displayed one, so its tree is attached first. Rendering
	 * alone would attach each control as it is serialized, which is too late for anything that acts on
	 * a <em>different</em> control when it attaches: a {@code <slot-content>} registers its
	 * contribution with the slot registry, and the {@code <slot>} placeholder it is routed to may
	 * already have been written - the contribution would then reach the client as a patch after the
	 * first paint instead of being part of it.
	 * </p>
	 *
	 * <p>
	 * Attaching here also makes the display state reliable for views nobody else attaches: only a view
	 * rooted in an {@code <app-shell>} attaches itself, so in e.g. a {@code <window>}-rooted login view
	 * everything keyed on being displayed - a form contributing its commands to the enclosing toolbar,
	 * the registration of routing participants - would silently not happen.
	 * </p>
	 *
	 * <p>
	 * A control tree the window holds already may refuse the URL the page is loaded for: a form with
	 * unsaved input vetoes leaving it ({@link ChannelVetoException}). The browser has moved to that
	 * URL before the server answers, so the page that is kept is rendered as it is, marked with the
	 * URL it refuses ({@link #REFUSED_LOAD_ATTR}): the client goes back to the history entry the page
	 * belongs to. Where it knows no such entry, it shows the address of the page in place of the
	 * refused one, which it is told as well ({@link RouteManager#refuseAdoption()}).
	 * Above it, the user is asked about the unsaved changes, and once they have decided about them
	 * the client moves to the refused URL again ({@link RefusedNavigation}). A URL that fails to be
	 * taken up for any other reason keeps the page in the same way, without a question.
	 * </p>
	 *
	 * <p>
	 * A URL that leaves the page the tree shows leaves the dialogs opened on it as well: unsaved
	 * input in one of them refuses the URL like a form of the page does, and once the URL is taken
	 * up, the dialogs are closed. A reload of the URL shown keeps them open and asks nothing.
	 * </p>
	 *
	 * @param address
	 *        The URL requested for the window, as the client shows it: the view file naming the page
	 *        if any, the route inside it and the query, without leading slash; {@code null} where it
	 *        names no page.
	 * @param leavesPage
	 *        Whether the URL {@link RefusedNavigation#leavesPage(RouteManager, String) leaves the
	 *        page} the given tree showed before - never for a tree built for this request.
	 * @param unsaved
	 *        The unsaved changes for which the given tree is kept although the request asks for a
	 *        tree of its own, {@code null} for a tree that is to take up the requested URL. A kept
	 *        tree is rendered under the address it showed, takes up nothing of the requested URL,
	 *        and once the user has decided about the changes, the client loads the requested
	 *        address again.
	 */
	private void renderPage(HttpServletRequest request, HttpServletResponse response,
			ReactControl rootControl, ReactContext context, String address, boolean leavesPage,
			ChannelVetoException unsaved) throws IOException {
		rootControl.attach();

		// The page rendered here is the one the window displays from now on: the unload report of a
		// page it replaces no longer applies to the tree.
		String pageLoad = context.getWindowRegistry().issuePageLoad(context.getWindowName());

		// The display exists now, so it takes up the URL the request carries, in the order in which it
		// composes one. A refusal - unsaved changes in a display the window holds already - is
		// reported here.
		RouteManager routeManager = context.getRouteManager();
		ChannelVetoException veto = unsaved;
		boolean refused = unsaved != null;
		if (routeManager != null && refused) {
			// The client shows the requested address, which the kept tree does not take up: recorded
			// as shown, so that refusing it reports the address of the kept page in its place.
			routeManager.adoptUrl(address == null ? "" : address);
			routeManager.refuseAdoption();
		} else if (routeManager != null) {
			try {
				if (leavesPage) {
					RefusedNavigation.refuseForDialogs(context.getSSEQueue());
				}
				routeManager.resolvePending();
			} catch (ChannelVetoException ex) {
				Logger.info("Page load refused by unsaved changes for url '" + address + "'.",
					ViewServlet.class);
				veto = ex;
				refused = true;
			} catch (RuntimeException ex) {
				Logger.info("Page load failed to take up url '" + address + "': " + CommandErrors.logText(ex),
					ViewServlet.class);
				refused = true;
			}
			if (refused) {
				// The display keeps the page it shows, and the browser, which moved to the refused URL
				// already, is told the address of that page in place of it.
				routeManager.refuseAdoption();
			} else if (leavesPage) {
				// Closed before the page is written, so that it is rendered without them.
				RefusedNavigation.closeDialogs(context.getSSEQueue());
			}
		}

		response.setContentType("text/html");
		response.setCharacterEncoding("UTF-8");

		String contextPath = context.getContextPath();

		TagWriter out = new TagWriter(response.getWriter());

		UIThemeService themes = UIThemeService.getInstance();

		out.writeContent(HTMLConstants.DOCTYPE_HTML);
		out.beginBeginTag(HTMLConstants.HTML);
		// The language the page is actually rendered in, so that assistive technology and the
		// browser's own text handling follow the user's choice.
		out.writeAttribute("lang", Resources.getCurrentLocale().getLanguage());
		// The theme the user has selected. Left out while there is no selection, which is what makes
		// the page follow the operating system's appearance preference.
		String selectedTheme = themes.getSelectedThemeId();
		if (selectedTheme != null) {
			out.writeAttribute(UIThemeService.THEME_ATTRIBUTE, selectedTheme);
			UITheme theme = themes.getTheme(selectedTheme);
			if (theme != null) {
				themes.writeModeAttribute(out, theme);
			}
		}
		// The density the user has selected, whatever the theme: the first paint is dense already, so
		// that nothing jumps once the theme script has run.
		themes.writeDensityAttribute(out);
		// The table view the user has chosen - stripes, column lines - as start values for the tables,
		// which read them from here.
		TableViewPreferences.writeAttributes(out);
		out.endBeginTag();

		out.beginBeginTag(HTMLConstants.HEAD);
		out.endBeginTag();
		out.beginBeginTag(HTMLConstants.META);
		out.writeAttribute("charset", "UTF-8");
		out.endEmptyTag();
		writeGenerator(out);
		ClientResources clientResources = ClientResources.getInstance();
		// The order of the CSS cascade layers, before any style of the page mentions a layer.
		clientResources.writeLayerOrder(out);
		// The theme switch, put into effect before the first paint: a page carrying no theme yet
		// follows the operating system's appearance preference.
		themes.writeThemeScript(out);
		// viewport-fit=cover: on a phone with a notch, the page fills the whole screen instead of
		// leaving empty strips beside it. The stylesheets of the design system keep the text and the
		// controls out of the safe areas (env(safe-area-inset-*)).
		out.beginBeginTag(HTMLConstants.META);
		out.writeAttribute("name", "viewport");
		out.writeAttribute("content", "width=device-width, initial-scale=1.0, viewport-fit=cover");
		out.endEmptyTag();
		out.beginBeginTag(HTMLConstants.TITLE);
		out.endBeginTag();
		// The application title: the page title the display composes is sent once the route of the
		// page is adopted.
		out.writeText(Resources.getInstance().getString(applicationTitle(context)));
		out.endTag(HTMLConstants.TITLE);
		// The application icon: without it the browser asks for /favicon.ico, which an application
		// at the root of the server does not have.
		FaviconTag.write(out, contextPath);
		// Emit the registered client scripts: classic scripts, the import map, then ES module scripts.
		clientResources.writeScriptRefs(out, contextPath);
		// Emit the design tokens of every registered theme as CSS custom properties, each scoped by
		// the theme attribute of <html> naming the theme in effect, in the engine's cascade layer.
		themes.writeThemeStyles(out);
		// Append the React stylesheets (fonts, icons, component CSS), each in its cascade layer.
		clientResources.writeStyleRefs(out, contextPath);
		out.endTag(HTMLConstants.HEAD);

		out.beginBeginTag(HTMLConstants.BODY);
		out.writeAttribute("data-window-name", context.getWindowName());
		out.writeAttribute("data-context-path", context.getContextPath());
		out.writeAttribute(PAGE_LOAD_ATTRIBUTE, pageLoad);
		writeBusyDelay(out, ApplicationConfig.getInstance().getConfig(ViewConfig.class));
		if (forwardedView(request) != null) {
			out.writeAttribute(FIXED_URL_ATTR, true);
		}
		String requestedUrl = address == null ? "" : address;
		if (refused && (leavesPage || unsaved != null)) {
			// A tree built for this request has no page it could go back to.
			out.writeAttribute(REFUSED_LOAD_ATTR, requestedUrl);
		}
		if (closesWithOpener(context)) {
			out.writeAttribute(CLOSE_WITH_OPENER_ATTR, true);
		}
		out.endBeginTag();

		// Delegate rendering to the control itself. ReactControl.write() outputs a
		// declarative div with data-react-module/data-react-state attributes.
		// The static tl-react-bridge script discovers and mounts these elements.
		rootControl.write(out);

		out.endTag(HTMLConstants.BODY);
		out.endTag(HTMLConstants.HTML);

		out.flushBuffer();

		if (veto != null) {
			// Asked once the page that is kept is rendered: the question opens above it, and the
			// refused URL is reached once the user has decided about the unsaved changes.
			SSEEvent resume = RouteResumeEvent.create()
				.setUrl(requestedUrl)
				// The requested page replaces the kept tree once nothing in it is left unsaved.
				.setLoad(unsaved != null);
			RefusedNavigation.askAndResume(context.getSSEQueue(), veto, resume);
		} else if (routeManager != null && !refused) {
			// The display is complete now: whatever the requested URL still names is not part of it.
			routeManager.finishAdoption();
		}
	}

	@Override
	protected void handleNoSession(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		super.handleNoSession(request, response);

		ThreadContext.inSystemContext(TopLogicServlet.class, () -> {
			Person anonymous = PersonManager.getManager().getAnonymous();
			SessionService.getInstance().loginUser(request, response, anonymous);
		});

		if (forwardedView(request) != null) {
			// The page is the answer to this very request: it is served again, now that it belongs
			// to a session, instead of being redirected to.
			service(request, response);
			return;
		}
		redirectToStartPage(request, response);
	}

}
