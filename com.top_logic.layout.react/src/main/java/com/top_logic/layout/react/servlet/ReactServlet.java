/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.base.services.simpleajax.AbstractCssClassUpdate;
import com.top_logic.base.services.simpleajax.ClientAction;
import com.top_logic.base.services.simpleajax.ContentReplacement;
import com.top_logic.base.services.simpleajax.DOMModification;
import com.top_logic.base.services.simpleajax.ElementReplacement;
import com.top_logic.base.services.simpleajax.FragmentInsertion;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.base.services.simpleajax.JSFunctionCall;
import com.top_logic.base.services.simpleajax.PropertyUpdate;
import com.top_logic.base.services.simpleajax.RangeReplacement;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.DirectDownload;
import com.top_logic.basic.io.binary.scan.UploadGuardRequest;
import com.top_logic.basic.io.binary.scan.UploadRejectedException;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.event.infoservice.DefaultInfoServiceItem;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.event.infoservice.InfoServiceXMLStringConverter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DynamicText;
import com.top_logic.layout.UpdateWriter;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.internal.SubsessionWindow;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.TooltipProvider;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ReactCommandAnswer;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadParts;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.metrics.ActionMetrics;
import com.top_logic.layout.react.protocol.RouteRefusal;
import com.top_logic.layout.react.servlet.SSEUpdateQueue.PendingDownload;
import com.top_logic.layout.servlet.ContentDelivery;
import com.top_logic.layout.servlet.ContentDisposition;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.scripting.ReactWindowReplay;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.protocol.FunctionCall;
import com.top_logic.layout.react.protocol.JSSnipplet;
import com.top_logic.layout.react.protocol.Property;
import com.top_logic.layout.react.protocol.RouteResumeEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.routing.RefusedNavigation;
import com.top_logic.layout.react.routing.RouteManager;
import com.top_logic.layout.react.window.ElementPicker;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.util.Resources;
import com.top_logic.util.TopLogicServlet;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Servlet that handles React client commands.
 *
 * <p>
 * Extends {@link TopLogicServlet} to get a proper {@link DisplayContext} with session and subsession
 * setup. The client sends JSON-encoded command requests via POST. The servlet resolves the target
 * control from the session-scoped {@link SSEUpdateQueue} and dispatches the command. Any resulting
 * state updates are delivered via SSE.
 * </p>
 *
 * <p>
 * When a React command or upload modifies the model of a traditional (legacy) control, that
 * control's pending repaint is collected via {@link SubsessionWindow#revalidate} and forwarded
 * as SSE {@link com.top_logic.layout.react.protocol.ElementReplacement} events, so the browser DOM
 * is updated without an extra AJAX round-trip.
 * </p>
 */
@MultipartConfig
public class ReactServlet extends TopLogicServlet {

	/**
	 * Header of a command's answer naming the number of the last event the server has written for
	 * the window, the command's own events included.
	 *
	 * <p>
	 * A proxy that forwards the event stream only in blocks of some kilobytes lets its start through
	 * and holds back each small event that follows. The client compares the number with the last
	 * event its stream brought and changes to polling when the stream stays behind, see
	 * {@link SSEUpdateQueue#poll(jakarta.servlet.AsyncContext, long, boolean)}.
	 * </p>
	 */
	public static final String LAST_EVENT_HEADER = "X-TL-Last-Event";

	/**
	 * Machine-readable error code signaling that the server-side UI state for the requesting page
	 * no longer exists: the request has no session, or the session does not know the page's
	 * window (e.g. the session was replaced underneath the open page by a login or logout, or the
	 * server was restarted).
	 *
	 * <p>
	 * The command channel of the React client reacts to a rejection carrying this code by
	 * re-bootstrapping the page, instead of leaving a page whose interactions are all rejected
	 * appearing frozen. The client-side counterpart of this constant is
	 * {@code ERROR_CODE_STALE_UI} in {@code command-channel.ts}.
	 * </p>
	 *
	 * <p>
	 * {@link SSEServlet} and {@link PollServlet} mark their answers for a missing session and an
	 * unknown window with this code as well: only an answer carrying it comes from the application,
	 * whereas a {@code 401} or {@code 410} without it comes from the servlet container or a proxy.
	 * </p>
	 */
	public static final String ERROR_CODE_STALE_UI = "stale-ui";

	/**
	 * Machine-readable error code signaling that the control a request addresses is not displayed
	 * in the requesting window, while the window itself still has its controls: the control left
	 * the display before the request arrived (e.g. its page was left).
	 *
	 * <p>
	 * The page is still valid, only the target of the request is gone, so the client does not
	 * reload the page, but logs the command as failed. A command carrying
	 * {@link #FIELD_IGNORE_STALE_UI} is answered with success instead. The client-side counterpart
	 * of this constant is {@code ERROR_CODE_CONTROL_GONE} in {@code command-channel.ts}.
	 * </p>
	 */
	public static final String ERROR_CODE_CONTROL_GONE = "control-gone";

	/**
	 * Machine-readable error code signaling that the control has no data under the requested key,
	 * e.g. because the file was deleted or the user may not read it.
	 *
	 * <p>
	 * It tells this answer from a {@code 404} for another reason: a control that left the display, or
	 * an answer of the servlet container or a proxy while the application does not run. The
	 * client-side counterpart of this constant is {@code ERROR_CODE_NO_DATA} in
	 * {@code download-blob.ts}.
	 * </p>
	 */
	public static final String ERROR_CODE_NO_DATA = "no-data";

	/**
	 * Field of a command's payload declaring that the command only tidies up: when its control is
	 * not displayed any more, there is nothing left to tidy, and the command is answered with
	 * success instead of {@link #ERROR_CODE_CONTROL_GONE} or {@link #ERROR_CODE_STALE_UI}.
	 *
	 * <p>
	 * The client decides which commands carry the field: those sent with the option
	 * {@code ignoreStaleUi}, and every field value, which was abandoned with a field that left the
	 * display. A success answer leaves no failed request in the browser console, which an error
	 * status would, however the client handles it. The client-side counterpart of this constant is
	 * {@code FIELD_IGNORE_STALE_UI} in {@code command-channel.ts}.
	 * </p>
	 */
	public static final String FIELD_IGNORE_STALE_UI = "ignoreStaleUi";

	/**
	 * Error message of the answer to a request that names no window: a command, an event stream or a
	 * poll without the parameter {@code windowName}.
	 *
	 * <p>
	 * The answer has the status {@code 400}. A command answered with it has no
	 * {@link #ERROR_CODE_STALE_UI}: the client of the engine always sends a window name, so it must
	 * not load its page again for a request that it did not send.
	 * </p>
	 */
	public static final String MISSING_WINDOW_NAME_MESSAGE = "Missing windowName parameter.";

	/**
	 * The Content-Security-Policy of a document the data endpoint serves, see
	 * {@link #contentSecurityPolicy(String)}.
	 *
	 * <p>
	 * The document may load images, styles, fonts and media of the application and from
	 * {@code data:} URLs, and inline styles; nothing from another origin, no script, no frame, no
	 * connection, no form submission. A document a frame shows is content the application does not
	 * vouch for - a mail, a page an agent wrote - and an image or font URL to another host would
	 * hand that host whatever the content put into the URL.
	 * </p>
	 */
	public static final String DOCUMENT_POLICY = "default-src 'none'; img-src 'self' data:; "
		+ "style-src 'self' 'unsafe-inline'; font-src 'self' data:; media-src 'self' data:; "
		+ "base-uri 'none'; form-action 'none'; frame-ancestors 'self'";

	/** Name of the global command the client sends when the browser navigated in its history. */
	private static final String CMD_NAVIGATE_TO_ROUTE = "navigateToRoute";

	/** Name of the {@link #CMD_NAVIGATE_TO_ROUTE} argument holding the URL to adopt. */
	private static final String ARG_URL = "url";

	/**
	 * Argument of the unload report naming the page that was unloaded, sent by
	 * {@code initSelfCloseNotification} in {@code window-manager.ts}.
	 *
	 * @see ReactWindowRegistry#windowUnloaded(String, String)
	 */
	private static final String ARG_PAGE_LOAD = "pageLoad";

	/**
	 * Name of the global command the client sends when it did not transmit files the user chose for
	 * the addressed control, see {@link UploadRejection}.
	 */
	private static final String CMD_UPLOAD_REJECTED = "uploadRejected";

	/**
	 * Global command reporting an address the browser refused to open a window for, see
	 * {@link SSEUpdateQueue#offerRefusedUrl(String)}.
	 */
	private static final String CMD_OPEN_URL_REFUSED = "openUrlRefused";

