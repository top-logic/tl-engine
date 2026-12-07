/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

/**
 * The {@code annotations} of a published tool: what the server claims about a tool for a client
 * deciding how to call it.
 *
 * <p>
 * Every hint is optional; <code>null</code> leaves it out, which means the client's default.
 * </p>
 *
 * @param title
 *        The name a person reads for the tool.
 * @param readOnlyHint
 *        Whether the tool changes nothing.
 * @param destructiveHint
 *        Whether a change the tool makes may destroy something.
 * @param idempotentHint
 *        Whether calling the tool twice with the same arguments does nothing more than once.
 * @param openWorldHint
 *        Whether the tool reaches beyond the application.
 *
 * @see McpToolDefinition#hints()
 */
public record McpToolHints(String title, Boolean readOnlyHint, Boolean destructiveHint, Boolean idempotentHint,
		Boolean openWorldHint) {
	// Pure value.
}
