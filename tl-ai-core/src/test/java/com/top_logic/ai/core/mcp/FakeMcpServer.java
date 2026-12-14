/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.credential.CredentialProvider;

/**
 * A local HTTP server on a free port of the loopback interface that plays an MCP server
 * (Streamable HTTP) in a test.
 *
 * <p>
 * The test decides who is answered and how, in the handlers it registers with
 * {@link #handle(String, HttpHandler)}. This class reads the requests ({@link #read(HttpExchange)})
 * and writes the JSON-RPC answers the tests share.
 * </p>
 */
final class FakeMcpServer {

	/** The header that names the MCP session of a request. */
	static final String SESSION_HEADER = "Mcp-Session-Id";

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION = Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	private final ExecutorService _executor = Executors.newCachedThreadPool();

	private final HttpServer _server;

	/** Starts the server, without a handler yet. */
	FakeMcpServer() throws IOException {
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.setExecutor(_executor);
		_server.start();
	}

	/** Answers the requests below the given path with the given handler. */
	void handle(String path, HttpHandler handler) {
		_server.createContext(path, handler);
	}

	/** The address of the server, without a path. */
	String baseUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/** Stops the server at once. */
	void stop() {
		_server.stop(0);
		_executor.shutdownNow();
	}

	/** Reads the given request. */
	static McpRequest read(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		boolean post = "POST".equals(exchange.getRequestMethod());
		String method = post ? group(METHOD, body) : exchange.getRequestMethod();
		return new McpRequest(body, exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION),
			exchange.getRequestHeaders().getFirst(SESSION_HEADER), post, method, group(ID, body));
	}

	private static String group(Pattern pattern, String body) {
		Matcher match = pattern.matcher(body);
		return match.find() ? match.group(1) : null;
	}

	/** The answer to the given <code>initialize</code> request, in the protocol version it asked for. */
	static String initializeResult(McpRequest request, boolean toolsListChanged) {
		String version = group(PROTOCOL_VERSION, request.body());
		return result(request.id(), "{\"protocolVersion\":\"" + (version != null ? version : "2025-06-18") + "\","
			+ "\"capabilities\":{\"tools\":{" + (toolsListChanged ? "\"listChanged\":true" : "") + "}},"
			+ "\"serverInfo\":{\"name\":\"mock\",\"version\":\"1.0.0\"}}");
	}

	/** The successful answer to the request with the given JSON-RPC id. */
	static String result(String id, String result) {
		return "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"result\":" + result + "}";
	}

	/** A tool without arguments in the answer to <code>tools/list</code>. */
	static String tool(String name, String description) {
		return "{\"name\":\"" + name + "\",\"description\":\"" + description + "\","
			+ "\"inputSchema\":{\"type\":\"object\",\"properties\":{}}}";
	}

	/** The result of a <code>tools/call</code> that answers with the given text. */
	static String textResult(String text) {
		return "{\"content\":[{\"type\":\"text\",\"text\":\"" + text + "\"}],\"isError\":false}";
	}

	/** Answers with the given status and JSON, <code>null</code> for an answer without a body. */
	static void reply(HttpExchange exchange, int status, String json) throws IOException {
		if (json == null) {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
			return;
		}
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	/** Answers with a stream of server messages (Server-Sent Events). */
	static void replyStream(HttpExchange exchange, String... messages) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
		exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, 0);
		try (OutputStream out = exchange.getResponseBody()) {
			for (String message : messages) {
				out.write(("event: message\ndata: " + message + "\n\n").getBytes(StandardCharsets.UTF_8));
			}
		}
	}

	/**
	 * A request the server received.
	 *
	 * @param body
	 *        The body of the request.
	 * @param authorization
	 *        The <code>Authorization</code> header, <code>null</code> for none.
	 * @param session
	 *        The MCP session the request names, <code>null</code> for none.
	 * @param post
	 *        Whether it is a POST, which carries a JSON-RPC message.
	 * @param method
	 *        The JSON-RPC method of a POST, <code>null</code> if it names none; else the HTTP
	 *        method.
	 * @param id
	 *        The JSON-RPC id, <code>null</code> for a notification.
	 */
	record McpRequest(String body, String authorization, String session, boolean post, String method, String id) {
		// Pure data.
	}

}
