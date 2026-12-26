/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Fields added to a Chat Completions request to switch the reasoning of a model off.
 *
 * <p>
 * The API has no common field for this, each vendor has its own.
 * </p>
 *
 * @param fields
 *        The fields of the request body with their JSON values.
 *
 * @see ReasoningOffConfig#getReasoningOffParameters()
 */
public record ReasoningOffParameters(Map<String, Object> fields) {

	/** Switch of Z.AI, DeepSeek and Moonshot AI. */
	private static final ReasoningOffParameters THINKING_DISABLED =
		new ReasoningOffParameters(Map.of("thinking", Map.of("type", "disabled")));

	/** Switch of Alibaba Cloud Model Studio. */
	private static final ReasoningOffParameters ENABLE_THINKING_FALSE =
		new ReasoningOffParameters(Map.of("enable_thinking", Boolean.FALSE));

	/** Switch of OpenRouter. */
	private static final ReasoningOffParameters REASONING_EFFORT_NONE =
		new ReasoningOffParameters(Map.of("reasoning", Map.of("effort", "none")));

	/**
	 * The documented switches of the vendors, by the ID of the provider in the model catalog.
	 *
	 * @see "https://docs.z.ai/api-reference/llm/chat-completion"
	 * @see "https://docs.bigmodel.cn/cn/guide/capabilities/thinking"
	 * @see "https://api-docs.deepseek.com/api/create-chat-completion/"
	 * @see "https://platform.kimi.ai/docs/api/chat"
	 * @see "https://www.alibabacloud.com/help/en/model-studio/deep-thinking"
	 * @see "https://openrouter.ai/docs/guides/best-practices/reasoning-tokens"
	 */
	private static final Map<String, ReasoningOffParameters> DEFAULTS = Map.of(
		"zai", THINKING_DISABLED,
		"zhipuai", THINKING_DISABLED,
		"deepseek", THINKING_DISABLED,
		"moonshotai", THINKING_DISABLED,
		"moonshotai-cn", THINKING_DISABLED,
		"alibaba", ENABLE_THINKING_FALSE,
		"alibaba-cn", ENABLE_THINKING_FALSE,
		"openrouter", REASONING_EFFORT_NONE);

	/**
	 * Creates {@link ReasoningOffParameters}.
	 */
	public ReasoningOffParameters {
		fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
	}

	/**
	 * The parameters of a provider: the configured ones, else the ones the vendor documents.
	 *
	 * @param config
	 *        The configuration of the provider.
	 * @param catalogProviderId
	 *        The ID of the provider in the model catalog, may be <code>null</code>.
	 * @return The parameters, <code>null</code> if none are known.
	 */
	public static ReasoningOffParameters of(ReasoningOffConfig config, String catalogProviderId) {
		ReasoningOffParameters configured = config.getReasoningOffParameters();
		if (configured != null) {
			return configured;
		}
		return catalogProviderId == null ? null : DEFAULTS.get(catalogProviderId);
	}
}
