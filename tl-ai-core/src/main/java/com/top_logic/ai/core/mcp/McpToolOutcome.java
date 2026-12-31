/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.Map;

import io.modelcontextprotocol.modern.McpSchema.InputRequest;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * How an MCP server answered a {@link McpToolCall}.
 */
sealed interface McpToolOutcome {

	/**
	 * The call is done.
	 *
	 * @param result
	 *        What the tool returned, also when the tool failed.
	 */
	record Completed(McpSchema.CallToolResult result) implements McpToolOutcome {
		// Pure data.
	}

	/**
	 * The server needs answers before it goes on. The client sends the call once more, with the
	 * answers and the state.
	 *
	 * @param questions
	 *        What the server asks, by the keys under which it expects the answers. Empty when the
	 *        server only wants the call once more.
	 * @param requestState
	 *        What the server wants back with the call, unchanged; <code>null</code> for nothing.
	 *
	 * @see McpToolCall#next(Map, String, java.time.Duration)
	 */
	record InputRequired(Map<String, InputRequest> questions, String requestState) implements McpToolOutcome {

		/**
		 * Without the state, which belongs to this call only.
		 */
		@Override
		public String toString() {
			return "InputRequired" + questions.keySet();
		}

	}

}
