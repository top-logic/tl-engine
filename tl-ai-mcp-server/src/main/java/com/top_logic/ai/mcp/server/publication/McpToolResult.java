/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

/**
 * The answer of a published tool to a call, independent of the protocol revision that carries it.
 *
 * @param text
 *        The text the client reads.
 * @param isError
 *        Whether the call failed; the client then reads {@link #text()} as the reason.
 *
 * @see McpToolDefinition.Handler
 */
public record McpToolResult(String text, boolean isError) {

	/**
	 * The answer of a call that succeeded.
	 */
	public static McpToolResult of(String text) {
		return new McpToolResult(text, false);
	}

	/**
	 * The answer of a call that failed.
	 *
	 * @param message
	 *        Why it failed.
	 */
	public static McpToolResult error(String message) {
		return new McpToolResult(message, true);
	}

}
