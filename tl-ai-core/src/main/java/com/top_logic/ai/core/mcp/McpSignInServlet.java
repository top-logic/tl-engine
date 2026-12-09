/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;

import net.minidev.json.JSONObject;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.ai.core.SignedInContentServlet;
import com.top_logic.ai.core.mcp.McpServerRegistry.OAuthCompletion;
import com.top_logic.ai.core.mcp.McpServerRegistry.OAuthOutcome;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.Resources;

/**
 * The address to which the authorization server of an MCP server sends the browser back after a
 * person signed in there with OAuth (the redirect URI <code>/mcp-sign-in/callback</code>).
 *
 * <p>
 * The administrator registers this address at the service. The browser comes back with the
 * parameters of the authorization response. The sign-in completes only in the session of the
 * person who started it (see {@link McpServerRegistry#completeOAuthSignIn}). The answer is a page
 * that tells the person the outcome and closes its window after a successful sign-in.
 * </p>
 *
 * <p>
 * Neither the page nor the log holds the state, the code or a token. The page is not cached, and
 * it sends no referrer, since the address of the request holds the code.
 * </p>
 *
 * @see OAuthSignIn
 */
public class McpSignInServlet extends SignedInContentServlet {

	/**
	 * The address of the return from the authorization server, relative to the context path of
	 * the application.
	 */
	public static final String CALLBACK_PATH = "/mcp-sign-in/callback";

	/**
	 * The path of the client metadata document of the application, below its context path.
	 *
	 * <p>
	 * Its address is the client ID of the application at an authorization server that accepts
	 * client metadata documents, see {@link OAuthSignIn}. The authorization server reads it without
	 * a session.
	 * </p>
	 */
	public static final String CLIENT_PATH = "/mcp-sign-in/client";

	private static final String CLIENT = "/client";

	/** The path of {@link #CALLBACK_PATH} below the mapping of this servlet. */
	private static final String CALLBACK = "/callback";

	/** Parameter of the authorization response with the state of the login. */
	private static final String STATE_PARAM = "state";

	/** Parameter of the authorization response with the code. */
	private static final String CODE_PARAM = "code";

	/** Parameter of the authorization response with its issuer (RFC 9207). */
	private static final String ISSUER_PARAM = "iss";

	/** Parameter of an error response of the authorization server. */
	private static final String ERROR_PARAM = "error";

	/** The script that closes the window of the page after a successful sign-in. */
	private static final String CLOSE_SCRIPT = "window.close();";

	/** Allows the {@link #CLOSE_SCRIPT} and nothing else. */
	private static final String CONTENT_SECURITY_POLICY =
		"default-src 'none'; script-src '" + sha256(CLOSE_SCRIPT) + "'; base-uri 'none'; form-action 'none'";

	@Override
	protected String subSessionName() {
		return "mcp-sign-in";
	}

	/**
	 * The browser comes back from another site, in a window of its own: a redirect to the start page
	 * would lose the response. A browser that sends no cookie gets the page that says so.
	 */
	@Override
	protected boolean isCookieCheckRequired() {
		return false;
	}

