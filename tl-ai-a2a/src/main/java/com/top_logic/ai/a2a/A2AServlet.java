/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.ai.a2a.A2AService.ExposedAgentConfig;
import com.top_logic.ai.a2a.protocol.ArtifactRef;
import com.top_logic.ai.a2a.protocol.Json;
import com.top_logic.ai.a2a.server.A2ARequestHandler;
import com.top_logic.basic.Logger;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.EndpointAuthentication;
import com.top_logic.ai.core.access.AgentEndpointAuthentication;
import com.top_logic.util.TLContextManager;

/**
 * The HTTP side of {@link A2AService}.
 *
 * <ul>
 * <li>{@code GET /.well-known/agent-card.json}, {@code GET /a2a/{agent}/agent-card.json} (also below
 * {@code .well-known/}) - agent cards, public; the first form names the first exposed agent.</li>
 * <li>{@code POST /a2a/{agent}} - JSON-RPC 2.0, a credential required.</li>
 * <li>{@code GET /a2a-artifacts?ref=...&section=...} - an artifact by reference, a credential
 * required.</li>
 * </ul>
 */
public class A2AServlet extends HttpServlet {

	/**
	 * The context-relative path below which the agents are served: {@link #agentPath(String)}.
	 */
	public static final String ENDPOINT = "/a2a";

	/**
	 * The file name of an agent card, see {@link #agentCardPath(String)}.
	 */
	public static final String AGENT_CARD = "agent-card.json";

	/**
	 * The directory of well-known resources, that also holds the card of the first exposed agent.
	 */
	public static final String WELL_KNOWN = ".well-known";

	private static final Pattern CARD = Pattern.compile(Pattern.quote(ENDPOINT + '/') + "([^/]+)/(?:"
		+ Pattern.quote(WELL_KNOWN + '/') + ")?" + Pattern.quote(AGENT_CARD));

	/**
	 * The context-relative path of the JSON-RPC endpoint of the exposed agent with the given
	 * {@link A2AService.ExposedAgentConfig#getPath() path}.
	 */
	public static String agentPath(String agent) {
		return ENDPOINT + '/' + agent;
	}

	/**
	 * The context-relative path of the card of the exposed agent with the given
	 * {@link A2AService.ExposedAgentConfig#getPath() path}.
	 */
	public static String agentCardPath(String agent) {
		return agentPath(agent) + '/' + AGENT_CARD;
	}

