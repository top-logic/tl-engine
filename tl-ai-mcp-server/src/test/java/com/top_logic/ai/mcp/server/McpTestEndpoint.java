/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.mcp.server.publication.McpPublication;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.modern.McpHttp;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;

/**
 * The MCP endpoint of a configuration and an {@link McpPublication}, served by an embedded Jetty.
 *
 * <p>
 * Both servers of the endpoint are built by the factories the service starts with
 * ({@link MCPServerService#createServer}, {@link MCPServerService#createStatelessServer}, their
 * transports, and the adapters of the publication), and they are served under one URL that
 * dispatches by {@link MCPTransportServlet#isStatelessRequest(HttpServletRequest)}, as the servlet of
 * the endpoint does. Authentication is not part of this.
 * </p>
 */
final class McpTestEndpoint implements AutoCloseable {

	/** The context path of the application. */
	static final String CONTEXT = "/app";

	/** The header a browser names its origin in. */
	static final String ORIGIN_HEADER = "Origin";

	/** The JSON-RPC version field of a message. */
	static final String JSONRPC_FIELD = "jsonrpc";

	/** The id field of a JSON-RPC request. */
	static final String ID_FIELD = "id";

	/** The method field of a JSON-RPC request. */
	static final String METHOD_FIELD = "method";

	/** The parameters field of a JSON-RPC request. */
	static final String PARAMS_FIELD = "params";

	/** The result field of a JSON-RPC response. */
	static final String RESULT_FIELD = "result";

	/** The error field of a JSON-RPC response. */
	static final String ERROR_FIELD = "error";

	/** The code field of a JSON-RPC error. */
	static final String CODE_FIELD = "code";

	/** The metadata field of request parameters. */
	static final String META_FIELD = "_meta";

	/** The prefix of a data line of an event stream. */
	private static final String SSE_DATA = "data:";

	private final Server _jetty;

	private final McpSyncServer _sessionServer;

	private final HttpServletMcpTransport _statelessTransport;

	private final String _endpoint;

	private int _nextId = 1;

	private McpTestEndpoint(Server jetty, McpSyncServer sessionServer, HttpServletMcpTransport statelessTransport,
			String endpoint) {
		_jetty = jetty;
		_sessionServer = sessionServer;
		_statelessTransport = statelessTransport;
		_endpoint = endpoint;
	}

	/**
	 * Starts the endpoint of the given configuration and publication.
	 */
	static McpTestEndpoint start(MCPServerService.Config<?> config, McpPublication publication) throws Exception {
		HttpServletStreamableServerTransportProvider sessionTransport = MCPServerService.createTransport(config);
		var sessionBuilder = MCPServerService.createServer(sessionTransport, config);
		McpSessionServerAdapter.install(publication, sessionBuilder);
		McpSyncServer sessionServer = sessionBuilder.build();

		McpServer statelessServer =
			McpStatelessServerAdapter.install(publication, MCPServerService.createStatelessServer(config)).build();
		HttpServletMcpTransport statelessTransport = MCPServerService.createStatelessTransport(statelessServer, config);

		Server jetty = new Server();
		ServerConnector connector = new ServerConnector(jetty);
		connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		connector.setPort(0);
		jetty.addConnector(connector);
		ServletContextHandler context = new ServletContextHandler(CONTEXT);
		ServletHolder endpoint = new ServletHolder(new Endpoint(sessionTransport, statelessTransport));
		endpoint.setAsyncSupported(true);
		context.addServlet(endpoint, MCPServerService.MCP_ENDPOINT + "/*");
		jetty.setHandler(context);
		jetty.start();

		return new McpTestEndpoint(jetty, sessionServer, statelessTransport,
			"http://" + connector.getHost() + ":" + connector.getLocalPort() + CONTEXT + MCPServerService.MCP_ENDPOINT);
	}

	/**
	 * The URL of the endpoint.
	 */
	String endpoint() {
		return _endpoint;
	}

