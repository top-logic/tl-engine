/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.net.InetAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.basic.credential.CredentialProvider;

import io.modelcontextprotocol.modern.McpSchema.CallToolOutcome;
import io.modelcontextprotocol.modern.McpSchema.CallToolRequest;
import io.modelcontextprotocol.modern.McpSchema.CallToolResult;
import io.modelcontextprotocol.modern.McpSchema.ClientCapabilities;
import io.modelcontextprotocol.modern.McpSchema.Implementation;
import io.modelcontextprotocol.modern.McpSchema.TextContent;
import io.modelcontextprotocol.modern.McpSchema.Tool;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpChangeFeed;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ServerChange;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;

/**
 * An MCP server of the revision 2026-07-28 for the tests: the server of the MCP library, served by an
 * embedded Jetty.
 *
 * <p>
 * It records the headers of the requests and can refuse them, as a server with accounts does.
 * </p>
 */
final class StatelessTestServer implements AutoCloseable {

	/** The path of the server. */
	static final String PATH = "/mcp";

	/** The header with the JSON-RPC method of a request of this revision. */
	private static final String METHOD_HEADER = "Mcp-Method";

	/** What a client must offer for a tool that cannot work without questions to a person. */
	private static final ClientCapabilities QUESTIONS = ClientCapabilities.builder()
		.elicitation(new ClientCapabilities.Elicitation(new ClientCapabilities.Elicitation.Form(), null)).build();

	/** What a tool of the server does. */
	@FunctionalInterface
	interface Handler {

		/** Answers a call, on the thread of the request. */
		CallToolOutcome call(CallToolRequest request);

	}

	/**
	 * A request the server received.
	 *
	 * @param method
	 *        The JSON-RPC method, <code>null</code> for a request of another revision.
	 * @param authorization
	 *        The credentials, <code>null</code> for none.
	 */
	record Received(String method, String authorization) {
		// Pure data.
	}

	private final ConcurrentMap<String, McpSyncTool> _tools = new ConcurrentHashMap<>();

	private final McpChangeFeed _changes = new McpChangeFeed();

	private final List<Received> _requests = new CopyOnWriteArrayList<>();

	private final Server _jetty = new Server();

	private final ServerConnector _connector = new ServerConnector(_jetty);

	private final McpServer _server;

	/** The token the server accepts, <code>null</code> to accept every request. */
	private volatile String _token;

	/** The scope the server says is missing for a call, <code>null</code> to answer the calls. */
	private volatile String _missingScope;

	/** Starts the server, without a tool yet. */
	StatelessTestServer() throws Exception {
		_server = server(_tools, _changes);
		HttpServletMcpTransport transport = HttpServletMcpTransport.builder(_server).endpoint(PATH).build();

		_connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		_connector.setPort(0);
		_jetty.addConnector(_connector);
		ServletContextHandler context = new ServletContextHandler("/");
		FilterHolder access = new FilterHolder((Filter) (request, response, chain) -> {
			if (admit((HttpServletRequest) request, (HttpServletResponse) response)) {
				chain.doFilter(request, response);
			}
		});
		access.setAsyncSupported(true);
		context.addFilter(access, "/*", null);
		ServletHolder endpoint = new ServletHolder(transport);
		endpoint.setAsyncSupported(true);
		context.addServlet(endpoint, PATH + "/*");
		_jetty.setHandler(context);
		_jetty.start();
	}

	/** A server with the given tools, which may change. */
	static McpServer server(Map<String, McpSyncTool> tools, McpChangeFeed changes) {
		return McpServer.builder()
			.serverInfo(Implementation.builder("test", "1.0.0").build())
			.feature(ToolsFeature.ofSync(new McpSyncToolRepository() {
				@Override
				public ToolsPage list(McpRequestContext context, String cursor) {
					return ToolsPage.of(tools.values().stream().map(McpSyncTool::definition).toList());
				}

				@Override
				public McpSyncTool find(McpRequestContext context, String name) {
					return tools.get(name);
				}
			}))
			.subscriptions(changes)
			.build();
	}

	/** A tool without declared arguments. */
	static McpSyncTool tool(String name, Handler handler) {
		return McpSyncTool.of(Tool.builder(name, Map.of("type", "object")).description("A test tool.").build(),
			(context, request) -> McpSyncResponse.result(handler.call(request)));
	}

	/** The successful result with the given text. */
	static CallToolResult text(String text) {
		return CallToolResult.builder().addContent(TextContent.builder(text).build()).build();
	}

	/** Adds a tool that the server refuses to call for a client that cannot ask a person. */
	void addAskingTool(String name, Handler handler) {
		_tools.put(name, McpSyncTool.of(tool(name, handler).definition(), QUESTIONS,
			(context, request) -> McpSyncResponse.result(handler.call(request))));
	}

	private boolean admit(HttpServletRequest request, HttpServletResponse response) throws IOException {
		String method = request.getHeader(METHOD_HEADER);
		String authorization = request.getHeader(CredentialProvider.AUTHORIZATION);
		_requests.add(new Received(method, authorization));
		if (_token != null && !McpTestSupport.bearer(_token).equals(authorization)) {
			response.setHeader("WWW-Authenticate", CredentialProvider.BEARER);
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			return false;
		}
		if (_missingScope != null && "tools/call".equals(method)) {
			response.setHeader("WWW-Authenticate",
				"Bearer error=\"insufficient_scope\", scope=\"" + _missingScope + "\"");
			response.setStatus(HttpServletResponse.SC_FORBIDDEN);
			return false;
		}
		return true;
	}

	/** Adds a tool and tells the clients. */
	void addTool(String name, Handler handler) {
		_tools.put(name, tool(name, handler));
		_changes.broadcast(new ServerChange.ToolsListChanged());
	}

	/** Refuses all requests without the given token (HTTP 401). */
	void requireToken(String token) {
		_token = token;
	}

	/** Refuses all calls for the given missing scope (HTTP 403). */
	void refuseCalls(String missingScope) {
		_missingScope = missingScope;
	}

	/** The address of the server. */
	String url() {
		return "http://" + _connector.getHost() + ":" + _connector.getLocalPort() + PATH;
	}

	/** All requests so far. */
	List<Received> requests() {
		return List.copyOf(_requests);
	}

	/** The methods of all requests so far. */
	List<String> methods() {
		return _requests.stream().map(request -> String.valueOf(request.method())).toList();
	}

	@Override
	public void close() throws Exception {
		_server.closeGracefully();
		_jetty.stop();
	}

}
