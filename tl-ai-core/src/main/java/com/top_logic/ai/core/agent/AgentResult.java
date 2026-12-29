/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.Objects;

import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.limits.UsageLimit;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.basic.util.ResKey;

/**
 * The result of an {@link AgentLoop#run} invocation.
 *
 * @param stopReason   why the loop stopped
 * @param turnsUsed    number of LLM call iterations completed
 * @param totalUsage   cumulative token usage across all turns
 * @param errorKind    the {@link com.top_logic.ai.core.provider.ProviderException.Kind} that
 *                     ended the run, as its name; {@code null} unless a provider error did
 * @param errorMessage what the provider said about it; {@code null} unless a provider error ended
 *                     the run
 * @param outputLimit  the output limit of the last request of the run, which a run that ended at
 *                     it ({@link StopReason#OUTPUT_LIMIT}) reports; {@link OutputLimit#NONE} for a
 *                     request without limit, and where the result does not state it
 * @param contextWindowFull whether the last reply of a run that ended with
 *                     {@link StopReason#OUTPUT_LIMIT} was cut off by the context window of the
 *                     model rather than by {@code outputLimit}: the input left no room for a longer
 *                     answer, see {@link AssistantMessage#FINISH_CONTEXT_WINDOW}
 * @param replyThinkingTokens the share of the last reply of a run that ended with a reply that its
 *                     model spent on thinking, see {@link TokenUsage#thinkingTokens()}; 0 if there
 *                     was none, or neither the provider nor the result states it
 * @param limitNotice  what the user is told about the usage limit a run that ended with
 *                     {@link StopReason#BUDGET_EXHAUSTED} spent, see {@link UsageLimit}; {@code null}
 *                     when it spent the budget of its account, see {@link RunLimits#budgetStopNotice}
 *
 * @see AgentLoop
 */
public record AgentResult(StopReason stopReason, int turnsUsed, TokenUsage totalUsage,
		String errorKind, String errorMessage, int outputLimit, boolean contextWindowFull,
		int replyThinkingTokens, ResKey limitNotice) {

	/** */
	public AgentResult {
		Objects.requireNonNull(stopReason, "Stop reason must not be null.");
		Objects.requireNonNull(totalUsage, "Total usage must not be null.");
		if (turnsUsed < 0) {
			throw new IllegalArgumentException("Turns used must not be negative.");
		}
		if (outputLimit < OutputLimit.NONE) {
			throw new IllegalArgumentException("Output limit must not be negative.");
		}
	}

	/**
	 * The result of a run that ended without a provider error - either because it succeeded, or
	 * because it stopped for a reason the provider had no part in (rejected, aborted, out of
	 * turns).
	 */
	public AgentResult(StopReason stopReason, int turnsUsed, TokenUsage totalUsage) {
		this(stopReason, turnsUsed, totalUsage, null, null);
	}

	/**
	 * The result of a run that ended without a provider error, with the output limit of its last
	 * request and whether its last reply filled the context window.
	 */
	public AgentResult(StopReason stopReason, int turnsUsed, TokenUsage totalUsage, int outputLimit,
			boolean contextWindowFull) {
		this(stopReason, turnsUsed, totalUsage, outputLimit, contextWindowFull, 0);
	}

	/**
	 * The result of a run that ended without a provider error, with the output limit of its last
	 * request, whether its last reply filled the context window, and the tokens that reply spent on
	 * thinking.
	 */
	public AgentResult(StopReason stopReason, int turnsUsed, TokenUsage totalUsage, int outputLimit,
			boolean contextWindowFull, int replyThinkingTokens) {
		this(stopReason, turnsUsed, totalUsage, null, null, outputLimit, contextWindowFull, replyThinkingTokens,
			null);
	}

	/**
	 * The result of a run that a provider error may have ended.
	 */
	public AgentResult(StopReason stopReason, int turnsUsed, TokenUsage totalUsage, String errorKind,
			String errorMessage) {
		this(stopReason, turnsUsed, totalUsage, errorKind, errorMessage, OutputLimit.NONE, false, 0, null);
	}

	/** The result of a run that spent a budget, or the usage limit the given notice names. */
	static AgentResult budgetExhausted(int turnsUsed, TokenUsage totalUsage, ResKey limitNotice) {
		return new AgentResult(StopReason.BUDGET_EXHAUSTED, turnsUsed, totalUsage, null, null, OutputLimit.NONE, false,
			0, limitNotice);
	}

	/**
	 * This result with the limit the given run ran into: {@link #outputLimit()},
	 * {@link #contextWindowFull()}, {@link #replyThinkingTokens()} and {@link #limitNotice()} of the given result.
	 *
	 * <p>
	 * For a result rebuilt from the events of a run, which do not tell these, see
	 * {@link com.top_logic.ai.core.execution.ExecutionRecorder#result()}.
	 * </p>
	 */
	public AgentResult withLimitOf(AgentResult run) {
		return new AgentResult(stopReason, turnsUsed, totalUsage, errorKind, errorMessage, run.outputLimit(),
			run.contextWindowFull(), run.replyThinkingTokens(), run.limitNotice());
	}

	/** Whether the run reached its answer - anything else is a failure to report, not a reply. */
	public boolean isComplete() {
		return stopReason == StopReason.COMPLETE;
	}
}
