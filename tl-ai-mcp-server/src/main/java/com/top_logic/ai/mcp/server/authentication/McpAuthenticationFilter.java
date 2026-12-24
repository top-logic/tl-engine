/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.authentication;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.discovery.McpConnectionGuide;
import com.top_logic.ai.mcp.server.discovery.ServerCardResource;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.access.AgentEndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.service.openapi.server.authentication.conf.EndpointCredential;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;

import io.modelcontextprotocol.spec.HttpHeaders;

/**
 * Authenticates every request to {@code /mcp/*} and gives it the account it acts as.
 *
 * <p>
 * The MCP specification requires authorization on <em>every</em> HTTP request from client to server,
 * not only on {@code initialize}, so this is a per-request filter and not a session check. The
 * mechanism is whatever the deployment configured - see {@link EndpointAuthentication}; the challenge and
 * the status code on a failure come from the framework's own {@code ResponseEnhancer}, so a basic
 * scheme answers {@code 401} with {@code WWW-Authenticate: Basic} and a bearer scheme with
 * {@code WWW-Authenticate: Bearer ... error="invalid_token"}. The body of such an answer is plain
 * text ({@link PlainTextErrorResponse}): the scheme's message and, for a {@code 401}, where the
 * client reads how to connect and which credentials are accepted ({@link McpConnectionGuide}).
 * </p>
 *
 * <p>
 * The one request served without a credential is the server card
 * ({@link ServerCardResource#isPublicRequest(HttpServletRequest)}), which a client reads to learn
 * how to connect.
 * </p>
 *
 * <p>
 * An MCP client has no browser login and no window, so its identity cannot come from a session
 * cookie as a browser's does: it needs a credential on the request.
 * </p>
 *
 * <h2>What it establishes for the rest of the request</h2>
 *
 * <ul>
 * <li>The account is bound to the thread ({@link McpCallerContext}) and the {@code TLContext} of that
 * account is opened around the rest of the chain. The session-based MCP server is built with
 * {@code immediateExecution(true)}, and the stateless transport resolves a request blocking on the
 * calling thread, so on both paths the protocol handlers run on this very thread while the
 * transport blocks it - which is what makes a filter the right place for this. The interaction
 * belongs to the request, so a tool finds the absolute address of the application in
 * {@link DiscoveryContext#current()}.</li>
 * <li>The account that opened an MCP session owns it ({@link McpSessionPrincipals}). Without that,
 * two accounts holding valid credentials could take turns on one {@code mcp-session-id}. A request of
 * the stateless protocol revision ({@link MCPTransportServlet#isStatelessRequest(HttpServletRequest)})
 * has no session, so session ownership is neither checked nor recorded for it.</li>
 * </ul>
 *
 * <h2>What it refuses</h2>
 *
 * <ul>
 * <li>A request with no valid credential - with the framework's challenge.</li>
 * <li>A credential that authenticates but names no application account. The framework reads an empty
 * {@code user-id} on a secret as "process this in system context", which is the engine's super-user
 * bypass; for this endpoint that is never right, so it is refused rather than honoured.</li>
 * <li>A request for a session another account opened.</li>
 * <li>A request whose thread already carries a TopLogic interaction. The request needs an
 * interaction of its own: in the one of somebody else it would run in a session that belongs to
 * them. Nothing in the shipped deployment produces this - {@code MCPTransportServlet} is a plain
 * {@code HttpServlet} - and the check is here because the failure it prevents is an identity
 * confusion that no test would catch by accident.</li>
 * </ul>
 */
public class McpAuthenticationFilter implements Filter {

	@Override
	public void init(FilterConfig filterConfig) throws ServletException {
		// Nothing to initialize: the authenticator belongs to the service, which is started and
		// stopped independently of this filter.
	}

	@Override
	public void destroy() {
		// Nothing to clean up.
	}

	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		MCPServerService service = MCPServerService.getInstance();
		if (service == null) {
			// The service is off - the shipped state. Let the servlet answer, because its 503 names
			// the module an administrator has to enable.
			chain.doFilter(request, response);
			return;
		}

		HttpServletRequest req = (HttpServletRequest) request;
		if (ServerCardResource.isPublicRequest(req)) {
			// The server card is what a client reads before it has a credential.
			chain.doFilter(request, response);
			return;
		}

