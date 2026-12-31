/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

/**
 * A local HTTP server on a free port of the loopback interface that plays a service in a test.
 *
 * <p>
 * The test decides who is answered and how, in the handlers it registers with
 * {@link #handle(String, HttpHandler)}.
 * </p>
 */
public class FakeHttpServer {

	private final ExecutorService _executor = Executors.newCachedThreadPool();

	private final HttpServer _server;

	/** Starts the server, without a handler yet. */
	public FakeHttpServer() throws IOException {
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.setExecutor(_executor);
		_server.start();
	}

	/** Answers the requests below the given path with the given handler. */
	public void handle(String path, HttpHandler handler) {
		_server.createContext(path, handler);
	}

	/** The address of the server, without a path. */
	public String baseUrl() {
		return "http://127.0.0.1:" + _server.getAddress().getPort();
	}

	/** Stops the server at once. */
	public void stop() {
		_server.stop(0);
		_executor.shutdownNow();
	}

	/** Answers with the given status and JSON, <code>null</code> for an answer without a body. */
	public static void reply(HttpExchange exchange, int status, String json) throws IOException {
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

}
