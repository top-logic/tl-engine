/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.memory;

import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.basic.Logger;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.util.error.TopLogicException;

/**
 * The compaction strategy a run gets when nobody chose one.
 *
 * <p>
 * One place for the chat's session memory and for the memory a child run gets, so that a worker
 * compacts the way the conversation that started it does.
 * </p>
 */
public final class CompactionStrategies {

	/**
	 * Output budget of one summarization call.
	 *
	 * <p>
	 * The length of a summary is limited by what the model is asked for, not by this value: a summary
	 * cut off here loses its end, which names the pending work. The thinking of a model counts as output
	 * as well.
	 * </p>
	 */
	public static final int SUMMARIZATION_MAX_OUTPUT_TOKENS = AgentParams.DEFAULT_MAX_OUTPUT_TOKENS;

	private CompactionStrategies() {
		// Static factory.
	}

	/**
	 * A {@link SummarizingStrategy} on the runtime's default model ({@link AgentRuntimeService}), or a
	 * {@link TruncatingStrategy} when there is none to summarize with.
	 *
	 * <p>
	 * Truncation is the fallback rather than a failure: a run that can no longer summarize must still
	 * fit its window, and losing the oldest messages is better than being refused by the provider.
	 * </p>
	 */
	public static CompactionStrategy forDefaultModel() {
		LLMProviderService registry = LLMProviderService.getInstance();
		AgentRuntimeService runtime = AgentRuntimeService.getInstance();
		if (registry == null || runtime == null) {
			return new TruncatingStrategy();
		}
		ModelRef target;
		try {
			target = runtime.defaultTarget();
		} catch (TopLogicException ex) {
			Logger.warn("No default model available, falling back to truncation.", CompactionStrategies.class);
			return new TruncatingStrategy();
		}
		String defaultModel = target.model();
		LLMProvider provider;
		try {
			provider = registry.buildProvider(target);
		} catch (IllegalStateException | TopLogicException ex) {
			Logger.warn("Default model '" + target + "' cannot be used, falling back to truncation: "
				+ ex.getMessage(), CompactionStrategies.class);
			return new TruncatingStrategy();
		}
		return new SummarizingStrategy(provider, registry.getProviderId(target), defaultModel,
			SUMMARIZATION_MAX_OUTPUT_TOKENS);
	}
}
