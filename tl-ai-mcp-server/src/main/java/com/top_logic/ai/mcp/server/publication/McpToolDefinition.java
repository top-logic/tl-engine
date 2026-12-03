/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

import java.util.Map;
import java.util.Objects;

import com.top_logic.ai.mcp.server.authentication.McpCaller;

/**
 * A tool the MCP endpoint publishes, independent of the protocol revision that serves it.
 *
 * @param name
 *        The name a client calls the tool by.
 * @param title
 *        The name a person reads for it, <code>null</code> for none.
 * @param description
 *        What the tool does, for the model that decides to call it.
 * @param inputSchema
 *        The JSON schema of the arguments, as JSON text.
 * @param hints
 *        What the server claims about the tool, <code>null</code> for nothing.
 * @param handler
 *        Executes a call.
 * @param visibility
 *        Whether a caller is shown the tool when it lists the tools.
 *
 * @see McpPublication#addTool(McpToolDefinition)
 */
public record McpToolDefinition(String name, String title, String description, String inputSchema,
		McpToolHints hints, Handler handler, Visibility visibility) {

	/**
	 * Creates a {@link McpToolDefinition}.
	 */
	public McpToolDefinition {
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(inputSchema, "inputSchema");
		Objects.requireNonNull(handler, "handler");
		Objects.requireNonNull(visibility, "visibility");
	}

	/**
	 * Executes a call of a {@link McpToolDefinition}.
	 */
	@FunctionalInterface
	public interface Handler {

		/**
		 * Calls the tool.
		 *
		 * @param caller
		 *        The account the request was authenticated as; <code>null</code> if the protocol
		 *        adapter found none, which the handler refuses.
		 * @param arguments
		 *        The arguments of the call, never <code>null</code>.
		 * @return The answer the client receives.
		 */
		McpToolResult call(McpCaller caller, Map<String, Object> arguments);
	}

	/**
	 * Decides which callers are shown a {@link McpToolDefinition} when they list the tools.
	 */
	@FunctionalInterface
	public interface Visibility {

		/**
		 * Whether the tool is listed to the given caller.
		 *
		 * @param caller
		 *        The account the listing request was authenticated as; <code>null</code> if the
		 *        protocol adapter found none.
		 */
		boolean isVisibleTo(McpCaller caller);
	}

}
