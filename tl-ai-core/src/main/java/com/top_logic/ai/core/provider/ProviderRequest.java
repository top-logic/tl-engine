/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.ai.core.message.Message;

/**
 * A request to send to an {@link LLMProvider}.
 *
 * @param model           the model identifier (e.g. "claude-haiku-4-5-20251001")
 * @param systemPrompt    system prompt, or {@code null} for none
 * @param messages        conversation history
 * @param tools           tool definitions the LLM may call (empty list for none)
 * @param maxOutputTokens maximum tokens in the response, or {@link OutputLimit#NONE} for a request
 *                        that states no limit; a request builder whose protocol requires a limit
 *                        refuses such a request, see {@link LLMProvider#requiresOutputLimit(String)}
 * @param modelOptions    provider-specific options (temperature, {@code topP},
 *                        {@code thinkingBudgetTokens}, etc.)
 * @param responseFormat  desired response format, or {@code null} for provider default
 * @param toolChoice      tool selection behaviour, or {@code null} for provider default
 * @param timeout         HTTP request timeout, or {@code null} for the provider default
 * @param stableToolCount how many leading entries of {@code tools} are the same on every request
 *                        of this conversation. The prompt-cache boundary of the tool array
 *                        (Gitea #346): everything behind it is a skill the run loaded and can
 *                        still appear or disappear, so a provider that places explicit cache
 *                        breakpoints places one here. {@code 0} means "make no promise", which is
 *                        what every caller that does not know says.
 * @param deferredTools   names of the {@code tools} whose definitions the provider holds back until a
 *                        {@link com.top_logic.ai.core.message.ToolReferenceContent} in the messages
 *                        names them, see {@link ToolLoading#DEFERRED}. Never all of them, and empty
 *                        for a provider that does not support this.
 */
