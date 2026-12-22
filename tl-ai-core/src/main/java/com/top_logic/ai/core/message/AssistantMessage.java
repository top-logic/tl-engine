/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A response from the LLM.
 *
 * <p>Content may interleave {@link TextContent} and {@link ToolCall} parts,
 * matching how LLM APIs emit responses.</p>
 *
 * @param id           unique identifier
 * @param timestamp    when this message was created
 * @param content      the response content (text and/or tool calls)
 * @param usage        token usage from the provider
 * @param finishReason why the LLM stopped ("end_turn", "tool_use", {@link #FINISH_MAX_TOKENS},
 *        {@link #FINISH_CONTEXT_WINDOW})
 */
public record AssistantMessage(String id, Instant timestamp,
		List<ContentPart> content, TokenUsage usage,
		String finishReason) implements Message {

	/**
	 * The {@link #finishReason()} of a reply cut off at the output limit of its request.
	 *
	 * <p>
	 * Every provider normalizes the end it reports for it to this value.
	 * </p>
	 */
	public static final String FINISH_MAX_TOKENS = "max_tokens";

	/**
	 * The {@link #finishReason()} of a reply cut off because the input and the reply fill the
	 * context window of the model, before the output limit of the request was reached.
	 *
	 * <p>
	 * A provider that reports this end (Anthropic Messages, Bedrock Converse:
	 * {@code model_context_window_exceeded}) normalizes it to this value.
	 * </p>
	 */
	public static final String FINISH_CONTEXT_WINDOW = "context_window";

	/**
	 * Creates an {@link AssistantMessage}.
	 */
	public AssistantMessage {
		Objects.requireNonNull(id, "Id must not be null.");
		Objects.requireNonNull(timestamp, "Timestamp must not be null.");
		Objects.requireNonNull(content, "Content must not be null.");
		Objects.requireNonNull(usage, "Usage must not be null.");
		Objects.requireNonNull(finishReason, "Finish reason must not be null.");
		content = List.copyOf(content);
	}
}
