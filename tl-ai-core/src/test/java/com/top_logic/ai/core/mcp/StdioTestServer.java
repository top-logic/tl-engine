/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.server.feature.McpChangeFeed;

/**
 * The main class of an MCP server that runs as a process, for the tests.
 */
public final class StdioTestServer {

	/** Argument for a server of the revision 2026-07-28. */
	static final String STATELESS = "stateless";

	/** Argument for a server with sessions that answers an unknown method with an error. */
	static final String SESSION = "session";

	/** Argument for a server with sessions that ignores every request before <code>initialize</code>. */
	static final String SILENT = "silent";

	/** The tool of the server, which answers with the kind of the server. */
	static final String TOOL = "kind";

	private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");

	private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

	private static final Pattern PROTOCOL_VERSION =
		Pattern.compile("\"protocolVersion\"\\s*:\\s*\"([^\"]*)\"");

	private StdioTestServer() {
		// Main class.
	}

	/**
	 * Runs the server until its input ends.
	 */
	public static void main(String[] args) throws Exception {
		String kind = args[0];
		if (STATELESS.equals(kind)) {
			// The log of the libraries would go to the output of the protocol.
			PrintStream out = System.out;
			System.setOut(System.err);
			new io.modelcontextprotocol.modern.server.transport.StdioMcpTransport(
				StatelessTestServer.server(
					Map.of(TOOL, StatelessTestServer.tool(TOOL, request -> StatelessTestServer.text(kind))),
					new McpChangeFeed()),
				McpJsonDefaults.getMapper(), System.in, out).start().block();
			return;
		}
		serveSession(kind);
	}

	private static void serveSession(String kind) throws Exception {
		BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		boolean initialized = false;
		String line;
		while ((line = in.readLine()) != null) {
			String id = group(ID, line);
			String method = group(METHOD, line);
			if (id == null || method == null) {
				// A notification.
				continue;
			}
			initialized |= "initialize".equals(method);
			if (!initialized && SILENT.equals(kind)) {
				continue;
			}
			String result = switch (method) {
				case "initialize" -> "\"result\":{\"protocolVersion\":\"" + group(PROTOCOL_VERSION, line)
					+ "\",\"capabilities\":{\"tools\":{}},\"serverInfo\":{\"name\":\"old\",\"version\":\"1\"}}";
				case "tools/list" -> "\"result\":{\"tools\":[" + FakeMcpServer.tool(TOOL, "A test tool.") + "]}";
				case "tools/call" -> "\"result\":" + FakeMcpServer.textResult(kind);
				default -> "\"error\":{\"code\":-32601,\"message\":\"Method not found\"}";
			};
			System.out.println("{\"jsonrpc\":\"2.0\",\"id\":" + id + "," + result + "}");
			System.out.flush();
		}
	}

	private static String group(Pattern pattern, String text) {
		Matcher match = pattern.matcher(text);
		return match.find() ? match.group(1) : null;
	}

}