public record ProviderRequest(
		String model,
		String systemPrompt,
		List<Message> messages,
		List<ToolSchema> tools,
		int maxOutputTokens,
		Map<String, Object> modelOptions,
		ResponseFormat responseFormat,
		ToolChoice toolChoice,
		Duration timeout,
		int stableToolCount,
		Set<String> deferredTools) {

	/**
	 * Key of the {@link #modelOptions() model option} with the {@link ReasoningSetting} of the model,
	 * the same for every provider. Without this option, the reasoning is left to the model.
	 */
	public static final String REASONING = "reasoning";

	/**
	 * Key of the {@link #modelOptions() model option} with the kind of summary of its reasoning a model
	 * of the family {@link ApiFamilies#OPENAI} or {@link ApiFamilies#XAI} gives ({@code auto},
	 * {@code detailed}).
	 */
	public static final String REASONING_SUMMARY = "reasoning_summary";

	/**
	 * Key of the {@link #modelOptions() model option} with the {@code top_k} sampling parameter of a
	 * model of the family {@link ApiFamilies#ANTHROPIC}.
	 */
	public static final String TOP_K = "top_k";

	/**
	 * Key of the {@link #modelOptions() model option} with the lifetime of the prompt cache entries
	 * of a model of the family {@link ApiFamilies#ANTHROPIC} ({@code 5m} or {@code 1h}).
	 */
	public static final String CACHE_TTL = "cacheTtl";

	/** */
	public ProviderRequest {
		Objects.requireNonNull(model, "Model must not be null.");
		Objects.requireNonNull(messages, "Messages must not be null.");
		Objects.requireNonNull(tools, "Tools must not be null.");
		Objects.requireNonNull(modelOptions, "Model options must not be null.");
		messages = List.copyOf(messages);
		tools = List.copyOf(tools);
		modelOptions = Map.copyOf(modelOptions);
		deferredTools = Set.copyOf(deferredTools);
		if (maxOutputTokens < OutputLimit.NONE) {
			throw new IllegalArgumentException("maxOutputTokens must not be negative.");
		}
		if (timeout != null && (timeout.isZero() || timeout.isNegative())) {
			throw new IllegalArgumentException("timeout must be positive.");
		}
		if (stableToolCount < 0 || stableToolCount > tools.size()) {
			throw new IllegalArgumentException(
				"stableToolCount must name a prefix of the tool list, was " + stableToolCount
					+ " of " + tools.size() + ".");
		}
	}

	/**
	 * Convenience constructor without {@code deferredTools}.
	 */
	public ProviderRequest(String model, String systemPrompt, List<Message> messages,
			List<ToolSchema> tools, int maxOutputTokens, Map<String, Object> modelOptions,
			ResponseFormat responseFormat, ToolChoice toolChoice, Duration timeout, int stableToolCount) {
		this(model, systemPrompt, messages, tools, maxOutputTokens, modelOptions,
			responseFormat, toolChoice, timeout, stableToolCount, Set.of());
	}

	/**
	 * Convenience constructor for a caller that makes no promise about the tool array.
	 */
	public ProviderRequest(String model, String systemPrompt, List<Message> messages,
			List<ToolSchema> tools, int maxOutputTokens, Map<String, Object> modelOptions,
			ResponseFormat responseFormat, ToolChoice toolChoice, Duration timeout) {
		this(model, systemPrompt, messages, tools, maxOutputTokens, modelOptions,
			responseFormat, toolChoice, timeout, 0);
	}

	/**
	 * Convenience constructor without {@code timeout}.
	 */
	public ProviderRequest(String model, String systemPrompt, List<Message> messages,
			List<ToolSchema> tools, int maxOutputTokens, Map<String, Object> modelOptions,
			ResponseFormat responseFormat, ToolChoice toolChoice) {
		this(model, systemPrompt, messages, tools, maxOutputTokens, modelOptions,
			responseFormat, toolChoice, null, 0);
	}

	/**
	 * Convenience constructor without {@code responseFormat} and {@code toolChoice}.
	 */
	public ProviderRequest(String model, String systemPrompt, List<Message> messages,
			List<ToolSchema> tools, int maxOutputTokens, Map<String, Object> modelOptions) {
		this(model, systemPrompt, messages, tools, maxOutputTokens, modelOptions, null, null, null, 0);
	}

	/**
	 * Convenience constructor without {@code modelOptions}, {@code responseFormat}, and
	 * {@code toolChoice}.
	 */
	public ProviderRequest(String model, String systemPrompt, List<Message> messages,
			List<ToolSchema> tools, int maxOutputTokens) {
		this(model, systemPrompt, messages, tools, maxOutputTokens, Map.of(), null, null, null, 0);
	}

	/**
	 * Whether this request states an output limit.
	 *
	 * @see #maxOutputTokens()
	 */
	public boolean hasOutputLimit() {
		return OutputLimit.isSet(maxOutputTokens);
	}

	/**
	 * The output limit of this request, for a protocol that requires one.
	 *
	 * @throws IllegalArgumentException
	 *         If this request states none; whoever sends it to a provider that
	 *         {@link LLMProvider#requiresOutputLimit(String) requires a limit} must give it one.
	 */
	public int requiredOutputLimit() {
		if (!hasOutputLimit()) {
			throw new IllegalArgumentException("The protocol of the provider requires an output limit, but the"
				+ " request for model '" + model + "' states none.");
		}
		return maxOutputTokens;
	}

	/**
	 * This request with the given tool choice.
	 */
	public ProviderRequest withToolChoice(ToolChoice choice) {
		return new ProviderRequest(model, systemPrompt, messages, tools, maxOutputTokens, modelOptions,
			responseFormat, choice, timeout, stableToolCount, deferredTools);
	}

	/**
	 * This request with the given conversation.
	 */
	public ProviderRequest withMessages(List<Message> newMessages) {
		return new ProviderRequest(model, systemPrompt, newMessages, tools, maxOutputTokens, modelOptions,
			responseFormat, toolChoice, timeout, stableToolCount, deferredTools);
	}
}
