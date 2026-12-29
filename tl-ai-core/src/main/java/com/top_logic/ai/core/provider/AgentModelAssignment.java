/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

/**
 * All tuning parameters for an agent's model assignment, resolved from
 * {@link com.top_logic.ai.core.agent.AgentRuntimeService}.
 *
 * <p>
 * Every field except {@link #model()} is nullable — {@code null} means "use default". The agent
 * definition only carries identity and capabilities; all operational tuning lives here.
 * </p>
 *
 * @param model              the model reference, {@link LLMProviderService#resolve(ModelRef) resolved}
 *                           where it resolves (never {@code null})
 * @param maxTokens          max output tokens per LLM call, or {@code null} for catalog default
 * @param contextWindow      context window size override, or {@code null} for catalog default
 * @param maxTurns           max agent loop turns, or {@code null} for default
 * @param temperature        temperature, or {@code null} for default
 * @param topP               top-p sampling, or {@code null} for default
 * @param topK               Anthropic top-k, or {@code null}
 * @param reasoningEffort    how much the model is wished to reason, or {@code null} to leave it to the model
 * @param reasoningSummary   <code>OpenAI</code>/<code>xAI</code> reasoning summary (auto/detailed), or {@code null}
 * @param toolChoice         tool choice (AUTO/REQUIRED/NONE), or {@code null} for provider default
 * @param timeoutSeconds     request timeout, or {@code null} for default
 * @param maxRetries         max retries on transient errors, or {@code null} for default
 * @param maxToolResultChars max chars per tool result, or {@code null} for default
 *
 * @see com.top_logic.ai.core.agent.AgentRuntimeService#resolveModelAssignment(String)
 */
public record AgentModelAssignment(
		ModelRef model,
		Integer maxTokens,
		Integer contextWindow,
		Integer maxTurns,
		Double temperature,
		Double topP,
		Integer topK,
		ReasoningEffort reasoningEffort,
		String reasoningSummary,
		String toolChoice,
		Integer timeoutSeconds,
		Integer maxRetries,
		Integer maxToolResultChars) {

	/**
	 * Returns a copy of this assignment using a different model, keeping all tuning parameters.
	 */
	public AgentModelAssignment withModel(ModelRef newModel) {
		return new AgentModelAssignment(newModel, maxTokens, contextWindow, maxTurns, temperature, topP, topK,
			reasoningEffort, reasoningSummary, toolChoice, timeoutSeconds, maxRetries, maxToolResultChars);
	}

	/**
	 * Returns a copy of this assignment with a different wish for the reasoning of the model.
	 *
	 * @param newEffort
	 *        See {@link #reasoningEffort()}, or {@code null} to leave it to the model.
	 */
	public AgentModelAssignment withReasoningEffort(ReasoningEffort newEffort) {
		return new AgentModelAssignment(model, maxTokens, contextWindow, maxTurns, temperature, topP, topK,
			newEffort, reasoningSummary, toolChoice, timeoutSeconds, maxRetries, maxToolResultChars);
	}
}