	@Override
	protected void handleNoSession(HttpServletRequest request, HttpServletResponse response)
			throws IOException, ServletException {
		if (CLIENT.equals(request.getPathInfo())) {
			clientDocument(request, response);
			return;
		}
		Logger.info("Refused the return from an OAuth sign-in: no session.", McpSignInServlet.class);
		page(response, HttpServletResponse.SC_UNAUTHORIZED, I18NConstants.OAUTH_SIGN_IN_NO_LOGIN, false);
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
		if (CLIENT.equals(request.getPathInfo())) {
			clientDocument(request, response);
			return;
		}
		if (!CALLBACK.equals(request.getPathInfo())) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}
		Person person = account(request);
		if (person == null) {
			Logger.info("Refused the return from an OAuth sign-in: nobody is logged in.", McpSignInServlet.class);
			page(response, HttpServletResponse.SC_UNAUTHORIZED, I18NConstants.OAUTH_SIGN_IN_NO_LOGIN, false);
			return;
		}
		McpServerRegistry registry = registry();
		if (registry == null) {
			page(response, HttpServletResponse.SC_NOT_FOUND, I18NConstants.OAUTH_SIGN_IN_UNKNOWN, false);
			return;
		}
		OAuthCompletion completion = registry.completeOAuthSignIn(person, request.getParameter(STATE_PARAM),
			request.getParameter(CODE_PARAM), request.getParameter(ISSUER_PARAM), request.getParameter(ERROR_PARAM));
		boolean signedIn = completion.outcome() == OAuthOutcome.SIGNED_IN;
		page(response, status(completion.outcome()), completion.message(), signedIn);
	}

	/**
	 * Writes the client metadata document of the application: a public client with the callback of
	 * this servlet as its only redirect URI.
	 */
	private static void clientDocument(HttpServletRequest request, HttpServletResponse response) throws IOException {
		DiscoveryContext discovery = DiscoveryContext.fromRequest(request);
		String redirectUri = discovery.url(CALLBACK_PATH);
		JSONObject document = new JSONObject();
		document.put("client_id", discovery.url(CLIENT_PATH));
		document.put("client_name", URI.create(redirectUri).getHost());
		document.put("redirect_uris", List.of(redirectUri));
		document.put("grant_types", List.of("authorization_code", "refresh_token"));
		document.put("response_types", List.of("code"));
		document.put("token_endpoint_auth_method", "none");
		response.setStatus(HttpServletResponse.SC_OK);
		response.setContentType("application/json; charset=utf-8");
		response.setHeader("X-Content-Type-Options", "nosniff");
		response.getWriter().write(document.toJSONString());
	}

	/**
	 * The registry whose logins the returns complete, <code>null</code> if the MCP client runs
	 * not.
	 */
	protected McpServerRegistry registry() {
		return McpServerRegistry.Module.INSTANCE.isActive() ? McpServerRegistry.getInstance() : null;
	}

	private static int status(OAuthOutcome outcome) {
		switch (outcome) {
			case SIGNED_IN:
			case CANCELLED:
				return HttpServletResponse.SC_OK;
			case OTHER_ACCOUNT:
				return HttpServletResponse.SC_FORBIDDEN;
			case UNKNOWN:
			case FAILED:
				return HttpServletResponse.SC_BAD_REQUEST;
		}
		throw new IllegalArgumentException("No such outcome: " + outcome);
	}

	/**
	 * Writes the page that tells the person the outcome.
	 *
	 * @param close
	 *        Whether the page closes its window.
	 */
	private static void page(HttpServletResponse response, int status, ResKey message, boolean close)
			throws IOException {
		Resources resources = Resources.getInstance();
		String title = resources.getString(I18NConstants.OAUTH_SIGN_IN_TITLE);
		String text = resources.getString(message);
		response.setStatus(status);
		response.setContentType("text/html; charset=utf-8");
		response.setHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY);
		response.setHeader("X-Content-Type-Options", "nosniff");
		response.setHeader("Cache-Control", "no-store");
		response.setHeader("Referrer-Policy", "no-referrer");
		StringBuilder html = new StringBuilder()
			.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
			.append("<title>").append(TagUtil.encodeXML(title)).append("</title></head><body>")
			.append("<h1>").append(TagUtil.encodeXML(title)).append("</h1>")
			.append("<p>").append(TagUtil.encodeXML(text)).append("</p>");
		if (close) {
			html.append("<script>").append(CLOSE_SCRIPT).append("</script>");
		}
		html.append("</body></html>");
		PrintWriter out = response.getWriter();
		out.write(html.toString());
	}

	private static String sha256(String script) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(script.getBytes(StandardCharsets.UTF_8));
			return "sha256-" + Base64.getEncoder().encodeToString(hash);
		} catch (NoSuchAlgorithmException ex) {
			// Every Java platform has SHA-256.
			throw new IllegalStateException(ex);
		}
	}

}