		guard(service.getAuthenticator(), service.getCredentials(), service.getSessionPrincipals(),
			req, (HttpServletResponse) response, chain);
	}

	/**
	 * Decides and serves one request against the given authenticator and session ownership.
	 *
	 * <p>
	 * Separated from {@link #doFilter} so that the decisions can be exercised without a started
	 * {@link MCPServerService}: everything that matters here is a function of the authenticator, the
	 * session map and the request. Public rather than package-visible because the tests that need a
	 * real {@code Person} - and therefore a booted application - live in {@code tl-ai-demo}'s
	 * security test bed.
	 * </p>
	 *
	 * @param credentials
	 *        How a client presents the credentials the authenticator accepts; named in the answer to
	 *        a request without a valid credential.
	 */
	public static void guard(Authenticator authenticator, List<EndpointCredential> credentials,
			McpSessionPrincipals sessions,
			HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
			throws IOException, ServletException {
		if (ThreadContextManager.getInteraction() != null) {
			refuse(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
				"a TopLogic interaction is already bound to the request thread",
				message(I18NConstants.ERROR_INTERACTION_ALREADY_BOUND));
			return;
		}

		EndpointAuthentication.Caller caller;
		try {
			caller = EndpointAuthentication.resolve(authenticator, req, resp, McpAuthenticationFilter.class);
		} catch (AuthenticationFailure ex) {
			// The failure carries the scheme's own challenge and status code. Its message is resolved
			// in the log locale, and so is the guidance, so that the answer is in one language.
			PlainTextErrorResponse answer = new PlainTextErrorResponse(resp);
			ex.enhanceResponse(answer, req.getRequestURI());
			answer.complete(status -> status == HttpServletResponse.SC_UNAUTHORIZED
				? McpConnectionGuide.unauthorizedGuidance(credentials, DiscoveryContext.fromRequest(req),
					Resources.getLogInstance())
				: null);
			return;
		}

		if (caller == null) {
			refuse(resp, HttpServletResponse.SC_FORBIDDEN, "no account for the credential",
				message(I18NConstants.ERROR_NO_ACCOUNT_FOR_CREDENTIAL));
			return;
		}

		boolean stateless = MCPTransportServlet.isStatelessRequest(req);
		String sessionId = stateless ? null : req.getHeader(HttpHeaders.MCP_SESSION_ID);
		if (sessionId != null && !sessions.mayUse(sessionId, caller.name())) {
			refuse(resp, HttpServletResponse.SC_FORBIDDEN,
				"account '" + caller.name() + "' on a foreign MCP session",
				message(I18NConstants.ERROR_SESSION_BELONGS_TO_ANOTHER_ACCOUNT));
			return;
		}

		serve(req, resp, chain, caller, stateless ? null : sessions, sessionId);
	}

	/**
	 * Runs the rest of the chain as {@code caller}, and maintains that account's session ownership.
	 *
	 * @param sessions
	 *        The session ownership to maintain, <code>null</code> for a request that has no session.
	 */
	private static void serve(HttpServletRequest req, HttpServletResponse resp, FilterChain chain,
			EndpointAuthentication.Caller caller, McpSessionPrincipals sessions, String requestedSession)
			throws IOException, ServletException {
		Set<String> toolGroups = AgentEndpointAuthentication.toolGroups(caller.scopes());
		McpCallerContext.<Void, IOException, ServletException> withCaller(caller.account(), toolGroups,
			() -> TLContextManager.<Void, IOException, ServletException> inPersonContext(caller.account(),
				req.getServletContext(), req, resp, () -> {
					chain.doFilter(req, resp);
					return null;
				}));

		// After the chain, because only then does an initialize request have a session id: the
		// transport creates the session while handling the request and writes the id into the
		// response.
		if (sessions == null) {
			return;
		}
		String openedSession = resp.getHeader(HttpHeaders.MCP_SESSION_ID);
		if (openedSession != null) {
			sessions.bind(openedSession, caller.name());
		}
		if (requestedSession != null && "DELETE".equals(req.getMethod())) {
			sessions.release(requestedSession);
		}
	}

	/**
	 * Answers a request this filter will not pass on.
	 *
	 * @param logged
	 *        What to write to the log - the technical reason, which is not always what the caller is
	 *        told.
	 * @param sent
	 *        The message for the caller.
	 */
	private static void refuse(HttpServletResponse resp, int status, String logged, String sent) throws IOException {
		Logger.info("Refused an MCP request (" + status + "): " + logged, McpAuthenticationFilter.class);
		resp.sendError(status, sent);
	}

	/**
	 * The given message in the application's own language.
	 *
	 * <p>
	 * The system locale, not the caller's: there is no session to read a locale from at this point,
	 * and the recipient is an operator reading an HTTP error, not an interactive user.
	 * </p>
	 */
	private static String message(ResKey key) {
		return Resources.getSystemInstance().getString(key);
	}
}