	/** Name of the {@link #CMD_OPEN_URL_REFUSED} argument holding the refused address. */
	private static final String ARG_REFUSED_URL = "url";

	/**
	 * Global command reporting whether the browser copied a text to the clipboard, see
	 * {@link SSEUpdateQueue#handleCopyOutcome(String, boolean)}. Must match
	 * {@code CMD_COPY_TEXT_OUTCOME} in {@code copy-text.ts}.
	 */
	private static final String CMD_COPY_TEXT_OUTCOME = "copyTextOutcome";

	/**
	 * Name of the {@link #CMD_COPY_TEXT_OUTCOME} argument holding the key of the text. Must match
	 * {@code ARG_COPY_KEY} in {@code copy-text.ts}.
	 */
	private static final String ARG_COPY_KEY = "key";

	/**
	 * Name of the {@link #CMD_COPY_TEXT_OUTCOME} argument telling whether the text was copied. Must
	 * match {@code ARG_COPIED} in {@code copy-text.ts}.
	 */
	private static final String ARG_COPIED = "copied";

	/**
	 * Window command telling that the opener of a window has opened it again, before it loads the page
	 * of the window. Must match {@code CMD_WINDOW_REOPENED} in {@code window-manager.ts}.
	 *
	 * @see ReactWindowRegistry#windowReopened(String)
	 */
	private static final String CMD_WINDOW_REOPENED = "windowReopened";

	/**
	 * Name of the argument of a report of a closed window giving the number of the last request to
	 * focus it the opener has handled. Must match {@code ARG_FOCUS_COUNT} in
	 * {@code window-manager.ts}.
	 *
	 * @see ReactWindowRegistry#windowClosed(String, int)
	 */
	private static final String ARG_FOCUS_COUNT = "focusCount";

	/**
	 * Global command reporting the {@link DisplayClass} of the browser window. Must match
	 * {@code CMD_REPORT_DISPLAY_CLASS} in {@code display-class-report.ts}.
	 */
	private static final String CMD_REPORT_DISPLAY_CLASS = "reportDisplayClass";

	/**
	 * Name of the {@link #CMD_REPORT_DISPLAY_CLASS} argument holding the name of the
	 * {@link DisplayClass} constant. Must match {@code ARG_DISPLAY_CLASS} in
	 * {@code display-class-report.ts}.
	 */
	private static final String ARG_DISPLAY_CLASS = "displayClass";

	/**
	 * Name of the {@link #CMD_UPLOAD_REJECTED} argument holding the
	 * {@link UploadRejection#wireName() reason}.
	 */
	private static final String ARG_REASON = "reason";

	/**
	 * Name of the {@link #CMD_UPLOAD_REJECTED} argument listing the names of the refused files or
	 * folders.
	 */
	private static final String ARG_FILE_NAMES = "fileNames";

	/** Name of the HTTP header controlling the caching of a response. */
	private static final String HEADER_CACHE_CONTROL = "Cache-Control";

	/**
	 * Value of the {@link #HEADER_CACHE_CONTROL} header of a redirect to a direct download, whose
	 * target URL is valid for a short time only.
	 */
	private static final String CACHE_CONTROL_NO_STORE = "private, no-store";

	/**
	 * Request attribute through which Jetty takes the {@link MultipartConfigElement} to apply to
	 * the body of the current request, mirroring {@code ServletContextRequest.MULTIPART_CONFIG_ELEMENT}
	 * of Jetty's Servlet integration.
	 *
	 * <p>
	 * Set before the parts are requested, it supersedes the {@code multipart-config} of the servlet
	 * declaration, so the size limit of a single file is taken from the application configuration
	 * instead of the deployment descriptor, while the request as a whole stays unlimited: several
	 * files uploaded at once each may use the full limit. Containers that do not know the attribute
	 * ignore it; there, the limit is enforced by the explicit check in {@link #handleUpload}.
	 * </p>
	 */
	private static final String MULTIPART_CONFIG_ATTRIBUTE = "org.eclipse.jetty.multipartConfig";

	/**
	 * Size in bytes up to which an uploaded part is buffered in memory instead of being written to
	 * a temporary file. Equals the {@code file-size-threshold} of the servlet's
	 * {@code multipart-config} declaration.
	 */
	private static final int FILE_SIZE_THRESHOLD = 8192;

	/**
	 * This endpoint answers {@code XMLHttpRequest}s, for whose caller the check's redirect to an
	 * HTML page is of no use. Skipping it also keeps a command that arrives while the session is
	 * ending from racing the reloading page for the check's one-shot marker - a race whose loser is
	 * told that cookies cannot be set.
	 */
	@Override
	protected boolean isCookieCheckRequired() {
		return false;
	}

	/**
	 * Answers a request whose session is gone with the error code the client reloads on, rather than
	 * with the empty response the inherited implementation would produce.
	 */
	@Override
	protected void handleNoSession(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		sendError(response, HttpServletResponse.SC_UNAUTHORIZED, ERROR_CODE_STALE_UI, "No session.");
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session == null) {
			sendError(response, HttpServletResponse.SC_UNAUTHORIZED, "No session.");
			return;
		}

