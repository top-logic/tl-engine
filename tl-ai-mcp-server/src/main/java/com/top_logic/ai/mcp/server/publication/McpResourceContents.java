/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

/**
 * One content item of a read resource, independent of the protocol revision that carries it.
 *
 * <p>
 * Either {@link Text text} or a {@link Blob binary blob}, as an MCP {@code resources/read} answer
 * holds them.
 * </p>
 */
public sealed interface McpResourceContents {

	/**
	 * The URI of the resource the content belongs to.
	 */
	String uri();

	/**
	 * The MIME type of the content, <code>null</code> if unknown.
	 */
	String mimeType();

	/**
	 * Textual content.
	 *
	 * @param uri
	 *        See {@link McpResourceContents#uri()}.
	 * @param mimeType
	 *        See {@link McpResourceContents#mimeType()}.
	 * @param text
	 *        The text.
	 */
	record Text(String uri, String mimeType, String text) implements McpResourceContents {
		// Pure value.
	}

	/**
	 * Binary content.
	 *
	 * @param uri
	 *        See {@link McpResourceContents#uri()}.
	 * @param mimeType
	 *        See {@link McpResourceContents#mimeType()}.
	 * @param blob
	 *        The data, Base64-encoded.
	 */
	record Blob(String uri, String mimeType, String blob) implements McpResourceContents {
		// Pure value.
	}

	/**
	 * Textual content of the given resource.
	 */
	static McpResourceContents text(String uri, String mimeType, String text) {
		return new Text(uri, mimeType, text);
	}

	/**
	 * Binary content of the given resource.
	 *
	 * @param blob
	 *        The data, Base64-encoded.
	 */
	static McpResourceContents blob(String uri, String mimeType, String blob) {
		return new Blob(uri, mimeType, blob);
	}

}
