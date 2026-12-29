/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

/**
 * A piece of content within a {@link Message}.
 *
 * <p>Content parts represent the building blocks of messages: text, tool calls, images,
 * extended thinking, PDF documents, other files, and references to tools.
 * They appear in {@link UserMessage} and {@link AssistantMessage} content lists.</p>
 *
 * @see TextContent
 * @see ToolCall
 * @see ImageContent
 * @see ThinkingContent
 * @see PdfContent
 * @see FileContent
 * @see ToolReferenceContent
 */
public sealed interface ContentPart
		permits TextContent, ToolCall, ImageContent, ThinkingContent, PdfContent, FileContent,
		ToolReferenceContent {
	// Marker interface — subtypes carry the data.
}