		String pathInfo = request.getPathInfo();
		if ("/data".equals(pathInfo)) {
			handleDataDownload(request, response, session);
		} else if ("/download".equals(pathInfo)) {
			handleDownload(request, response, session);
		} else if ("/tooltip".equals(pathInfo)) {
			handleTooltipRequest(request, response, session);
		} else if ("/i18n".equals(pathInfo)) {
			handleI18N(request, response);
		} else {
			sendError(response, HttpServletResponse.SC_NOT_FOUND, "Unknown path: " + pathInfo);
		}
	}

	private void handleDataDownload(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException {
		String controlId = request.getParameter(DataProvider.CONTROL_ID_PARAM);
		String windowName = request.getParameter(DataProvider.WINDOW_NAME_PARAM);
		if (controlId == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing controlId parameter.");
			return;
		}

		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		ReactCommandTarget control = window.queue().getControl(controlId);
		if (!(control instanceof DataProvider)) {
			sendError(response, HttpServletResponse.SC_NOT_FOUND,
				"Control does not provide data: " + controlId);
			return;
		}

		String key = request.getParameter(DataProvider.KEY_PARAM);
		sendItem(response, (DataProvider) control, key);
	}

	/**
	 * Sends the item of the given control with the given key, as an attachment if the control
	 * {@link DataProvider#isAttachment(String, BinaryData) demands} it.
	 *
	 * <p>
	 * Without such an item, the answer carries {@link #ERROR_CODE_NO_DATA}.
	 * </p>
	 */
	static void sendItem(HttpServletResponse response, DataProvider control, String key) throws IOException {
		BinaryData data = control.getDownloadData(key);
		if (data == null) {
			sendError(response, HttpServletResponse.SC_NOT_FOUND, ERROR_CODE_NO_DATA, "No data for the requested key.");
			return;
		}

		boolean attachment = control.isAttachment(key, data);
		URI directDownloadUrl = DirectDownload.getDirectDownloadUrl(data, attachment);
		if (directDownloadUrl != null) {
			// The browser fetches the content from the storage. The target URL expires soon, so the
			// redirect must not be cached.
			response.setHeader(HEADER_CACHE_CONTROL, CACHE_CONTROL_NO_STORE);
			response.sendRedirect(directDownloadUrl.toASCIIString());
			return;
		}

		if (attachment) {
			ContentDisposition.setAttachment(response, data.getName());
		}
		sendData(response, data);
	}

	/**
	 * Sends the content of the given file as the response, with its content type and - where it is
	 * known - its size.
	 *
	 * <p>
	 * The browser takes the declared content type as it is ({@code nosniff}), so a file of the user
	 * cannot become a script or a page by its content. The response is not stored in any cache: its
	 * URL names a window and a control, not a content, and the same URL serves another content once
	 * the control shows another file; the content may also be confidential to the user.
	 * </p>
	 *
	 * @see ContentDelivery#sendContent(HttpServletResponse, com.top_logic.basic.io.binary.BinaryDataSource)
	 */
	static void sendData(HttpServletResponse response, BinaryData data) throws IOException {
		response.setContentType(data.getContentType());
		response.setHeader("X-Content-Type-Options", "nosniff");
		response.setHeader("Cache-Control", "no-store");
		String policy = contentSecurityPolicy(data.getContentType());
		if (policy != null) {
			response.setHeader("Content-Security-Policy", policy);
		}
		long size = data.getSize();
		if (size >= 0) {
			response.setContentLengthLong(size);
		}
		ContentDelivery.sendContent(response, data);
	}

	/**
	 * The Content-Security-Policy a response of the data endpoint with the given content type is
	 * sent with: {@link #DOCUMENT_POLICY} for a type the browser displays as a document that loads
	 * further resources (HTML, and every XML type: an XML document may hold XHTML script, an SVG
	 * image is XML too), none for any other type.
	 */
	public static String contentSecurityPolicy(String contentType) {
		if (contentType == null) {
			return null;
		}
		String mimeType = contentType.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
		switch (mimeType) {
			case "text/html":
			case "text/xml":
			case "application/xml":
				return DOCUMENT_POLICY;
			default:
				return mimeType.endsWith("+xml") ? DOCUMENT_POLICY : null;
		}
	}

	/**
	 * Sends a file a command {@link SSEUpdateQueue#deliverDownload(BinaryData) delivered} to the
	 * window as an attachment, so that the browser saves it instead of displaying it.
	 *
	 * <p>
	 * A delivered file is sent once: a second request for the same key, like a request for a key
	 * that was never delivered, is answered as not found.
	 * </p>
	 */
	private void handleDownload(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException {
		String windowName = request.getParameter("windowName");
		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		PendingDownload download = window.queue().takeDownload(request.getParameter("key"));
		if (download == null) {
			sendError(response, HttpServletResponse.SC_NOT_FOUND, "No such download.");
			return;
		}
		try {
			BinaryData data = download.data();
			response.setHeader(HEADER_CACHE_CONTROL, CACHE_CONTROL_NO_STORE);
			URI directDownloadUrl = DirectDownload.getDirectDownloadUrl(data, true);
			if (directDownloadUrl != null) {
				// The browser fetches the file from the storage, which announces it as attachment.
				response.sendRedirect(directDownloadUrl.toASCIIString());
				return;
			}
			ContentDisposition.setAttachment(response, data.getName());
			sendData(response, data);
		} finally {
			download.discard();
		}
	}

	private void handleTooltipRequest(HttpServletRequest request, HttpServletResponse response,
			HttpSession session) throws IOException {
		String controlId = request.getParameter("controlId");
		String windowName = request.getParameter("windowName");
		if (controlId == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing controlId parameter.");
			return;
		}

		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		ReactCommandTarget control = window.queue().getControl(controlId);
		if (!(control instanceof TooltipProvider)) {
			// A control without tooltips (e.g. a table whose cells probe for an optional tooltip) is
			// a normal case, not an error: answer "no tooltip" rather than a 404 (which the browser
			// logs as a failed request).
			sendNoTooltip(response);
			return;
		}

		String key = request.getParameter("key");
		TooltipContent content = ((TooltipProvider) control).getTooltipContent(key);
		if (content == null) {
			sendNoTooltip(response);
			return;
		}

		response.setContentType("application/json; charset=UTF-8");
		try (PrintWriter out = response.getWriter()) {
			out.write('{');
			writeTooltipJsonField(out, "html", content.getHtml());
			String caption = content.getCaption();
			if (caption != null) {
				out.write(',');
				writeTooltipJsonField(out, "caption", caption);
			}
			if (content.isInteractive()) {
				out.write(",\"interactive\":true");
			}
			out.write('}');
		}
	}

	/**
	 * Answers a tooltip request for which no tooltip is available with a normal {@code 200} response
	 * carrying a JSON {@code null} body. The client treats {@code null} as "no tooltip", so this
	 * avoids logging a spurious error for the common case of a control that simply has no tooltip.
	 */
	private static void sendNoTooltip(HttpServletResponse response) throws IOException {
		response.setStatus(HttpServletResponse.SC_OK);
		response.setContentType("application/json; charset=UTF-8");
		try (PrintWriter out = response.getWriter()) {
			out.write("null");
		}
	}

	private static void writeTooltipJsonField(PrintWriter out, String name, String value) {
		out.write('"');
		out.write(name);
		out.write("\":");
		writeTooltipJsonString(out, value);
	}

	private static void writeTooltipJsonString(PrintWriter out, String value) {
		out.write('"');
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			switch (c) {
				case '"':  out.write("\\\""); break;
				case '\\': out.write("\\\\"); break;
				case '\n': out.write("\\n");  break;
				case '\r': out.write("\\r");  break;
				case '\t': out.write("\\t");  break;
				default:
					if (c < 0x20) {
						out.write(String.format("\\u%04x", (int) c));
					} else {
						out.write(c);
					}
			}
		}
		out.write('"');
	}

	private void handleI18N(HttpServletRequest request, HttpServletResponse response)
			throws IOException {
		String keysParam = request.getParameter("keys");
		if (keysParam == null || keysParam.isEmpty()) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing keys parameter.");
			return;
		}

		// Install subsession so Resources.getInstance() resolves the user's locale.
		String windowName = request.getParameter("windowName");
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext(request);
		installSubSession(displayContext, windowName);

		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");

		Resources resources = Resources.getInstance();
		Map<String, Object> result = new LinkedHashMap<>();
		for (String key : keysParam.split(",")) {
			String trimmed = key.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			ResKey resKey = ResKey.internalCreate(trimmed);
			String value = resources.getString(resKey);
			result.put(trimmed, value);
		}

		PrintWriter writer = response.getWriter();
		writer.write(JSON.toString(result));
		writer.flush();
	}

	@Override
	protected void doPost(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		HttpSession session = request.getSession(false);
		if (session == null) {
			sendError(response, HttpServletResponse.SC_UNAUTHORIZED, ERROR_CODE_STALE_UI, "No session.");
			return;
		}

		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");

		String pathInfo = request.getPathInfo();
		if (pathInfo == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing path.");
			return;
		}

		try {
			switch (pathInfo) {
				case "/command":
					handleCommand(request, response, session);
					break;
				case "/state":
					handleState(request, response, session);
					break;
				case "/upload":
					handleUpload(request, response, session);
					break;
				case ElementPicker.PICK_PATH:
					handlePick(request, response, session);
					break;
				default:
					sendError(response, HttpServletResponse.SC_NOT_FOUND, "Unknown path: " + pathInfo);
					break;
			}
		} catch (Exception ex) {
			Logger.error("Error handling React request: " + pathInfo, ex, ReactServlet.class);
			sendError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Internal error.");
		}
	}

	private SSEUpdateQueue getWindowQueue(HttpSession session, String windowName) {
		if (windowName == null || windowName.isEmpty()) {
			Logger.warn("Missing windowName in request.", ReactServlet.class);
			return null;
		}
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);
		return registry.getQueue(windowName);
	}

	/**
	 * The window a request addresses, resolved by {@link #resolveWindow(HttpServletRequest, HttpSession, String)}.
	 *
	 * @param displayContext
	 *        The {@link DisplayContext} of the request, carrying the window's
	 *        {@link TLSubSessionContext}.
	 * @param queue
	 *        The window's update queue, or {@code null} if the session does not know the window.
	 * @param rootHandler
	 *        The window's {@link SubsessionWindow}, or {@code null} for a window that does not use
	 *        the traditional layout engine.
	 */
	private record WindowContext(DisplayContext displayContext, SSEUpdateQueue queue, SubsessionWindow rootHandler) {
		// Pure value.
	}

	/**
	 * Resolves the window a request addresses: looks up the window's {@link SSEUpdateQueue} and
	 * installs the window's {@link TLSubSessionContext} on the request's {@link DisplayContext}.
	 *
	 * <p>
	 * Everything a request evaluates against a window - a command, a control's state, the content of
	 * a cell tooltip - runs in the context the window's controls belong to. Without it, resolving a
	 * label or a value of a model object has no user, no locale and no session-bound caches to work
	 * with.
	 * </p>
	 *
	 * @param request
	 *        The request naming the window.
	 * @param session
	 *        The session holding the window.
	 * @param windowName
	 *        The name of the addressed window.
	 * @return The resolved window. Its {@link WindowContext#queue()} is {@code null} if the session
	 *         does not know a window of that name.
	 */
	private WindowContext resolveWindow(HttpServletRequest request, HttpSession session, String windowName) {
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext(request);
		SubsessionWindow rootHandler = installSubSession(displayContext, windowName);
		return new WindowContext(displayContext, getWindowQueue(session, windowName), rootHandler);
	}

	@SuppressWarnings("unchecked")
	private void handleCommand(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException {
		String body = new String(request.getInputStream().readAllBytes(), "UTF-8");
		Object parsed;
		try {
			parsed = JSON.fromString(body);
		} catch (JSON.ParseException ex) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON: " + ex.getMessage());
			return;
		}
		if (!(parsed instanceof Map)) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Expected JSON object.");
			return;
		}

		Map<String, Object> commandData = (Map<String, Object>) parsed;
		String controlId = (String) commandData.get("controlId");
		String commandName = (String) commandData.get("command");
		String windowName = (String) commandData.get("windowName");
		Map<String, Object> arguments = (Map<String, Object>) commandData.get("arguments");
		boolean ignoreStaleUi = Boolean.TRUE.equals(commandData.get(FIELD_IGNORE_STALE_UI));

		// Handle window lifecycle commands (no control target).
		// Must be checked before the controlId null check since these commands have empty controlId.
		if ("windowClosed".equals(commandName)) {
			String closedWindowId = arguments != null ? (String) arguments.get("windowId") : null;
			ReactWindowRegistry registry = ReactWindowRegistry.forSession(request.getSession());
			if (arguments != null && Boolean.TRUE.equals(arguments.get("unload"))) {
				// Reported on beforeunload, which fires for a reload as well: keep the window's state
				// for a grace period instead of tearing it down. Detaching the tree changes the display
				// like any command does, and for a reload it coincides with the request rendering the
				// page again, so it is an interaction as well.
				try (Interaction interaction = registry.beginInteraction()) {
					registry.windowUnloaded(closedWindowId, (String) arguments.get(ARG_PAGE_LOAD));
				}
				sendSuccess(response);
				return;
			}
			// Closing a window changes the display of the session: the close callback may patch the
			// opener's snackbar state, which must not race with concurrent commands and is delivered
			// when the interaction completes.
			try (Interaction interaction = registry.beginInteraction()) {
				registry.windowClosed(closedWindowId, focusCount(arguments));
			}
			sendSuccess(response);
			return;
		}
		if (CMD_WINDOW_REOPENED.equals(commandName)) {
			String reopenedWindowId = arguments != null ? (String) arguments.get("windowId") : null;
			ReactWindowRegistry registry = ReactWindowRegistry.forSession(request.getSession());
			boolean known;
			try (Interaction interaction = registry.beginInteraction()) {
				known = registry.windowReopened(reopenedWindowId);
			}
			if (known) {
				sendSuccess(response);
			} else {
				sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + reopenedWindowId);
			}
			return;
		}
		if ("windowBlocked".equals(commandName)) {
			// The browser refused to open the window. Whoever opened it learns so, and the window,
			// which never displayed anything, is torn down like a closed one.
			String blockedWindowId = arguments != null ? (String) arguments.get("windowId") : null;
			ReactWindowRegistry registry = ReactWindowRegistry.forSession(request.getSession());
			try (Interaction interaction = registry.beginInteraction()) {
				registry.windowBlocked(blockedWindowId);
			}
			sendSuccess(response);
			return;
		}
		if (windowName == null) {
			// A client error, refused as the event stream and the poll refuse it. It is not answered as
			// a request for an unknown window: that answer lets the client load its page again, for a
			// request it did not send.
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, MISSING_WINDOW_NAME_MESSAGE);
			return;
		}
		if (CMD_NAVIGATE_TO_ROUTE.equals(commandName)) {
			handleNavigateToRoute(request, response, session, windowName, arguments);
			return;
		}
		if (CMD_UPLOAD_REJECTED.equals(commandName)) {
			handleUploadRejected(request, response, session, windowName, controlId, arguments);
			return;
		}
		if (CMD_OPEN_URL_REFUSED.equals(commandName)) {
			handleOpenUrlRefused(request, response, session, windowName, arguments);
			return;
		}
		if (CMD_COPY_TEXT_OUTCOME.equals(commandName)) {
			handleCopyTextOutcome(request, response, session, windowName, arguments);
			return;
		}
		if (CMD_REPORT_DISPLAY_CLASS.equals(commandName)) {
			handleReportDisplayClass(request, response, session, windowName, arguments);
			return;
		}

		if (controlId == null || commandName == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing controlId or command.");
			return;
		}

		if (arguments == null) {
			arguments = Map.of();
		}

		WindowContext window = resolveWindow(request, session, windowName);
		SSEUpdateQueue queue = window.queue();
		if (queue == null) {
			ReactWindowRegistry.forSession(session).reportStaleWindow(windowName,
				describeCommand(commandName, controlId));
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, ERROR_CODE_STALE_UI,
				"Unknown window: " + windowName);
			return;
		}
		if (queue.getControl(controlId) == null) {
			answerMissingControl(response, session, queue, windowName, controlId, commandName, ignoreStaleUi);
			return;
		}

		DisplayContext displayContext = window.displayContext();
		SubsessionWindow rootHandler = window.rootHandler();
		// Taken before the command runs: a command may end the session (e.g. by removing its
		// account), which then can no longer be read.
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);

		ReactCommandTarget control;
		String answer = null;
		try (Interaction interaction = registry.beginInteraction()) {
			// The command sees the current state of the knowledge base, including the commits other
			// threads made since the window's last request: the session revision of the window only
			// advances when its model events are synthesized.
			registry.synthesizeModelEvents(windowName);

			// The model events may have removed the addressed control from the display.
			control = queue.getControl(controlId);
			if (control == null) {
				Logger.info("Command '" + commandName + "' for control '" + controlId
					+ "' dropped: the control left the display while the window caught up with the model.",
					ReactServlet.class);
			} else {
				answer = executeCommand(queue, control, commandName, arguments, displayContext, rootHandler,
					registry, windowName);
			}
		}
		if (control == null) {
			if (ignoreStaleUi) {
				sendSuccess(response);
			} else {
				sendControlNotFound(response, controlId);
			}
			return;
		}
		// Answered once the interaction has delivered its events, so that the answer can name the
		// last of them: the client checks that its stream brings them (see LAST_EVENT_HEADER).
		response.setHeader(LAST_EVENT_HEADER, Long.toString(queue.lastSeq()));
		sendJson(response, answer);
	}

	/**
	 * Answers a command whose target control is not displayed in the window.
	 *
	 * @param ignoreStaleUi
	 *        Whether the command declared that it only tidies up, see
	 *        {@link #FIELD_IGNORE_STALE_UI}.
	 */
	private void answerMissingControl(HttpServletResponse response, HttpSession session, SSEUpdateQueue queue,
			String windowName, String controlId, String commandName, boolean ignoreStaleUi) throws IOException {
		if (ignoreStaleUi) {
			// The sender declared the command harmless without its target (e.g. a field value of an
			// abandoned edit, the detach of a disposed component): there is nothing left to do.
			Logger.debug("Dropped '" + commandName + "' for undisplayed control '" + controlId + "'.",
				ReactServlet.class);
			sendSuccess(response);
			return;
		}
		if (!queue.hasControls()) {
			// The window displays no page: its page was unloaded and the window waits for it to come
			// back, or its page was never rendered. The page the client shows is not the one the
			// window held - let the client re-bootstrap.
			ReactWindowRegistry.forSession(session).reportStaleWindow(windowName,
				describeCommand(commandName, controlId));
			sendError(response, HttpServletResponse.SC_NOT_FOUND, ERROR_CODE_STALE_UI,
				"Control not found: " + controlId);
			return;
		}
		sendControlNotFound(response, controlId);
	}

	/**
	 * Describes a command for a {@link ReactWindowRegistry#reportStaleWindow(String, String) report}.
	 */
	private static String describeCommand(String commandName, String controlId) {
		return "Command '" + commandName + "' for control '" + controlId + "'";
	}

	/**
	 * Executes a command on its target control within the interaction of the request, and lets the
	 * window's models receive its changes.
	 *
	 * <p>
	 * A failure of the command is shown in the window of the control and logged, see
	 * {@link CommandErrors#report(ErrorSink, Throwable, String, Class)}.
	 * </p>
	 *
	 * @return The JSON answer to the command: its reply, or its failure, see
	 *         {@link ReactCommandAnswer}.
	 */
	private String executeCommand(SSEUpdateQueue queue, ReactCommandTarget control, String commandName,
			Map<String, Object> arguments, DisplayContext displayContext, SubsessionWindow rootHandler,
			ReactWindowRegistry registry, String windowName) {
		// Capture the step for the script recorder before the command runs: the address is computed
		// against the current (pre-command) tree — exactly the state a replay resolves it against.
		ReactCommand step = recordCommand(queue, control, commandName, arguments);

		DataObject reply = null;
		Throwable failure = null;
		FileRequest fileRequest = null;
		boolean updateBefore = rootHandler != null ? rootHandler.enableUpdate(true) : false;
		long start = System.nanoTime();
		try (FileRequest.Collector files = new FileRequest.Collector(step == null ? null : step.getAddress())) {
			try {
				reply = control.executeClientCommand(commandName, arguments);
			} catch (RuntimeException | Error ex) {
				failure = ex;
				files.discard();
			}
			fileRequest = files.getRequest();
		} finally {
			ActionMetrics.record(control, commandName, System.nanoTime() - start, failure);
			if (rootHandler != null) {
				rootHandler.enableUpdate(updateBefore);
			}
		}

		// Forward side effects: InfoService messages and legacy control repaints.
		forwardPendingUpdates(displayContext, rootHandler, queue, control);

		// Synthesize model events so that observable models receive changes
		// from this command before the interaction delivers its updates.
		registry.synthesizeModelEvents(windowName);

		return answer(control, failure, reply, fileRequest,
			"@ReactCommandHandler(\"" + commandName + "\") on " + control.getClass().getName());
	}

	/**
	 * The JSON answer to a request a control processed: the reply, or the failure, which is shown
	 * in the window of the control instead of answering the request with an error status.
	 *
	 * @param failure
	 *        What the control threw, <code>null</code> if it processed the request.
	 * @param reply
	 *        The reply of the control, <code>null</code> for none.
	 * @param fileRequest
	 *        The files the processing asks the user for, <code>null</code> for none.
	 * @param description
	 *        Names the operation for the log entry of a failure.
	 */
	private static String answer(ReactCommandTarget control, Throwable failure, DataObject reply,
			FileRequest fileRequest, String description) {
		if (failure != null) {
			CommandErrors.report(CommandErrors.errorSink(control), failure, description, ReactServlet.class);
			return ReactCommandAnswer.failure(CommandErrors.errorCode(failure), CommandErrors.text(failure),
				CommandErrors.invalidInputScope(failure));
		}
		return ReactCommandAnswer.success(reply, fileRequest);
	}

	/**
	 * Captures the command in the window's {@link ScriptRecorder}, see
	 * {@link ScriptRecorder#capture(ReactControl, ReactControl, String, Map)}.
	 *
	 * @return The captured step, <code>null</code> if the command is not recorded.
	 */
	private ReactCommand recordCommand(SSEUpdateQueue queue, ReactCommandTarget control, String commandName,
			Map<String, Object> arguments) {
		if (control instanceof ReactControl reactControl) {
			return queue.getRecorder().capture(queue.getRootControl(), reactControl, commandName, arguments);
		}
		return null;
	}

	/**
	 * Handles the {@link #CMD_NAVIGATE_TO_ROUTE} global command the client sends for a URL the
	 * browser moved to by itself - over the back and forward buttons, or over an address the user
	 * typed.
	 *
	 * <p>
	 * The URL is resolved against the display by {@link RouteManager#navigateToRoute(String)}. A
	 * page holding unsaved changes refuses to be left, and the refusal is complete before anything
	 * is asked: the display keeps the page, and the command is answered with a
	 * {@link RouteRefusal} naming the address of the page that is kept, which takes the browser back
	 * to the history entry that page belongs to. The user is then asked what is to become of the
	 * changes, and once they answered the client is told to make the move again by a
	 * {@link RouteResumeEvent} - the move is the user's own, and only the browser can travel it
	 * without leaving a duplicate of the page ahead of it.
	 * </p>
	 *
	 * <p>
	 * A move that {@link RefusedNavigation#leavesPage(RouteManager, String) leaves the page} leaves
	 * the dialogs opened on it as well: unsaved input in one of them refuses the move like a form of
	 * the page, and once the move is taken up, the dialogs are closed.
	 * </p>
	 *
	 * <p>
	 * The resumed move arrives here as an ordinary command again, so a form deeper in the display
	 * refusing it in turn is asked about exactly like the first one.
	 * </p>
	 *
	 * <p>
	 * A failure of any other kind is answered in the same way and is logged, without a question the
	 * user could answer.
	 * </p>
	 *
	 * <p>
	 * The refusal travels in the answer to this very command, so the client can attribute it to the
	 * history entry it asked about. An update sent through the {@link SSEUpdateQueue} could not:
	 * its events are flushed when the interaction closes, which is after this response was written.
	 * </p>
	 */
	private void handleNavigateToRoute(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, String windowName, Map<String, Object> arguments) throws IOException {
		WindowContext window = resolveWindow(request, session, windowName);
		SSEUpdateQueue queue = window.queue();
		if (queue == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}

		RouteManager routeManager = queue.getRouteManager();
		if (routeManager == null) {
			Logger.warn("No RouteManager found for window '" + windowName + "'.", ReactServlet.class);
			sendSuccess(response);
			return;
		}

		String requested = arguments != null ? (String) arguments.get(ARG_URL) : null;
		String url = requested != null ? requested : "";

		// Adopting a URL changes the display like any other command does, and needs the same context
		// for it: the subsession the controls belong to, which the window resolution above installs -
		// without it a channel bound to a route parameter cannot look up the object the URL names -
		// the update phase that lets the controls write their state, and the interaction that keeps a
		// second request out of the tree meanwhile and delivers what the navigation changed.
		SubsessionWindow rootHandler = window.rootHandler();

		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);
		try (Interaction interaction = registry.beginInteraction()) {
			// The URL is resolved against the current state of the knowledge base, see
			// handleCommand(HttpServletRequest, HttpServletResponse, HttpSession).
			registry.synthesizeModelEvents(windowName);

			boolean updateBefore = rootHandler != null ? rootHandler.enableUpdate(true) : false;
			try {
				try {
					boolean leavesPage = RefusedNavigation.leavesPage(routeManager, url);
					if (leavesPage) {
						RefusedNavigation.refuseForDialogs(queue);
					}

					routeManager.navigateToRoute(url);

					// The display has taken the URL as far as it can: a segment it cannot reproduce is
					// dropped, and what the display adds from here on is a navigation again.
					routeManager.finishAdoption();
					if (leavesPage) {
						RefusedNavigation.closeDialogs(queue);
					}
					sendSuccess(response);
				} catch (ChannelVetoException veto) {
					Logger.info("Route navigation refused by unsaved changes for url '" + url + "'.",
						ReactServlet.class);

					// The refusal is complete before the question is put: display and address bar agree
					// on the page that is kept, so the user stays on it whatever they answer.
					sendRefused(response, RefusedNavigation.restoreUrl(routeManager));

					RefusedNavigation.askAndResume(queue, veto, RouteResumeEvent.create().setUrl(url));
				} catch (Exception ex) {
					Logger.info("Route navigation failed for url '" + url + "': " + CommandErrors.logText(ex),
						ReactServlet.class);

					sendRefused(response, RefusedNavigation.restoreUrl(routeManager));
				}
			} finally {
				if (rootHandler != null) {
					rootHandler.enableUpdate(updateBefore);
				}
			}
		}
	}

	/**
	 * Handles the pick report posted by the picked window's client: resolves it through
	 * {@link ElementPicker} and delivers it under the requesting window's sub-session, so that the
	 * resulting channel and control updates flush to that window's SSE queue.
	 */
	@SuppressWarnings("unchecked")
	private void handlePick(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException {
		String body = new String(request.getInputStream().readAllBytes(), "UTF-8");
		Object parsed;
		try {
			parsed = JSON.fromString(body);
		} catch (JSON.ParseException ex) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid JSON: " + ex.getMessage());
			return;
		}
		if (!(parsed instanceof Map)) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Expected JSON object.");
			return;
		}

		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);
		ElementPicker.Delivery delivery = ElementPicker.resolve(registry, (Map<String, Object>) parsed);
		if (delivery == null) {
			// Nothing to deliver, ElementPicker has logged why.
			sendSuccess(response);
			return;
		}

		String requesterWindowId = delivery.pick().requesterWindowId();
		SubsessionWindow rootHandler = resolveWindow(request, session, requesterWindowId).rootHandler();

		try (Interaction interaction = registry.beginInteraction()) {
			boolean updateBefore = rootHandler != null ? rootHandler.enableUpdate(true) : false;
			try {
				delivery.deliver();
			} finally {
				if (rootHandler != null) {
					rootHandler.enableUpdate(updateBefore);
				}
			}
			registry.synthesizeModelEvents(requesterWindowId);
		}
		sendSuccess(response);
	}

	@SuppressWarnings("unchecked")
	private void handleState(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException {
		String controlId = request.getParameter("controlId");
		String windowName = request.getParameter("windowName");
		if (controlId == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing controlId parameter.");
			return;
		}

		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		ReactCommandTarget control = window.queue().getControl(controlId);
		if (control instanceof ReactControl) {
			ReactControl reactControl = (ReactControl) control;
			PrintWriter writer = response.getWriter();

			writer.write(reactControl.stateAsJSON());
			writer.flush();
		} else {
			sendControlNotFound(response, controlId);
		}
	}

	/**
	 * Delivers the uploaded files of a multipart request to the addressed {@link UploadHandler}
	 * control.
	 *
	 * <p>
	 * The request is wrapped into an {@link UploadGuardRequest} by {@link TopLogicServlet}, so the
	 * uploaded files are inspected when the parts are requested here. A file refused by a content
	 * checker makes {@link HttpServletRequest#getParts()} throw an
	 * {@link UploadRejectedException}, which is answered like the refusal of an upload exceeding
	 * the {@link UploadHandler#maxUploadSize() size limit} of the control: the message is shown in
	 * the window of the addressed control and the request is answered with an error status, see
	 * {@link #rejectUpload(HttpServletResponse, ReactCommandTarget, int, ResKey, String)}.
	 * </p>
	 */
	private void handleUpload(HttpServletRequest request, HttpServletResponse response, HttpSession session)
			throws IOException, ServletException {
		String controlId = request.getParameter(UploadParts.CONTROL_ID_PART);
		String windowName = request.getParameter(UploadParts.WINDOW_NAME_PART);
		if (controlId == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing controlId parameter.");
			return;
		}

		WindowContext window = resolveWindow(request, session, windowName);
		SSEUpdateQueue queue = window.queue();
		if (queue == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		ReactCommandTarget control = queue.getControl(controlId);
		if (!(control instanceof UploadHandler)) {
			sendError(response, HttpServletResponse.SC_NOT_FOUND,
				"Control does not support uploads: " + controlId);
			return;
		}

		long limit = ((UploadHandler) control).maxUploadSize();
		if (limit > 0) {
			// Let the container apply the limit of the control to each file while it parses the body,
			// instead of the fixed one from the deployment descriptor. The request as a whole is not
			// limited: the limit is one per file, however many are uploaded at once.
			request.setAttribute(MULTIPART_CONFIG_ATTRIBUTE,
				new MultipartConfigElement("", limit, -1, FILE_SIZE_THRESHOLD));
		}

		DisplayContext displayContext = window.displayContext();
		SubsessionWindow rootHandler = window.rootHandler();
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);

		try (Interaction interaction = registry.beginInteraction()) {
			// The upload is handled against the current state of the knowledge base, see
			// handleCommand(HttpServletRequest, HttpServletResponse, HttpSession).
			registry.synthesizeModelEvents(windowName);
			if (queue.getControl(controlId) != control) {
				Logger.info("Upload for control '" + controlId
					+ "' dropped: the control left the display while the window caught up with the model.",
					ReactServlet.class);
				sendControlNotFound(response, controlId);
				return;
			}

			DataObject reply = null;
			Throwable failure = null;
			boolean updateBefore = rootHandler != null ? rootHandler.enableUpdate(true) : false;
			try {
				Collection<Part> parts;
				try {
					parts = request.getParts();
				} catch (UploadRejectedException ex) {
					// A content checker of the upload guard refused one of the uploaded files.
					rejectUpload(response, control, TopLogicServlet.SC_UNPROCESSABLE_CONTENT, ex.getErrorKey(),
						"content check failed: " + Resources.getInstance().getString(ex.getErrorKey()));
					return;
				} catch (IllegalStateException ex) {
					if (limit <= 0) {
						// Uploads are unlimited, so the container refused the body for another
						// reason - report it like any other failure of the upload.
						throw ex;
					}
					// The file size check of the container tripped while it parsed the body.
					rejectTooLarge(response, control, limit, ex.getMessage());
					return;
				}
				// A container that ignores the multipart configuration attribute has not checked the
				// file sizes while parsing the body.
				Part oversized = UploadSupport.oversizedPart((UploadHandler) control, parts);
				if (oversized != null) {
					rejectTooLarge(response, control, limit,
						"file '" + oversized.getSubmittedFileName() + "' of " + oversized.getSize() + " bytes");
					return;
				}
				// Captured before the upload is handled, like a command, see executeCommand(...).
				parts = queue.getRecorder().captureUpload(queue.getRootControl(), control, parts);
				long start = System.nanoTime();
				try {
					reply = ((UploadHandler) control).handleUpload(displayContext, parts);
				} catch (RuntimeException | Error ex) {
					failure = ex;
				} finally {
					ActionMetrics.recordUpload(control, System.nanoTime() - start, failure);
				}
			} catch (Throwable ex) {
				failure = ex;
			} finally {
				if (rootHandler != null) {
					rootHandler.enableUpdate(updateBefore);
				}
			}

			// Forward side effects: InfoService messages and legacy control repaints.
			forwardPendingUpdates(displayContext, rootHandler, queue, control);

			// Synthesize model events so that observable models (e.g. tables observing the uploaded
			// objects' type) receive the changes made during upload handling before the interaction
			// delivers its updates - otherwise the upload's effect only shows after a later rebuild.
			registry.synthesizeModelEvents(windowName);

			sendJson(response, answer(control, failure, reply, null, "Upload on " + control.getClass().getName()));
		}
	}

	/**
	 * Refuses an upload that exceeds the configured limit: tells the user about the limit and
	 * answers the request with {@link HttpServletResponse#SC_REQUEST_ENTITY_TOO_LARGE}.
	 *
	 * @param control
	 *        The control the upload was sent for, whose window shows the notice.
	 * @param limit
	 *        The limit in bytes that was exceeded.
	 * @param cause
	 *        What exceeded the limit, for the log entry.
	 */
	private void rejectTooLarge(HttpServletResponse response, ReactCommandTarget control, long limit, String cause)
			throws IOException {
		rejectUpload(response, control, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
			UploadRejection.TOO_LARGE.message(List.of(), limit),
			"larger than the configured limit of " + limit + " bytes: " + cause);
	}

	/**
	 * Refuses an upload: tells the user why and answers the request with the given error status.
	 *
	 * <p>
	 * A refused upload is not a malfunction of the application but a regular outcome of the
	 * request, so it is logged at info level and the notice is shown as the plain message it is,
	 * rather than as the report of a failed command.
	 * </p>
	 *
	 * @param control
	 *        The control the upload was sent for, whose window shows the notice.
	 * @param status
	 *        The HTTP status the request is answered with.
	 * @param message
	 *        Why the upload is refused, shown to the user.
	 * @param cause
	 *        Why the upload is refused, for the log entry.
	 */
	private void rejectUpload(HttpServletResponse response, ReactCommandTarget control, int status, ResKey message,
			String cause) throws IOException {
		Logger.info("Upload refused, " + cause, ReactServlet.class);
		showUploadNotice(control, message);
		sendError(response, status, Resources.getInstance().getString(message));
	}

	/**
	 * Shows the given notice about a refused upload in the window of the given control.
	 *
	 * @param control
	 *        The control the refused upload was meant for.
	 * @param message
	 *        Why the upload was refused.
	 */
	private void showUploadNotice(ReactCommandTarget control, ResKey message) {
		ErrorSink sink = CommandErrors.errorSink(control);
		if (sink == null) {
			Logger.warn("No ErrorSink available to show upload notice: " + message, ReactServlet.class);
			return;
		}
		sink.showError(Fragments.message(message));
	}

	/**
	 * Handles the {@link #CMD_UPLOAD_REJECTED} global command: the client did not transmit files the
	 * user chose for the addressed control, so the notice the user must see is produced here.
	 */
	private void handleUploadRejected(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, String windowName, String controlId, Map<String, Object> arguments)
			throws IOException {
		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		ReactCommandTarget control = controlId != null ? window.queue().getControl(controlId) : null;
		Object reason = arguments != null ? arguments.get(ARG_REASON) : null;
		UploadRejection rejection = UploadRejection.fromWire(reason);
		if (rejection == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown reason of a refused upload: " + reason);
			return;
		}
		List<String> names = arguments.get(ARG_FILE_NAMES) instanceof Collection<?> values
			? values.stream().map(String::valueOf).toList()
			: List.of();
		Logger.info("Upload of " + names + " refused by the client: " + rejection.wireName(), ReactServlet.class);

		long limit = control instanceof UploadHandler handler ? handler.maxUploadSize() : UploadSupport.maxUploadSize();
		try (Interaction interaction = ReactWindowRegistry.forSession(session).beginInteraction()) {
			showUploadNotice(control, rejection.message(names, limit));
		}
		sendSuccess(response);
	}

	/**
	 * Handles the {@link #CMD_OPEN_URL_REFUSED} global command: the browser refused a window for an
	 * address the server asked the client to open, so the window offers it as a link instead.
	 */
	private void handleOpenUrlRefused(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, String windowName, Map<String, Object> arguments) throws IOException {
		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		Object url = arguments != null ? arguments.get(ARG_REFUSED_URL) : null;
		if (!(url instanceof String address)) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing argument: " + ARG_REFUSED_URL);
			return;
		}
		try (Interaction interaction = ReactWindowRegistry.forSession(session).beginInteraction()) {
			window.queue().offerRefusedUrl(address);
		}
		sendSuccess(response);
	}

	/**
	 * Handles the {@link #CMD_COPY_TEXT_OUTCOME} global command: the browser copied a text the server
	 * asked the client to copy, or refused to.
	 */
	private void handleCopyTextOutcome(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, String windowName, Map<String, Object> arguments) throws IOException {
		WindowContext window = resolveWindow(request, session, windowName);
		if (window.queue() == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown window: " + windowName);
			return;
		}
		Object keyArgument = arguments != null ? arguments.get(ARG_COPY_KEY) : null;
		if (!(keyArgument instanceof String key)) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing argument: " + ARG_COPY_KEY);
			return;
		}
		if (!(arguments.get(ARG_COPIED) instanceof Boolean copied)) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Missing argument: " + ARG_COPIED);
			return;
		}
		try (Interaction interaction = ReactWindowRegistry.forSession(session).beginInteraction()) {
			window.queue().handleCopyOutcome(key, copied.booleanValue());
		}
		sendSuccess(response);
	}

	/**
	 * Handles the {@link #CMD_REPORT_DISPLAY_CLASS} global command: the client reports the
	 * {@link DisplayClass} of its browser window when its page loads and whenever the window crosses
	 * the breakpoint.
	 *
	 * <p>
	 * The value is stored in the {@link DisplayClassModel} of the window's subsession, from where the
	 * displayed controls observe it and switch their presentation. An unknown value is refused and
	 * leaves the model as it is. The command belongs to no control, so it is not recorded.
	 * </p>
	 *
	 * <p>
	 * A page of a window the session does not know is told so with {@link #ERROR_CODE_STALE_UI}: it
	 * loads itself again and reports anew.
	 * </p>
	 */
	private void handleReportDisplayClass(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, String windowName, Map<String, Object> arguments) throws IOException {
		Object reported = arguments != null ? arguments.get(ARG_DISPLAY_CLASS) : null;
		DisplayClass displayClass = displayClass(reported);
		if (displayClass == null) {
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown display class: " + reported);
			return;
		}

		WindowContext window = resolveWindow(request, session, windowName);
		SSEUpdateQueue queue = window.queue();
		ReactWindowRegistry registry = ReactWindowRegistry.forSession(session);
		if (queue == null) {
			registry.reportStaleWindow(windowName, "Command '" + CMD_REPORT_DISPLAY_CLASS + "'");
			sendError(response, HttpServletResponse.SC_BAD_REQUEST, ERROR_CODE_STALE_UI,
				"Unknown window: " + windowName);
			return;
		}

		SubsessionWindow rootHandler = window.rootHandler();
		String answer;
		try (Interaction interaction = registry.beginInteraction()) {
			// A presentation built for the new class shows the current state of the knowledge base, see
			// handleCommand(HttpServletRequest, HttpServletResponse, HttpSession).
			registry.synthesizeModelEvents(windowName);

			ReactControl root = queue.getRootControl();
			Throwable failure = null;
			boolean updateBefore = rootHandler != null ? rootHandler.enableUpdate(true) : false;
			try {
				DisplayClassModel.forCurrentSubSession().setDisplayClass(displayClass);
			} catch (RuntimeException | Error ex) {
				failure = ex;
			} finally {
				if (rootHandler != null) {
					rootHandler.enableUpdate(updateBefore);
				}
			}
			forwardPendingUpdates(window.displayContext(), rootHandler, queue, root);
			registry.synthesizeModelEvents(windowName);
			answer = answer(root, failure, null, null, "Switching to display class " + displayClass.getExternalName());
		}
		// See handleCommand(HttpServletRequest, HttpServletResponse, HttpSession).
		response.setHeader(LAST_EVENT_HEADER, Long.toString(queue.lastSeq()));
		sendJson(response, answer);
	}

	/**
	 * The {@link #ARG_FOCUS_COUNT} of the given arguments, {@code 0} if there is none.
	 */
	private static int focusCount(Map<String, Object> arguments) {
		Object count = arguments == null ? null : arguments.get(ARG_FOCUS_COUNT);
		return count instanceof Number number ? number.intValue() : 0;
	}

	/**
	 * The {@link DisplayClass} of the given {@link DisplayClass#getExternalName() name}, {@code null} if there is none.
	 */
	private static DisplayClass displayClass(Object name) {
		for (DisplayClass displayClass : DisplayClass.values()) {
			if (displayClass.getExternalName().equals(name)) {
				return displayClass;
			}
		}
		return null;
	}

	/**
	 * Installs the subsession context for the given window name.
	 *
	 * <p>
	 * The {@link TLSubSessionContext} is created by the <code>ViewServlet</code> when the React
	 * page is first rendered and is stored in the {@link TLSessionContext} under the window name.
	 * This method looks it up and installs it on the {@link DisplayContext} so that
	 * {@link com.top_logic.util.TLContext#getContext()} is available while the request evaluates
	 * anything against the window's controls.
	 * </p>
	 *
	 * <p>
	 * A handler addressing a window reaches this through
	 * {@link #resolveWindow(HttpServletRequest, HttpSession, String)}, which pairs the subsession
	 * with the window's {@link SSEUpdateQueue}. {@link #handleI18N(HttpServletRequest, HttpServletResponse)}
	 * calls it directly, since it resolves resources of the window's locale without addressing any
	 * of its controls.
	 * </p>
	 *
	 * @return The {@link SubsessionWindow} if found, or {@code null}. The handler is only present
	 *         for windows that use the traditional layout engine.
	 */
	private SubsessionWindow installSubSession(DisplayContext displayContext, String windowName) {
		return ReactWindowReplay.installSubSession(displayContext, windowName);
	}

	/**
	 * Forwards any pending side effects from command execution via SSE.
	 *
	 * <p>
	 * This includes {@link InfoService} messages and pending repaints from traditional (legacy)
	 * controls whose models were modified during the React command or upload.
	 * </p>
	 */
	@SuppressWarnings("unchecked")
	private void forwardPendingUpdates(DisplayContext displayContext, SubsessionWindow rootHandler,
			SSEUpdateQueue queue, ReactCommandTarget control) {
		// Forward InfoService messages.
		if (displayContext.isSet(InfoService.INFO_SERVICE_ENTRIES)) {
			List<HTMLFragment> entries = displayContext.get(InfoService.INFO_SERVICE_ENTRIES);
			if (!entries.isEmpty()) {
				ErrorSink errorSink = CommandErrors.errorSink(control);
				if (errorSink != null) {
					forwardToErrorSink(entries, errorSink);
				} else {
					String jsCode = InfoServiceXMLStringConverter.getJSInvocation(displayContext, entries);
					queue.enqueue(JSSnipplet.create().setCode(jsCode));
				}
			}
		}

		// Collect and forward pending legacy control repaints.
		forwardLegacyControlUpdates(displayContext, rootHandler, queue);
	}

	private void forwardToErrorSink(List<HTMLFragment> entries, ErrorSink errorSink) {
		for (HTMLFragment entry : entries) {
			if (entry instanceof DefaultInfoServiceItem item) {
				HTMLFragment message = item.getMessage();
				String kindOfClass = item.getKindOfClass();

				if (InfoService.ERROR_CSS.equals(kindOfClass)) {
					errorSink.showError(message);
				} else if (InfoService.WARNING_CSS.equals(kindOfClass)) {
					errorSink.showWarning(message);
				} else {
					errorSink.showInfo(message);
				}
			} else {
				Logger.warn("InfoService entry is not a DefaultInfoServiceItem, cannot forward to ErrorSink: "
					+ entry.getClass().getName(), ReactServlet.class);
			}
		}
	}

	/**
	 * Collects the pending {@link SubsessionWindow#revalidate updates} of a window displaying layouts and
	 * forwards them as SSE events.
	 *
	 * <p>
	 * Each {@link ClientAction} is converted to its SSE equivalent <em>inside</em> the
	 * {@link SSEForwardingUpdateWriter#add(ClientAction)} callback, because at that point the
	 * {@link DisplayContext#getExecutionScope() execution scope} is still set to the control's
	 * {@link com.top_logic.layout.ControlScope} by
	 * {@link SubsessionWindow#revalidate(DisplayContext, UpdateWriter)}.
	 * Rendering the fragment later (after the scope is restored) would cause an "already attached
	 * to another scope" crash.
	 * </p>
	 */
	private void forwardLegacyControlUpdates(DisplayContext displayContext, SubsessionWindow rootHandler,
			SSEUpdateQueue queue) {
		if (rootHandler == null) {
			return;
		}

		SSEForwardingUpdateWriter forwarder =
			new SSEForwardingUpdateWriter(displayContext, new TagWriter(new StringWriter()), "UTF-8", null, queue);
		rootHandler.revalidate(displayContext, forwarder);
	}

	private void sendSuccess(HttpServletResponse response) throws IOException {
		sendAnswer(response, null);
	}

	/**
	 * Answers a processed request with {@link ReactCommandAnswer#FIELD_SUCCESS} and the fields of
	 * the given reply.
	 *
	 * @param reply
	 *        The reply to write into the answer, <code>null</code> for none.
	 */
	private void sendAnswer(HttpServletResponse response, DataObject reply) throws IOException {
		sendJson(response, ReactCommandAnswer.success(reply));
	}

	/**
	 * Writes the given JSON answer.
	 */
	private static void sendJson(HttpServletResponse response, String answer) throws IOException {
		PrintWriter writer = response.getWriter();
		writer.write(answer);
		writer.flush();
	}

	/**
	 * Answers a {@link #CMD_NAVIGATE_TO_ROUTE} command whose URL the display does not take up,
	 * naming the page the display is left on.
	 *
	 * @param currentUrl
	 *        The URL of that page, as {@link RouteManager#currentUrl()} composes it.
	 */
	private void sendRefused(HttpServletResponse response, String currentUrl) throws IOException {
		sendAnswer(response, RouteRefusal.create().setRefused(true).setCurrentUrl(currentUrl));
	}

	private void sendError(HttpServletResponse response, int status, String message) throws IOException {
		sendError(response, status, null, message);
	}

	/**
	 * Answers a request whose addressed control is not displayed in a window that still has its
	 * controls, see {@link #ERROR_CODE_CONTROL_GONE}.
	 */
	private void sendControlNotFound(HttpServletResponse response, String controlId) throws IOException {
		sendError(response, HttpServletResponse.SC_NOT_FOUND, ERROR_CODE_CONTROL_GONE,
			"Control not found: " + controlId);
	}

	/**
	 * Writes a JSON error response, optionally carrying a machine-readable error code the client
	 * dispatches on (e.g. {@link #ERROR_CODE_STALE_UI}).
	 *
	 * <p>
	 * The servlets of the React client ({@link SSEServlet}, {@link PollServlet}) answer with it as
	 * well, so that the client tells an answer of the application from one of the servlet container
	 * or a proxy.
	 * </p>
	 *
	 * @param errorCode
	 *        The machine-readable code identifying the error condition, or {@code null} for errors
	 *        the client only logs.
	 */
	static void sendError(HttpServletResponse response, int status, String errorCode, String message)
			throws IOException {
		response.setStatus(status);
		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");
		sendJson(response, ReactCommandAnswer.failure(errorCode, message));
	}

	/**
	 * An {@link UpdateWriter} that converts each {@link ClientAction} to an SSE event immediately
	 * inside {@link #add(ClientAction)}.
	 *
	 * <p>
	 * This is critical for correctness: during {@code add()}, the {@link DisplayContext} still has
	 * the correct {@link com.top_logic.layout.ControlScope execution scope} set by
	 * {@link SubsessionWindow#revalidate(DisplayContext, UpdateWriter)}.
	 * Rendering a {@link DOMModification#getFragment() fragment} at this point calls
	 * attaching to a scope, which sees the
	 * same scope the control is already attached to and returns without error. Deferring the
	 * rendering to after revalidation would cause an "already attached to another scope" crash.
	 * </p>
	 */
	static class SSEForwardingUpdateWriter extends UpdateWriter {

		private final SSEUpdateQueue _queue;

		SSEForwardingUpdateWriter(DisplayContext context, TagWriter out, String encoding, Integer sequence,
				SSEUpdateQueue queue) {
			super(context, out, encoding, sequence);
			_queue = queue;
		}

		@Override
		public void add(ClientAction action) {
			if (action == null) {
				return;
			}

			DisplayContext context = getDisplayContext();
			SSEEvent event = toSSEEvent(context, action);
			if (event != null) {
				_queue.enqueue(event);
			}
		}

		private SSEEvent toSSEEvent(DisplayContext context, ClientAction action) {
			// DOMModification subtypes: render the fragment to HTML while the scope is correct.
			if (action instanceof DOMModification) {
				DOMModification mod = (DOMModification) action;
				String elementId = mod.getElementID();
				String html = renderFragment(context, mod.getFragment());

				if (action instanceof ElementReplacement) {
					return com.top_logic.layout.react.protocol.ElementReplacement.create()
						.setElementId(elementId)
						.setHtml(html);
				}
				if (action instanceof ContentReplacement) {
					return com.top_logic.layout.react.protocol.ContentReplacement.create()
						.setElementId(elementId)
						.setHtml(html);
				}
				if (action instanceof RangeReplacement) {
					RangeReplacement range = (RangeReplacement) action;
					return com.top_logic.layout.react.protocol.RangeReplacement.create()
						.setStartId(elementId)
						.setStopId(range.getStopID())
						.setHtml(html);
				}
				if (action instanceof FragmentInsertion) {
					FragmentInsertion insertion = (FragmentInsertion) action;
					return com.top_logic.layout.react.protocol.FragmentInsertion.create()
						.setElementId(elementId)
						.setPosition(insertion.getPosition())
						.setHtml(html);
				}
			}

			// PropertyUpdate: evaluate DynamicText value to string.
			if (action instanceof PropertyUpdate) {
				PropertyUpdate propUpdate = (PropertyUpdate) action;
				String value = evaluateDynamicText(context, propUpdate.getValue());
				return com.top_logic.layout.react.protocol.PropertyUpdate.create()
					.setElementId(propUpdate.getElementID())
					.addProperty(Property.create()
						.setName(propUpdate.getProperty())
						.setValue(value));
			}

			// CssClassUpdate: evaluate CSS class content to string.
			if (action instanceof AbstractCssClassUpdate) {
				AbstractCssClassUpdate cssUpdate = (AbstractCssClassUpdate) action;
				String cssClasses = "";
				try {
					cssClasses = cssUpdate.getCssClasses(context);
				} catch (IOException ex) {
					Logger.error("Failed to evaluate CSS class update.", ex, ReactServlet.class);
				}
				return com.top_logic.layout.react.protocol.CssClassUpdate.create()
					.setElementId(cssUpdate.getElementID())
					.setCssClass(cssClasses);
			}

			// JSFunctionCall: extract fields and serialize arguments as JSON.
			if (action instanceof JSFunctionCall) {
				JSFunctionCall call = (JSFunctionCall) action;
				String argsJson;
				try {
					argsJson = JSON.toString(Arrays.asList(call.getArguments()));
				} catch (Exception ex) {
					Logger.error("Failed to serialize JSFunctionCall arguments.", ex, ReactServlet.class);
					argsJson = "[]";
				}
				return FunctionCall.create()
					.setElementId(call.getElementID())
					.setFunctionRef(call.getFunctionReference())
					.setFunctionName(call.getFunctionName())
					.setArguments(argsJson);
			}

			// JSSnipplet: evaluate code or code fragment.
			if (action instanceof com.top_logic.base.services.simpleajax.JSSnipplet) {
				com.top_logic.base.services.simpleajax.JSSnipplet snipplet =
					(com.top_logic.base.services.simpleajax.JSSnipplet) action;
				String code;
				DynamicText codeFragment = snipplet.getCodeFragment();
				if (codeFragment != null) {
					code = evaluateDynamicText(context, codeFragment);
				} else {
					code = snipplet.getCode();
				}
				return JSSnipplet.create().setCode(code);
			}

			Logger.warn("Unsupported legacy ClientAction type for SSE forwarding: " + action.getClass().getName(),
				ReactServlet.class);
			return null;
		}

		private String renderFragment(DisplayContext context, HTMLFragment fragment) {
			StringWriter sw = new StringWriter();
			TagWriter tw = new TagWriter(sw);
			try {
				fragment.write(context, tw);
				tw.flush();
			} catch (IOException ex) {
				Logger.error("Failed to render legacy control fragment.", ex, ReactServlet.class);
				return "";
			}
			return sw.toString();
		}

		private String evaluateDynamicText(DisplayContext context, DynamicText text) {
			StringBuilder sb = new StringBuilder();
			try {
				text.append(context, sb);
			} catch (IOException ex) {
				Logger.error("Failed to evaluate DynamicText.", ex, ReactServlet.class);
			}
			return sb.toString();
		}
	}

}
