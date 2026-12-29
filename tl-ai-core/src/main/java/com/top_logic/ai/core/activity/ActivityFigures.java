/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.top_logic.ai.core.cost.CostConversion;
import com.top_logic.ai.core.cost.CostTotals;
import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.Resources;

/**
 * The key figures of the agent activity monitor, as dictionaries a script reads by the keys declared
 * here.
 */
class ActivityFigures {

	/** How many runs started in the period. */
	static final String RUNS = "runs";

	/** How many of the {@link #RUNS} were started by another run. */
	static final String SUB_AGENTS = "subAgents";

	/** How many of the {@link #RUNS} ended with an error. */
	static final String FAILURES = "failures";

	/** The billable tokens consumed in the period: input plus output. */
	static final String TOKENS = "tokens";

	/** The {@link #TOKENS} as short text, millions written as such. */
	static final String TOKENS_TEXT = "tokensText";

	/** The tokens read from the cache in the period. */
	static final String CACHED_TOKENS = "cachedTokens";

	/** The {@link #CACHED_TOKENS} as short text, millions written as such. */
	static final String CACHED_TOKENS_TEXT = "cachedTokensText";

	/** What the consumption of the period cost, as text; <code>null</code> if no cost was recorded. */
	static final String COST = "cost";

	/** How many runs are in progress. */
	static final String RUNNING = "running";

	/** When the oldest run in progress started; <code>null</code> without one. */
	static final String OLDEST_RUN = "oldestRun";

	/** How many questions wait for a person. */
	static final String WAITING = "waiting";

	/** How many of the {@link #WAITING} questions are assigned to nobody. */
	static final String UNASSIGNED = "unassigned";

	/** When the oldest waiting question was asked; <code>null</code> without one. */
	static final String OLDEST_REQUEST = "oldestRequest";

	private static final int MILLION = 1_000_000;

	private ActivityFigures() {
		// Static utility.
	}

	/**
	 * The figures of a period.
	 *
	 * @param runs
	 *        The runs started in the period.
	 * @param usage
	 *        What was consumed in the period.
	 */
	static Map<String, Object> ofPeriod(List<AgentExecution> runs, List<UsageSum> usage) {
		return AgentActivity.withLoaded(runs, () -> {
			long tokens = usage.stream().mapToLong(UsageSum::billableTokens).sum();
			long cached = usage.stream().mapToLong(UsageSum::cacheReadTokens).sum();
			Map<String, Object> result = new LinkedHashMap<>();
			result.put(RUNS, Long.valueOf(runs.size()));
			result.put(SUB_AGENTS,
				Long.valueOf(runs.stream().filter(run -> run.getParentExecution() != null).count()));
			result.put(FAILURES, Long.valueOf(runs.stream().filter(AgentActivity::isFailed).count()));
			result.put(TOKENS, Long.valueOf(tokens));
			result.put(TOKENS_TEXT, shortText(tokens));
			result.put(CACHED_TOKENS, Long.valueOf(cached));
			result.put(CACHED_TOKENS_TEXT, shortText(cached));
			result.put(COST,
				CostTotals.ofUsage(usage, CostConversion.usdRates()).format(ThreadContext.getLocale()));
			return result;
		}, TlAiExecutionFactory.getParentExecutionAgentExecutionAttr(),
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
	}

	/**
	 * The figures of the given runs in progress and waiting questions, each ordered from the oldest
	 * to the newest.
	 */
	static Map<String, Object> current(List<AgentExecution> running, List<InteractionRequest> waiting) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(RUNNING, Long.valueOf(running.size()));
		result.put(OLDEST_RUN, running.isEmpty() ? null : running.get(0).getStartedAt());
		result.put(WAITING, Long.valueOf(waiting.size()));
		result.put(UNASSIGNED,
			Long.valueOf(waiting.stream().filter(request -> request.getResponder() == null).count()));
		result.put(OLDEST_REQUEST, waiting.isEmpty() ? null : waiting.get(0).getCreatedAt());
		return result;
	}

	/**
	 * A number of tokens in a form taken in at a glance: a number of seven digits is not one.
	 */
	static String shortText(long tokens) {
		Locale locale = ThreadContext.getLocale();
		DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(locale);
		if (tokens < MILLION) {
			return new DecimalFormat("#,##0", symbols).format(tokens);
		}
		String millions = new DecimalFormat("#,##0.0", symbols).format((double) tokens / MILLION);
		return Resources.getInstance().getString(I18NConstants.MILLION_TOKENS__COUNT.fill(millions));
	}
}