	@Override
	protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		A2AService service = service(resp);
		if (service == null) {
			return;
		}
		String path = path(req);
		if (path.equals("/a2a-artifacts")) {
			artifact(service, req, resp);
			return;
		}
		Matcher card = CARD.matcher(path);
		ExposedAgentConfig agent = card.matches() ? service.exposedAgent(card.group(1))
			: path.equals('/' + WELL_KNOWN + '/' + AGENT_CARD) ? service.getConfig().getAgents().stream().findFirst().orElse(null)
			: null;
		if (agent == null) {
			error(resp, HttpServletResponse.SC_NOT_FOUND, "No such A2A agent.");
			return;
		}
		String host = req.getHeader("Host");
		String base = req.getScheme() + "://" + (host == null ? req.getServerName() + ":" + req.getServerPort() : host)
			+ req.getContextPath();
		json(resp, HttpServletResponse.SC_OK, Json.write(service.agentCard(agent, base)));
	}

	@Override
	protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
		A2AService service = service(resp);
		if (service == null) {
			return;
		}
		String path = path(req);
		String prefix = ENDPOINT + '/';
		String agent = path.startsWith(prefix) ? path.substring(prefix.length()) : "";
		if (agent.isEmpty() || agent.contains("/")) {
			error(resp, HttpServletResponse.SC_NOT_FOUND, "POST to /a2a/{agent}.");
			return;
		}
		EndpointAuthentication.Caller caller = authenticate(service, req, resp);
		if (caller == null) {
			return;
		}
		String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		Set<String> toolGroups = AgentEndpointAuthentication.toolGroups(caller.scopes());
		service.handler().handle(body, req.getHeader("A2A-Version"), caller.name(), toolGroups, agent,
			new Transport(resp));
	}

	private static A2AService service(HttpServletResponse resp) throws IOException {
		A2AService service = A2AService.getInstance();
		if (service == null) {
			error(resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "The A2A service is not running.");
		}
		return service;
	}

	/**
	 * The account the request's credential names, or <code>null</code> after the refusal was sent. A
	 * credential that names no account is refused, as on the MCP endpoint: the agent runs act as the
	 * resolved account, never in system context.
	 */
	private static EndpointAuthentication.Caller authenticate(A2AService service, HttpServletRequest req,
			HttpServletResponse resp) throws IOException {
		EndpointAuthentication.Caller caller;
		try {
			caller = EndpointAuthentication.resolve(service.authenticator(), req, resp, A2AServlet.class);
		} catch (AuthenticationFailure ex) {
			Logger.info("Refused an A2A request to " + req.getRequestURI() + ": " + ex.getMessage(), A2AServlet.class);
			ex.enhanceResponse(resp, req.getRequestURI());
			return null;
		}
		if (caller == null) {
			error(resp, HttpServletResponse.SC_FORBIDDEN, "The credential names no account.");
		}
		return caller;
	}

	/**
	 * {@code GET /a2a-artifacts}: one artifact of this application, or one section of it, read in the
	 * caller's {@code TLContext}, so an {@link A2AArtifactSource} reads with the caller's rights.
	 */
	private static void artifact(A2AService service, HttpServletRequest req, HttpServletResponse resp)
			throws IOException {
		EndpointAuthentication.Caller caller = authenticate(service, req, resp);
		if (caller == null) {
			return;
		}
		ArtifactRef ref = ArtifactRef.parse(req.getParameter("ref"));
		if (ref == null) {
			error(resp, HttpServletResponse.SC_BAD_REQUEST, "Parameter ref must be tl-artifact://<app>/<kind>/<id>.");
			return;
		}
		Map<String, Object> answer = TLContextManager.<Map<String, Object>, RuntimeException, RuntimeException> inPersonContext(
			caller.account(), () -> A2AService.artifactResponse(service.resolveArtifact(ref, caller.name()), ref,
				req.getParameter("section")));
		if (!answer.containsKey("error")) {
			service.observeFetch(A2AExchange.Direction.INCOMING, null, caller.name(), ref, req.getParameter("section"), null);
		}
		json(resp, answer.containsKey("error") ? HttpServletResponse.SC_NOT_FOUND : HttpServletResponse.SC_OK,
			Json.write(answer));
	}

	private static String path(HttpServletRequest req) {
		return (req.getServletPath() == null ? "" : req.getServletPath())
			+ (req.getPathInfo() == null ? "" : req.getPathInfo());
	}

	private static void json(HttpServletResponse resp, int status, String json) throws IOException {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		resp.setStatus(status);
		resp.setContentType("application/json;charset=UTF-8");
		resp.setContentLength(body.length);
		resp.getOutputStream().write(body);
	}

	private static void error(HttpServletResponse resp, int status, String message) throws IOException {
		json(resp, status, Json.write(Json.map("error", message)));
	}

	/**
	 * Hands the JSON-RPC handler's answers to the HTTP response.
	 */
	private record Transport(HttpServletResponse resp) implements A2ARequestHandler.Transport {

		@Override
		public void sendJson(String json) throws IOException {
			json(resp, HttpServletResponse.SC_OK, json);
		}

		@Override
		public A2ARequestHandler.EventSink openStream() throws IOException {
			resp.setStatus(HttpServletResponse.SC_OK);
			resp.setContentType("text/event-stream;charset=UTF-8");
			resp.setHeader("Cache-Control", "no-cache");
			resp.setHeader("X-Accel-Buffering", "no");
			OutputStream out = resp.getOutputStream();
			resp.flushBuffer();
			return new A2ARequestHandler.EventSink() {
				@Override
				public void send(String data) throws IOException {
					write("data: " + data + "\n\n");
				}

				@Override
				public void keepAlive() throws IOException {
					write(": keepalive\n\n");
				}

				private void write(String text) throws IOException {
					out.write(text.getBytes(StandardCharsets.UTF_8));
					out.flush();
				}
			};
		}
	}
}