	/**
	 * Calls the endpoint with a client of the stateless revision.
	 *
	 * @param origin
	 *        The browser origin the client claims, <code>null</code> for none.
	 */
	<T> T withClient(String origin, Function<McpSyncClient, T> call) {
		HttpClientMcpTransport.Builder transport = HttpClientMcpTransport.builder(_endpoint);
		if (origin != null) {
			transport.requestCustomizer(McpHttpRequestCustomizer
				.fromSync((request, headers, context) -> headers.set(ORIGIN_HEADER, origin)));
		}
		McpSyncClient client = McpClient.sync(transport.build()).build();
		return call.apply(client);
	}

	/**
	 * A client of the session-based revisions; the caller closes it.
	 */
	io.modelcontextprotocol.client.McpSyncClient sessionClient() {
		String base = _endpoint.substring(0, _endpoint.length() - (CONTEXT + MCPServerService.MCP_ENDPOINT).length());
		return io.modelcontextprotocol.client.McpClient.sync(HttpClientStreamableHttpTransport.builder(base)
			.endpoint(CONTEXT + MCPServerService.MCP_ENDPOINT)
			.build()).build();
	}

	/**
	 * Sends a request of the stateless revision as JSON-RPC, for a method the SDK client does not
	 * know.
	 *
	 * @return The JSON-RPC response.
	 */
	Map<String, Object> statelessRequest(String method, Map<String, Object> params)
			throws IOException, InterruptedException {
		Map<String, Object> withMeta = new LinkedHashMap<>(params);
		withMeta.put(META_FIELD, Map.of(
			McpSchema.MetaKeys.PROTOCOL_VERSION, McpSchema.LATEST_PROTOCOL_VERSION,
			McpSchema.MetaKeys.CLIENT_CAPABILITIES, Map.of()));
		String body = McpJsonDefaults.getMapper().writeValueAsString(Map.of(
			JSONRPC_FIELD, io.modelcontextprotocol.spec.McpSchema.JSONRPC_VERSION,
			ID_FIELD, Integer.valueOf(_nextId++),
			METHOD_FIELD, method,
			PARAMS_FIELD, withMeta));
		HttpRequest request = HttpRequest.newBuilder(URI.create(_endpoint))
			.header(McpHttp.Headers.CONTENT_TYPE, McpHttp.MediaTypes.APPLICATION_JSON)
			.header(McpHttp.Headers.ACCEPT,
				McpHttp.MediaTypes.APPLICATION_JSON + ", " + McpHttp.MediaTypes.TEXT_EVENT_STREAM)
			.header(McpHttp.Headers.MCP_METHOD, method)
			.header(McpHttp.Headers.MCP_PROTOCOL_VERSION, McpSchema.LATEST_PROTOCOL_VERSION)
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
		HttpResponse<String> response =
			HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		return McpJsonDefaults.getMapper().readValue(json(response.body()), new TypeRef<Map<String, Object>>() {
			// Type capture.
		});
	}

	/**
	 * The JSON message of a response body, which is either the message or an event stream carrying
	 * it.
	 */
	private static String json(String body) {
		String trimmed = body.strip();
		if (trimmed.startsWith("{")) {
			return trimmed;
		}
		String message = null;
		for (String line : trimmed.split("\r?\n")) {
			if (line.startsWith(SSE_DATA)) {
				message = line.substring(SSE_DATA.length()).strip();
			}
		}
		if (message == null) {
			throw new AssertionError("No JSON-RPC message in the response: " + body);
		}
		return message;
	}

	@Override
	public void close() throws Exception {
		try {
			_statelessTransport.destroy();
			_sessionServer.close();
		} finally {
			_jetty.stop();
		}
	}

	/**
	 * The endpoint as {@link MCPTransportServlet} serves it, with the transports of this endpoint
	 * instead of the ones of a started service.
	 */
	private static final class Endpoint extends HttpServlet {

		private final HttpServlet _sessionTransport;

		private final HttpServlet _statelessTransport;

		Endpoint(HttpServlet sessionTransport, HttpServlet statelessTransport) {
			_sessionTransport = sessionTransport;
			_statelessTransport = statelessTransport;
		}

		@Override
		protected void service(HttpServletRequest req, HttpServletResponse resp)
				throws ServletException, IOException {
			HttpServlet transport =
				MCPTransportServlet.isStatelessRequest(req) ? _statelessTransport : _sessionTransport;
			transport.service(MCPTransportServlet.endpointRequest(req), resp);
		}
	}
}
